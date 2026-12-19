#!/usr/bin/env python3
"""Publishes again, unchanged, the CREDIT_REQUEST_DECIDED event of a credit request (same eventId, same key).

It shows that the notification-service ignores a replayed event: the customer still has ONE notification.
Needs Docker with the Kafka container of docker-compose.yml running.
Usage:  python scripts/replay_decision_event.py CR-XXXXXXXX
"""
import subprocess
import sys

CONTAINER = "ebank-kafka"
TOPIC = "credit.request.decided"
KAFKA_BIN = "/opt/kafka/bin"
BOOTSTRAP = "localhost:9092"

if len(sys.argv) != 2:
    sys.exit(__doc__)
reference = sys.argv[1]

# 1. read the event of this request from the topic
read = subprocess.run(
    ["docker", "exec", CONTAINER, f"{KAFKA_BIN}/kafka-console-consumer.sh", "--bootstrap-server", BOOTSTRAP,
     "--topic", TOPIC, "--from-beginning", "--timeout-ms", "10000", "--property", "print.key=true"],
    capture_output=True, text=True, encoding="utf-8")
lines = [l for l in read.stdout.splitlines() if l.startswith(reference + "\t")]
if not lines:
    sys.exit(f"No decision event found for {reference} in {TOPIC}")
key, value = lines[-1].split("\t", 1)
print(f"Event found: key={key}\n{value}\n")

# 2. publish exactly the same message (same key, same value, so the same eventId)
send = subprocess.run(
    ["docker", "exec", "-i", CONTAINER, f"{KAFKA_BIN}/kafka-console-producer.sh", "--bootstrap-server", BOOTSTRAP,
     "--topic", TOPIC, "--property", "parse.key=true", "--property", "key.separator=\t"],
    input=f"{key}\t{value}\n", capture_output=True, text=True, encoding="utf-8")
if send.returncode != 0:
    sys.exit("Publishing failed: " + send.stderr)
print("Replayed: the same event is now in the topic twice.")
