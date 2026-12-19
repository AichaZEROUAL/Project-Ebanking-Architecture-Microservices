package org.aichazeroual.aiagent.credit;

/** Whether a Telegram account is linked to an E-Bank customer. */
public record LinkStatus(boolean linked, String username) {
}
