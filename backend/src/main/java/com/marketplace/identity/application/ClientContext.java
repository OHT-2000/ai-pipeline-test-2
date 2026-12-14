package com.marketplace.identity.application;

/**
 * Request metadata used for abuse controls without storing raw identifiers.
 *
 * @param ip client address
 * @param userAgent client user agent
 */
public record ClientContext(String ip, String userAgent) {
}
