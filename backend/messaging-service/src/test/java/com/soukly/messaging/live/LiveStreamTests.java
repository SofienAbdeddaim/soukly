package com.soukly.messaging.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestJwks;
import com.soukly.messaging.support.TestServices;

/**
 * Live updates through {@code GET /conversations/stream} (CHAT-02), read over a real HTTP connection like the front
 * end does with {@code fetch}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = { "soukly.messaging.live.heartbeat-interval=300ms", "soukly.messaging.live.max-streams-per-user=2" })
class LiveStreamTests extends IntegrationTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private LiveStreams streams;

    private final List<Stream> opened = new ArrayList<>();
    private UUID buyer;
    private UUID seller;
    private UUID listing;

    @BeforeEach
    void members() {
        buyer = TestServices.member("Karim B.");
        seller = TestServices.member("Mohamed B.");
        listing = TestServices.onlineListing(seller);
    }

    @AfterEach
    void close() {
        opened.forEach(Stream::close);
    }

    @Test
    void theStreamNeedsAToken() throws Exception {
        HttpResponse<Void> response = HTTP.send(HttpRequest.newBuilder(uri()).GET().build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void theStreamStartsReadyAndIsNeverCachedNorBuffered() throws Exception {
        Stream stream = open(seller);

        assertThat(stream.header("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE));
        assertThat(stream.header("Cache-Control")).hasValue("no-store, no-transform");
        assertThat(stream.header("X-Accel-Buffering")).hasValue("no");
        assertThat(stream.next().name).isEqualTo("ready");
    }

    @Test
    void theSellerGetsTheFirstMessageOfABuyerLiveWithTheirBadge() throws Exception {
        Stream sellerStream = ready(open(seller));

        String conversation = start(buyer, "Bonjour, toujours disponible ?");

        Event event = sellerStream.next("message");
        assertThat((String) JsonPath.read(event.data, "$.conversationId")).isEqualTo(conversation);
        assertThat((String) JsonPath.read(event.data, "$.message.body")).isEqualTo("Bonjour, toujours disponible ?");
        assertThat((Boolean) JsonPath.read(event.data, "$.message.sentByMe")).isFalse();
        assertThat((Integer) JsonPath.read(event.data, "$.unreadConversations")).isEqualTo(1);
    }

    @Test
    void theEventOfAMessageSaysWhenItsRecipientIsOnline() throws Exception {
        ready(open(seller));

        start(buyer, "Bonjour");

        // No push for a recipient who sees the message live (CHAT-03)
        assertThat(jdbc.queryForObject("SELECT payload->'data'->>'recipientOnline' FROM outbox_events "
                + "WHERE aggregate_id = ? AND type = 'message.sent'", String.class, seller)).isEqualTo("true");
    }

    @Test
    void theOtherDevicesOfTheSenderGetTheirOwnMessage() throws Exception {
        Stream buyerPhone = ready(open(buyer));

        start(buyer, "Bonjour");

        Event event = buyerPhone.next("message");
        assertThat((Boolean) JsonPath.read(event.data, "$.message.sentByMe")).isTrue();
        assertThat((Boolean) JsonPath.read(event.data, "$.message.read")).isFalse();
        assertThat((Integer) JsonPath.read(event.data, "$.unreadConversations")).isZero();
    }

    @Test
    void theBuyerLearnsWhenTheSellerReadsOrAnswers() throws Exception {
        String conversation = start(buyer, "Bonjour");
        Stream buyerStream = ready(open(buyer));
        Stream sellerStream = ready(open(seller));

        mockMvc.perform(post("/conversations/{id}/read", conversation).header(HttpHeaders.AUTHORIZATION, bearer(seller)))
                .andExpect(status().isNoContent());

        assertThat((String) JsonPath.read(buyerStream.next("read").data, "$.conversationId")).isEqualTo(conversation);
        assertThat((Integer) JsonPath.read(sellerStream.next("unread").data, "$.unreadConversations")).isZero();

        // Reading again changes nothing, so nothing is sent; answering is the next event the buyer gets
        mockMvc.perform(post("/conversations/{id}/read", conversation).header(HttpHeaders.AUTHORIZATION, bearer(seller)))
                .andExpect(status().isNoContent());
        send(seller, conversation, "Oui, toujours");
        Event answer = buyerStream.nextEvent();
        assertThat(answer.name).isEqualTo("message");
        assertThat((String) JsonPath.read(answer.data, "$.message.body")).isEqualTo("Oui, toujours");
        assertThat((Integer) JsonPath.read(answer.data, "$.unreadConversations")).isEqualTo(1);
    }

    @Test
    void answeringAnUnreadConversationMarksItReadForTheOtherSide() throws Exception {
        String conversation = start(buyer, "Bonjour");
        Stream buyerStream = ready(open(buyer));

        send(seller, conversation, "Oui, toujours");

        assertThat(buyerStream.next("message").name).isEqualTo("message");
        assertThat((String) JsonPath.read(buyerStream.next("read").data, "$.conversationId")).isEqualTo(conversation);
    }

    @Test
    void aMessageThatIsRefusedSendsNothing() throws Exception {
        Stream sellerStream = ready(open(seller));

        mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(buyer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listing + "\",\"body\":\"   \"}"))
                .andExpect(status().isBadRequest());

        assertThat(sellerStream.poll(Duration.ofMillis(500))).isEmpty();
    }

    @Test
    void aCommentKeepsTheConnectionOpen() throws Exception {
        Stream stream = ready(open(seller));

        assertThat(stream.next().name).isEqualTo("ping");
    }

    @Test
    void beyondTheLimitTheOldestStreamOfAMemberCloses() throws Exception {
        Stream first = ready(open(seller));
        ready(open(seller));
        ready(open(seller));

        assertThat(first.awaitEnd(Duration.ofSeconds(5))).isTrue();
        assertThat(streams.streamsOf(seller)).isEqualTo(2);
    }

    // -- helpers

    private URI uri() {
        return URI.create("http://localhost:" + port + "/conversations/stream");
    }

    private Stream open(UUID userId) throws Exception {
        HttpResponse<java.io.InputStream> response = HTTP.send(
                HttpRequest.newBuilder(uri()).header(HttpHeaders.AUTHORIZATION, bearer(userId)).GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(response.statusCode()).isEqualTo(200);
        Stream stream = new Stream(response);
        opened.add(stream);
        return stream;
    }

    private static Stream ready(Stream stream) throws InterruptedException {
        assertThat(stream.next().name).isEqualTo("ready");
        return stream;
    }

    private String start(UUID from, String body) throws Exception {
        String response = mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(from))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listing + "\",\"body\":\"" + body + "\"}"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(response, "$.conversation.id");
    }

    private void send(UUID from, String conversation, String body) throws Exception {
        mockMvc.perform(post("/conversations/{id}/messages", conversation).header(HttpHeaders.AUTHORIZATION, bearer(from))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"" + body + "\"}"))
                .andExpect(status().isCreated());
    }

    private static String bearer(UUID userId) {
        return "Bearer " + TestJwks.token(userId);
    }

    private record Event(String name, String data) {
    }

    /** An open stream, parsed in the background: one queue entry per event ({@code ping} for a comment). */
    private static final class Stream {

        private static final Event END = new Event("", "");

        private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
        private final java.io.InputStream body;
        private final java.net.http.HttpHeaders rawHeaders;

        Stream(HttpResponse<java.io.InputStream> response) {
            this.body = response.body();
            this.rawHeaders = response.headers();
            Thread.ofVirtual().start(this::read);
        }

        java.util.Optional<String> header(String name) {
            return rawHeaders.firstValue(name);
        }

        private void read() {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
                String name = "message";
                StringBuilder data = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith(":")) {
                        events.add(new Event("ping", ""));
                    } else if (line.startsWith("event:")) {
                        name = line.substring(6).strip();
                    } else if (line.startsWith("data:")) {
                        data.append(line.substring(5).strip());
                    } else if (line.isEmpty() && !data.isEmpty()) {
                        events.add(new Event(name, data.toString()));
                        name = "message";
                        data.setLength(0);
                    }
                }
            } catch (Exception e) {
                // closed by the test
            }
            events.add(END);
        }

        Event next() throws InterruptedException {
            Event event = events.poll(5, TimeUnit.SECONDS);
            assertThat(event).as("an event within 5 s").isNotNull().isNotEqualTo(END);
            return event;
        }

        /** The next event that is not a heartbeat. */
        Event nextEvent() throws InterruptedException {
            Event event = next();
            while (event.name.equals("ping")) {
                event = next();
            }
            return event;
        }

        /** The next event named {@code name}, skipping heartbeats. */
        Event next(String name) throws InterruptedException {
            Event event = nextEvent();
            assertThat(event.name).isEqualTo(name);
            return event;
        }

        java.util.Optional<Event> poll(Duration wait) throws InterruptedException {
            long end = System.nanoTime() + wait.toNanos();
            while (System.nanoTime() < end) {
                Event event = events.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (event != null && !event.name.equals("ping")) {
                    return java.util.Optional.of(event);
                }
            }
            return java.util.Optional.empty();
        }

        boolean awaitEnd(Duration wait) throws InterruptedException {
            long end = System.nanoTime() + wait.toNanos();
            while (System.nanoTime() < end) {
                if (events.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS) == END) {
                    return true;
                }
            }
            return false;
        }

        void close() {
            try {
                body.close();
            } catch (Exception e) {
                // already closed
            }
        }
    }
}
