package org.aichazeroual.creditservice.events;

/** Kafka topics of the credit events. The key of every message is the reference of the request. */
public final class Topics {
    public static final String CREATED = "credit.request.created";
    public static final String DECIDED = "credit.request.decided";

    private Topics() {
    }
}
