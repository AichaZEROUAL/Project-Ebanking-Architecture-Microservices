package org.aichazeroual.creditservice.service;

/** Verified identity of the person acting, taken from the access token (never from the request body). */
public record Requester(String id, String username) {
}
