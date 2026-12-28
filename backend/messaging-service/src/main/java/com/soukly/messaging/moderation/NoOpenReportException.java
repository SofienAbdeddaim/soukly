package com.soukly.messaging.moderation;

/** {@code 409}: the conversation has no open report to decide (ADM-02). */
public class NoOpenReportException extends RuntimeException {

    public NoOpenReportException() {
        super("No open report", null, false, false);
    }
}
