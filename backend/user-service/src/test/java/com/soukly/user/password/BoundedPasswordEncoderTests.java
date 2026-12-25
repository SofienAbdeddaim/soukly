package com.soukly.user.password;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class BoundedPasswordEncoderTests {

    /** Holds every hash until {@link #release} counts down. */
    private static final class SlowEncoder implements PasswordEncoder {

        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        @Override
        public String encode(CharSequence rawPassword) {
            started.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "hash:" + rawPassword;
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            return encodedPassword.equals(encode(rawPassword));
        }
    }

    @Test
    void aHashBeyondTheBoundWaitsThenIsRefused() throws Exception {
        SlowEncoder slow = new SlowEncoder();
        BoundedPasswordEncoder encoder = new BoundedPasswordEncoder(slow, 1, Duration.ofMillis(100));

        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> encoder.encode("one"));
        assertThat(slow.started.await(5, TimeUnit.SECONDS)).isTrue();

        long start = System.nanoTime();
        assertThatThrownBy(() -> encoder.matches("two", "hash:two")).isInstanceOf(PasswordHashingBusyException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(90));

        slow.release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("hash:one");
        // The slot is free again
        assertThat(encoder.matches("three", "hash:three")).isTrue();
    }

    @Test
    void hashesWithinTheBoundRunTogether() throws Exception {
        SlowEncoder slow = new SlowEncoder();
        BoundedPasswordEncoder encoder = new BoundedPasswordEncoder(slow, 2, Duration.ofMillis(100));

        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> encoder.encode("one"));
        assertThat(slow.started.await(5, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> encoder.encode("two"));
        Thread.sleep(200);
        // Still running, not refused
        assertThat(second).isNotDone();

        slow.release.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("hash:one");
        assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo("hash:two");
    }
}
