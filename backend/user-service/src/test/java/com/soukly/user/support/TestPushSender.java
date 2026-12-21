package com.soukly.user.support;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.soukly.user.push.PushMessage;
import com.soukly.user.push.PushSender;

/**
 * Push provider of the tests (MOB-06): records what would go to Firebase Cloud Messaging, never calls it. A token can
 * be made to answer {@link PushSender.Result#TOKEN_INVALID} or {@link PushSender.Result#FAILED}.
 */
public final class TestPushSender implements PushSender {

    public record Sent(String token, PushMessage message) {
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private final Map<String, Result> answers = new ConcurrentHashMap<>();

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Result send(String token, PushMessage message) {
        Result result = answers.getOrDefault(token, Result.SENT);
        if (result == Result.SENT) {
            sent.add(new Sent(token, message));
        }
        return result;
    }

    public void answer(String token, Result result) {
        answers.put(token, result);
    }

    public List<Sent> sent() {
        return List.copyOf(sent);
    }

    /** Waits until at least {@code count} notifications were sent. */
    public List<Sent> await(int count, Duration timeout) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (sent.size() < count && Instant.now().isBefore(deadline)) {
            Thread.sleep(50);
        }
        return sent();
    }

    public void reset() {
        sent.clear();
        answers.clear();
    }
}
