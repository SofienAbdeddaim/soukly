package com.soukly.listing.moderation;

import java.util.ArrayList;
import java.util.List;

import com.soukly.listing.listing.FieldError;
import com.soukly.listing.listing.InvalidListingException;
import com.soukly.listing.listing.ModerationReason;

/** Checks the reason and the free text of a report or a removal (ADM-01). */
final class ModerationInput {

    private ModerationInput() {
    }

    record Checked(ModerationReason reason, String text) {
    }

    /**
     * @param textField name of the free text in the request, {@code comment} or {@code note}
     * @throws InvalidListingException a missing or unknown reason, or a text over {@link ModerationService#MAX_TEXT}
     */
    static Checked check(String reason, String text, String textField) {
        List<FieldError> errors = new ArrayList<>();
        ModerationReason parsed = null;
        if (reason == null || reason.isBlank()) {
            errors.add(new FieldError("reason", "required"));
        } else {
            try {
                parsed = ModerationReason.valueOf(reason);
            } catch (IllegalArgumentException e) {
                errors.add(new FieldError("reason", "invalid"));
            }
        }
        String trimmed = text == null ? null : text.strip();
        if (trimmed != null && trimmed.isEmpty()) {
            trimmed = null;
        }
        if (trimmed != null && trimmed.codePointCount(0, trimmed.length()) > ModerationService.MAX_TEXT) {
            errors.add(new FieldError(textField, "too-long"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidListingException(errors);
        }
        return new Checked(parsed, trimmed);
    }
}
