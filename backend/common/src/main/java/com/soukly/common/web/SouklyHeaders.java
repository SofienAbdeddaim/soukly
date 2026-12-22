package com.soukly.common.web;

/**
 * HTTP header names shared by the gateway and the services.
 */
public final class SouklyHeaders {

    /**
     * Correlation identifier of a request. The gateway generates it when the client sends none,
     * forwards it to the services and returns it in the response.
     */
    public static final String REQUEST_ID = "X-Request-Id";

    /**
     * Kind of client opening a session (MOB-03): {@value #MOBILE_CLIENT} for the Capacitor app, which keeps the
     * refresh token in the device secure storage and exchanges it in the JSON bodies instead of a cookie.
     */
    public static final String CLIENT = "X-Soukly-Client";

    /** Value of {@link #CLIENT} sent by the mobile app. */
    public static final String MOBILE_CLIENT = "mobile";

    /**
     * Random UUID that the browser of a visitor without a session keeps, so that a view of a listing page is counted
     * once a day per visitor. Never linked to an account or to an IP address.
     */
    public static final String VISITOR_ID = "X-Visitor-Id";

    private SouklyHeaders() {
    }
}
