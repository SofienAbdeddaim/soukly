package com.soukly.messaging.directory;

/** listing-service or user-service did not answer: answered with {@code 503}. */
public class DependencyUnavailableException extends RuntimeException {

    public DependencyUnavailableException(String service, Throwable cause) {
        super(service + " is unavailable", cause);
    }
}
