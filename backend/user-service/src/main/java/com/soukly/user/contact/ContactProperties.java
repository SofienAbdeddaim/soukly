package com.soukly.user.contact;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limits of the contact form, bound from {@code soukly.user.contact.*}. The gateway also limits the calls per IP.
 *
 * @param perSenderPerHour messages accepted from one address in an hour
 * @param perDay           messages accepted from everybody in 24 hours, so that a robot cannot flood the owners
 */
@ConfigurationProperties("soukly.user.contact")
record ContactProperties(@DefaultValue("3") int perSenderPerHour, @DefaultValue("200") int perDay) {
}
