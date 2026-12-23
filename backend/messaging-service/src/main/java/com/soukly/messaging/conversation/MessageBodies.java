package com.soukly.messaging.conversation;

import java.util.List;
import java.util.regex.Pattern;

import com.soukly.messaging.web.FieldError;
import com.soukly.messaging.web.InvalidRequestException;

/**
 * Text of a message as stored: line breaks kept (at most one empty line in a row), other control characters removed,
 * trimmed. Links stay plain text: the front end never makes them clickable.
 */
final class MessageBodies {

    static final String FIELD = "body";

    /** Characters of the preview of the last message in the inbox. */
    static final int PREVIEW_LENGTH = 160;

    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]|[\\u200B\\u2028\\u2029\\uFEFF]");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n[ \\t]*\\n(?:[ \\t]*\\n)+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private MessageBodies() {
    }

    /** @throws InvalidRequestException {@code body.required} or {@code body.too-long} */
    static String normalize(String raw, int maxLength) {
        String body = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n');
        body = CONTROL.matcher(body).replaceAll("");
        body = BLANK_LINES.matcher(body).replaceAll("\n\n").strip();
        if (body.isEmpty()) {
            throw new InvalidRequestException(List.of(new FieldError(FIELD, "body.required")));
        }
        if (body.codePointCount(0, body.length()) > maxLength) {
            throw new InvalidRequestException(List.of(new FieldError(FIELD, "body.too-long")));
        }
        return body;
    }

    /** The message on one line, cut to {@value #PREVIEW_LENGTH} characters. */
    static String preview(String body) {
        return preview(body, PREVIEW_LENGTH);
    }

    /** The message on one line, cut to {@code length} characters ({@code …} included). */
    static String preview(String body, int length) {
        String line = WHITESPACE.matcher(body).replaceAll(" ").strip();
        if (line.length() <= length) {
            return line;
        }
        int end = length - 1;
        if (Character.isHighSurrogate(line.charAt(end - 1))) {
            end--;
        }
        return line.substring(0, end) + "…";
    }
}
