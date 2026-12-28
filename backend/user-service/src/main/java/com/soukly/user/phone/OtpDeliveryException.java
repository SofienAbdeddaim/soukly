package com.soukly.user.phone;

/** The provider refused a one-time code or did not answer; the member may try again or use the other channel. */
public class OtpDeliveryException extends RuntimeException {

    public OtpDeliveryException(String message) {
        super(message);
    }

    public OtpDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
