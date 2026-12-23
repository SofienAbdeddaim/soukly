package com.soukly.messaging.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.soukly.messaging.web.InvalidRequestException;

class MessageBodiesTest {

    @Test
    void keepsArabicTextAndEmojiAndCountsCodePoints() {
        String body = "مرحبا، هل ما زالت متوفرة؟ 🚗";

        assertThat(MessageBodies.normalize(body, 2000)).isEqualTo(body);
        assertThat(MessageBodies.normalize("🚗".repeat(10), 10)).hasSize(20);
        assertThatThrownBy(() -> MessageBodies.normalize("🚗".repeat(11), 10))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void removesZeroWidthAndControlCharacters() {
        assertThat(MessageBodies.normalize("a\u200Bb\u0000c\u2028d", 2000)).isEqualTo("abcd");
    }

    @Test
    void thePreviewIsOneLineOfAtMost160Characters() {
        String preview = MessageBodies.preview("x".repeat(158) + "\n🚗🚗");

        assertThat(preview).hasSizeLessThanOrEqualTo(MessageBodies.PREVIEW_LENGTH).endsWith("…");
        assertThat(MessageBodies.preview("Bonjour\n\nSamedi ?")).isEqualTo("Bonjour Samedi ?");
    }
}
