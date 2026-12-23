package com.soukly.messaging.support;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.testcontainers.redpanda.RedpandaContainer;

/**
 * Redpanda of the tests: the image of docker-compose.yml (SETUP-02), started once for every test class.
 */
public final class TestRedpanda {

    @SuppressWarnings("resource") // stopped by Testcontainers (Ryuk) when the JVM exits
    private static final RedpandaContainer CONTAINER = new RedpandaContainer("redpandadata/redpanda:v26.2.4");

    private static volatile boolean started;

    private TestRedpanda() {
    }

    public static synchronized String bootstrapServers() {
        if (!started) {
            CONTAINER.start();
            started = true;
        }
        return CONTAINER.getBootstrapServers();
    }

    /** Publishes a record as another service would (CHAT-05: listing and user events), and waits for the broker. */
    public static void send(String topic, String key, String value) {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(config)) {
            producer.send(new ProducerRecord<>(topic, key, value)).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Could not publish to " + topic, e);
        }
    }

    /**
     * Reads {@code topic} from its beginning until the records accepted by {@code filter} satisfy {@code done}, or
     * the timeout; returns the accepted records in the order of each partition.
     */
    public static List<ConsumerRecord<String, String>> read(String topic,
            Predicate<ConsumerRecord<String, String>> filter, Predicate<List<ConsumerRecord<String, String>>> done,
            Duration timeout) {
        List<ConsumerRecord<String, String>> accepted = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers(),
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            // Every partition from its beginning, without a consumer group (no rebalance to wait for)
            List<TopicPartition> partitions = consumer.partitionsFor(topic).stream()
                    .map(partition -> new TopicPartition(topic, partition.partition())).toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Instant deadline = Instant.now().plus(timeout);
            while (Instant.now().isBefore(deadline) && !done.test(accepted)) {
                consumer.poll(Duration.ofMillis(200)).forEach(record -> {
                    if (filter.test(record)) {
                        accepted.add(record);
                    }
                });
            }
        }
        return accepted;
    }

    /** Records of {@code topic} with this key, read until {@code expected} of them arrived or the timeout. */
    public static List<ConsumerRecord<String, String>> readKey(String topic, String key, int expected,
            Duration timeout) {
        return read(topic, record -> key.equals(record.key()), records -> records.size() >= expected, timeout);
    }
}
