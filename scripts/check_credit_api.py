#!/usr/bin/env python3
"""Replays the access-rule scenarios of the credit API through the gateway, with real Keycloak tokens.

Needs: Keycloak, Kafka, discovery-service, gateway-service, credit-service and notification-service running.
Usage:  python scripts/check_credit_api.py [gateway_url] [keycloak_url]
Only the standard library is used. The exit code is 0 when every scenario gives the expected result.
"""
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

GATEWAY = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8888"
KEYCLOAK = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8180"
TOKEN_URL = f"{KEYCLOAK}/realms/ebank/protocol/openid-connect/token"
DEMO_PASSWORD = "demo1234"  # demo accounts of infra/keycloak/ebank-realm.json (fictitious data)


def token(username):
    data = urllib.parse.urlencode({"grant_type": "password", "client_id": "ebank-demo-cli",
                                   "username": username, "password": DEMO_PASSWORD}).encode()
    with urllib.request.urlopen(urllib.request.Request(TOKEN_URL, data), timeout=20) as r:
        return json.load(r)["access_token"]


def call(method, path, tok=None, body=None):
    headers = {"Content-Type": "application/json"}
    if tok:
        headers["Authorization"] = "Bearer " + tok
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(GATEWAY + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, json.loads(r.read() or "null")
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw)
        except ValueError:
            return e.code, raw.decode("utf-8", "replace")


results = []


def check(name, got, expected, detail=""):
    ok = got == expected
    results.append(ok)
    print(f"  [{'OK' if ok else 'FAIL'}] {name:<58} -> {got}" + ("" if ok else f" (expected {expected})") + (f"  {detail}" if detail else ""))


print("Tokens")
client1, client2, advisor = token("client1"), token("client2"), token("advisor1")
print("  client1, client2 and advisor1 signed in\n")

print("Authentication")
check("S1  no token", call("GET", "/credit-requests/mine")[0], 401)
check("S2  invalid token", call("GET", "/credit-requests/mine", "not.a.token")[0], 401)

print("\nFiling and reading")
code, req = call("POST", "/credit-requests", client1, {"amount": 25000, "durationMonths": 24})
check("S3  client1 files a request", code, 201, req.get("reference", "") if isinstance(req, dict) else "")
ref = req["reference"]
check("    status is PENDING", req["status"], "PENDING")
check("S4  client1 lists its requests (contains it)", ref in [r["reference"] for r in call("GET", "/credit-requests/mine", client1)[1]], True)
check("S5  client2 reads client1's request", call("GET", f"/credit-requests/{ref}", client2)[0], 403)
check("    client2 does not see it in its own list", ref in [r["reference"] for r in call("GET", "/credit-requests/mine", client2)[1]], False)
check("S6  client1 lists every request (advisor only)", call("GET", "/credit-requests", client1)[0], 403)
check("S7  an advisor cannot file a request", call("POST", "/credit-requests", advisor, {"amount": 1000, "durationMonths": 12})[0], 403)
check("S8  invalid amount", call("POST", "/credit-requests", client1, {"amount": -1, "durationMonths": 12})[0], 400)

print("\nDeciding")
check("S9  client1 tries to decide", call("POST", f"/credit-requests/{ref}/decision", client1, {"decision": "ACCEPTED", "reason": "me"})[0], 403)
check("S10 advisor reads any request", call("GET", f"/credit-requests/{ref}", advisor)[0], 200)
check("S11 decision without a reason", call("POST", f"/credit-requests/{ref}/decision", advisor, {"decision": "ACCEPTED"})[0], 400)
code, done = call("POST", f"/credit-requests/{ref}/decision", advisor, {"decision": "ACCEPTED", "reason": "Sufficient income"})
check("S12 advisor accepts with a reason", code, 200, done.get("status", "") if isinstance(done, dict) else "")
check("S13 a decided request cannot be decided again", call("POST", f"/credit-requests/{ref}/decision", advisor, {"decision": "REFUSED", "reason": "changed"})[0], 409)
check("S14 client1 sees the decision and the reason", call("GET", f"/credit-requests/{ref}", client1)[1].get("decisionReason"), "Sufficient income")

