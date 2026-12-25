package com.soukly.user.pro;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;

/**
 * Rules of the pro form (PRO-01). Texts are trimmed and their inner spaces collapsed; an empty optional text becomes
 * {@code null}. The governorate and delegation codes are checked for the shape of the CAT-01 codes ({@code sfax},
 * {@code sfax.sfax-ville}): their list lives in listing-service, and the form only offers codes of that list.
 */
@Component
class ProValidator {

    static final int NAME_MIN = 2;
    static final int NAME_MAX = 60;
    static final int DESCRIPTION_MAX = 500;
    static final int HOURS_MAX = 100;
    static final int URL_MAX = 300;
    static final int REGISTRATION_MIN = 3;
    static final int REGISTRATION_MAX = 40;
    static final int REASON_MAX = 300;

    private static final Pattern GOVERNORATE = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final Pattern DELEGATION = Pattern.compile("^([a-z0-9]+(-[a-z0-9]+)*)\\.[a-z0-9]+(-[a-z0-9]+)*$");
    private static final Pattern REGISTRATION = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9 ./-]*$");
    private static final Pattern FACEBOOK_HOST = Pattern.compile("^((www|m|web|business)\\.)?facebook\\.com$");

    /** @throws InvalidRequestException with every invalid field */
    ProDetails details(UUID userId, ProRequests.Save body) {
        List<FieldError> errors = new ArrayList<>();
        String name = text(body.businessName());
        if (name == null) {
            errors.add(new FieldError("businessName", "businessName.required"));
        } else if (name.length() < NAME_MIN || name.length() > NAME_MAX) {
            errors.add(new FieldError("businessName", "businessName.length"));
        }
        BusinessType type = null;
        if (body.businessType() == null) {
            errors.add(new FieldError("businessType", "businessType.required"));
        } else {
            try {
                type = BusinessType.valueOf(body.businessType());
            } catch (IllegalArgumentException e) {
                errors.add(new FieldError("businessType", "businessType.invalid"));
            }
        }
        String governorate = text(body.governorateCode());
        if (governorate == null) {
            errors.add(new FieldError("governorateCode", "governorateCode.required"));
        } else if (!GOVERNORATE.matcher(governorate).matches() || governorate.length() > 64) {
            errors.add(new FieldError("governorateCode", "governorateCode.invalid"));
        }
        String delegation = text(body.delegationCode());
        if (delegation == null) {
            errors.add(new FieldError("delegationCode", "delegationCode.required"));
        } else if (delegation.length() > 64 || !DELEGATION.matcher(delegation).matches()
                || (governorate != null && !delegation.startsWith(governorate + "."))) {
            errors.add(new FieldError("delegationCode", "delegationCode.invalid"));
        }
        String logoKey = text(body.logoKey());
        if (logoKey != null && !LogoKeys.belongsTo(logoKey, userId)) {
            errors.add(new FieldError("logoKey", "logoKey.invalid"));
        }
        String description = multiline(body.description());
        if (description != null && description.length() > DESCRIPTION_MAX) {
            errors.add(new FieldError("description", "description.length"));
        }
        String hours = text(body.openingHours());
        if (hours != null && hours.length() > HOURS_MAX) {
            errors.add(new FieldError("openingHours", "openingHours.length"));
        }
        String website = url(body.websiteUrl(), "websiteUrl", errors, false);
        String facebook = url(body.facebookUrl(), "facebookUrl", errors, true);
        String registration = text(body.registrationNumber());
        if (registration != null && (registration.length() < REGISTRATION_MIN
                || registration.length() > REGISTRATION_MAX || !REGISTRATION.matcher(registration).matches())) {
            errors.add(new FieldError("registrationNumber", "registrationNumber.invalid"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        return new ProDetails(name, type, governorate, delegation, logoKey, description, hours, website, facebook,
                registration == null ? null : registration.toUpperCase(Locale.ROOT));
    }

    /** The reason of a refusal or a withdrawal, required. */
    String reason(ProRequests.Decision body) {
        String reason = body == null ? null : multiline(body.reason());
        if (reason == null) {
            throw new InvalidRequestException(List.of(new FieldError("reason", "reason.required")));
        }
        if (reason.length() > REASON_MAX) {
            throw new InvalidRequestException(List.of(new FieldError("reason", "reason.length")));
        }
        return reason;
    }

    /** Trimmed, inner spaces collapsed, {@code null} when empty. */
    static String text(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip().replaceAll("\\s+", " ");
        return text.isEmpty() ? null : text;
    }

    /** Trimmed, line breaks kept (at most two in a row), {@code null} when empty. */
    static String multiline(String value) {
        if (value == null) {
            return null;
        }
        String text = value.replace("\r\n", "\n").replaceAll("[\\t ]+", " ").replaceAll("\n{3,}", "\n\n").strip();
        return text.isEmpty() ? null : text;
    }

    private static String url(String value, String field, List<FieldError> errors, boolean facebookOnly) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        if (!text.contains("://")) {
            text = "https://" + text;
        }
        try {
            URI uri = new URI(text);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean valid = text.length() <= URL_MAX && (scheme.equals("https") || scheme.equals("http"))
                    && host.contains(".") && uri.getUserInfo() == null && uri.getPort() == -1
                    && (!facebookOnly || FACEBOOK_HOST.matcher(host).matches());
            if (valid) {
                return text;
            }
        } catch (URISyntaxException e) {
            // invalid below
        }
        errors.add(new FieldError(field, field + ".invalid"));
        return null;
    }
}