print("\nAdvisor dashboard")
check("S15 client1 asks for the dashboard", call("GET", "/credit-requests/stats", client1)[0], 403)
check("S16 no token on the dashboard", call("GET", "/credit-requests/stats")[0], 401)
code, before = call("GET", "/credit-requests/stats", advisor)
check("S17 advisor reads the dashboard", code, 200,
      f"pending={before.get('pending')} accepted={before.get('accepted')} refused={before.get('refused')} avg={before.get('averageDecisionDelaySeconds')}s")
all_requests = call("GET", "/credit-requests", advisor)[1]
check("    total = pending + accepted + refused = number of requests",
      before["total"] == before["pending"] + before["accepted"] + before["refused"] == len(all_requests), True)
check("    the request accepted above is counted", before["accepted"] >= 1, True)
check("    average delay is given (decided requests exist)", before["averageDecisionDelaySeconds"] is not None, True)
check("    a period in the past has no request", call("GET", "/credit-requests/stats?from=2000-01-01&to=2000-12-31", advisor)[1]["total"], 0)
check("    a very wide period gives the same total", call("GET", "/credit-requests/stats?from=2000-01-01&to=2999-12-31", advisor)[1]["total"], before["total"])
check("    a start after the end is rejected", call("GET", "/credit-requests/stats?from=2026-12-31&to=2026-01-01", advisor)[0], 400)

code, new = call("POST", "/credit-requests", client2, {"amount": 5000, "durationMonths": 12})
mid = call("GET", "/credit-requests/stats", advisor)[1]
check("S18 a new filing adds one pending request", (mid["pending"], mid["total"]), (before["pending"] + 1, before["total"] + 1))
call("POST", f"/credit-requests/{new['reference']}/decision", advisor, {"decision": "REFUSED", "reason": "Debt ratio too high"})
after = call("GET", "/credit-requests/stats", advisor)[1]
check("S19 its decision moves it from pending to refused",
      (after["pending"], after["refused"], after["total"]), (before["pending"], before["refused"] + 1, before["total"] + 1))

print("\nNotifications (credit-service -> Kafka -> notification-service)")


def notifications_of(tok):
    code, body = call("GET", "/notifications/mine", tok)
    return body if code == 200 and isinstance(body, list) else []


def wait_for(reference, tok, seconds=20):
    for _ in range(seconds * 2):
        found = [n for n in notifications_of(tok) if n["reference"] == reference]
        if found:
            return found
        time.sleep(0.5)
    return []


mine = wait_for(ref, client1)
check("S20 client1 is notified of the decision (through Kafka)", len(mine), 1,
      f"{mine[0]['decision']}: {mine[0]['reason']}" if mine else "")
check("    the notification carries the reason", mine[0]["reason"] if mine else None, "Sufficient income")
check("S21 client2 does not see client1's notification", [n for n in notifications_of(client2) if n["reference"] == ref], [])
check("S22 no token on notifications", call("GET", "/notifications/mine")[0], 401)
check("S23 an advisor has no notifications", call("GET", "/notifications/mine", advisor)[0], 403)
unread_before = call("GET", "/notifications/mine/unread-count", client1)[1]["unread"]
code, marked = call("POST", f"/notifications/{mine[0]['id']}/read", client1) if mine else (0, {})
check("S24 client1 marks it as read", code, 200)
check("    client2 cannot mark client1's notification", call("POST", f"/notifications/{mine[0]['id']}/read", client2)[0] if mine else 0, 403)
check("    the unread counter went down", call("GET", "/notifications/mine/unread-count", client1)[1]["unread"], unread_before - 1)

print(f"\n{sum(results)}/{len(results)} scenarios as expected")
sys.exit(0 if all(results) else 1)
