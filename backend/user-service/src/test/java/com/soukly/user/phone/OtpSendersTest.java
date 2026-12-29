package com.soukly.user.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.soukly.user.account.Language;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link WhatsAppOtpSender} and {@link TwilioSmsSender} against a local HTTP server that plays the Graph API and
 * Twilio. The real providers are never called.
 */
@ExtendWith(OutputCaptureExtension.class)
class OtpSendersTest {

    private static final String NUMBER = "+21620123456";
    private static final String CODE = "482913";

    private final JsonMapper json = JsonMapper.builder().build();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private HttpServer server;

    private record Request(String method, String path, String authorization, String contentType, String body) {
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void whatsAppSendsTheAuthenticationTemplateWithTheCodeInTheBodyAndTheButton(CapturedOutput output) {
        new WhatsAppOtpSender(properties()).send(NUMBER, CODE, Language.AR);

        Request request = requests.getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v26.0/1234567890/messages");
        assertThat(request.authorization()).isEqualTo("Bearer wa-token");
        JsonNode body = json.readTree(request.body());
        assertThat(body.get("messaging_product").asString()).isEqualTo("whatsapp");
        assertThat(body.get("to").asString()).isEqualTo("21620123456");
        assertThat(body.get("type").asString()).isEqualTo("template");
        JsonNode template = body.get("template");
        assertThat(template.get("name").asString()).isEqualTo("soukly_code");
        assertThat(template.get("language").get("code").asString()).isEqualTo("ar");
        assertThat(template.get("components").get(0).get("type").asString()).isEqualTo("body");
        assertThat(template.get("components").get(0).get("parameters").get(0).get("text").asString()).isEqualTo(CODE);
        JsonNode button = template.get("components").get(1);
        assertThat(button.get("type").asString()).isEqualTo("button");
        assertThat(button.get("sub_type").asString()).isEqualTo("url");
        assertThat(button.get("index").asString()).isEqualTo("0");
        assertThat(button.get("parameters").get(0).get("text").asString()).isEqualTo(CODE);
        assertThat(output.getAll()).doesNotContain(CODE).doesNotContain("20123456").contains("+216 •• ••• 456");
    }

    @Test
    void aRefusalOfWhatsAppIsADeliveryFailure() {
        status.set(400);
        assertThatThrownBy(() -> new WhatsAppOtpSender(properties()).send(NUMBER, CODE, Language.FR))
                .isInstanceOf(OtpDeliveryException.class);
    }

    @Test
    void theWhatsAppReplyIsAFreeFormText(CapturedOutput output) {
        new CloudWhatsAppReplier(properties()).reply(NUMBER, "Soukly: your number is verified. Thank you!");

        Request request = requests.getFirst();
        assertThat(request.path()).isEqualTo("/v26.0/1234567890/messages");
        assertThat(request.authorization()).isEqualTo("Bearer wa-token");
        JsonNode body = json.readTree(request.body());
        assertThat(body.get("to").asString()).isEqualTo("21620123456");
        assertThat(body.get("type").asString()).isEqualTo("text");
        assertThat(body.get("text").get("body").asString()).isEqualTo("Soukly: your number is verified. Thank you!");
        assertThat(output.getAll()).doesNotContain("20123456");
    }

    @Test
    void aFailedWhatsAppReplyIsOnlyLogged() {
        status.set(500);
        new CloudWhatsAppReplier(properties()).reply(NUMBER, "Soukly");
        assertThat(requests).hasSize(1);
    }

    @Test
    void theWhatsAppTemplateIsOffWithoutItsName() {
        assertThat(new OtpProperties.WhatsApp("wa-token", "1234567890", "", "v26.0", null).configured()).isFalse();
        assertThat(new OtpProperties.WhatsApp("wa-token", "1234567890", "", "v26.0", null).canSend()).isTrue();
        assertThat(new OtpProperties.WhatsAppLink("+216 50 000 000", "s", "t", Duration.ofMinutes(30), 20, false)
                .digits()).isEqualTo("21650000000");
    }

    @Test
    void theWhatsAppRepliesHaveNoLinkInEveryLanguage() {
        ResourceBundleMessageSource messages = messages();
        for (Language language : Language.values()) {
            for (String key : List.of("verified", "other-number", "expired", "taken")) {
                assertThat(messages.getMessage("otp.whatsapp." + key, null, language.locale())).startsWith("Soukly")
                        .doesNotContain("http").doesNotContain("{");
            }
        }
        assertThat(messages.getMessage("otp.whatsapp.other-number", null, Language.EN.locale()))
                .contains("account's number");
    }

    @Test
    void twilioSendsTheTextOfTheLanguageFromTheConfiguredSender(CapturedOutput output) {
        new TwilioSmsSender(properties(), messages()).send(NUMBER, CODE, Language.FR);

        Request request = requests.getFirst();
        assertThat(request.path()).isEqualTo("/2010-04-01/Accounts/AC123/Messages.json");
        assertThat(request.authorization()).isEqualTo("Basic " + java.util.Base64.getEncoder()
                .encodeToString("AC123:sms-token".getBytes(StandardCharsets.UTF_8)));
        assertThat(request.contentType()).startsWith("application/x-www-form-urlencoded");
        String form = URLDecoder.decode(request.body(), StandardCharsets.UTF_8);
        assertThat(form).contains("To=+21620123456").contains("From=Soukly")
                .contains("Body=Soukly : votre code est 482913. Ne le partagez jamais.");
        assertThat(output.getAll()).doesNotContain(CODE).doesNotContain("20123456");
    }

    @Test
    void theTextsHaveNoLinkInEveryLanguage() {
        TwilioSmsSender sms = new TwilioSmsSender(properties(), messages());
        for (Language language : Language.values()) {
            assertThat(sms.text(CODE, language.locale())).contains(CODE).contains("Soukly").doesNotContain("http");
        }
        assertThat(sms.text(CODE, Language.AR.locale())).isEqualTo("Soukly: رمزك هو 482913. لا تشاركه أبدًا.");
    }

    @Test
    void aMessagingServiceIsUsedInsteadOfASender() {
        OtpProperties base = properties();
        OtpProperties withService = new OtpProperties(base.codeTtl(), base.maxAttempts(), base.resendAfter(),
                base.maxPerHour(), base.maxPerDay(), base.connectTimeout(), base.readTimeout(), base.whatsapp(),
                base.whatsappLink(), new OtpProperties.Sms("AC123", "secret", "SK456", "MG789", base.sms().baseUrl()));
        new TwilioSmsSender(withService, messages()).send(NUMBER, CODE, Language.EN);

        Request request = requests.getFirst();
        assertThat(request.authorization()).isEqualTo("Basic " + java.util.Base64.getEncoder()
                .encodeToString("SK456:secret".getBytes(StandardCharsets.UTF_8)));
        assertThat(URLDecoder.decode(request.body(), StandardCharsets.UTF_8)).contains("MessagingServiceSid=MG789")
                .doesNotContain("From=");
    }

    @Test
    void aRefusalOfTwilioIsADeliveryFailure() {
        status.set(401);
        assertThatThrownBy(() -> new TwilioSmsSender(properties(), messages()).send(NUMBER, CODE, Language.FR))
                .isInstanceOf(OtpDeliveryException.class);
    }

    @Test
    void theSenderOffersTheConfiguredChannelsWhatsAppFirst() {
        assertThat(new ConfiguredOtpSender(null, null).enabled()).isFalse();
        assertThat(new ConfiguredOtpSender(new WhatsAppOtpSender(properties()),
                new TwilioSmsSender(properties(), messages())).channels())
                .containsExactly(OtpChannel.WHATSAPP, OtpChannel.SMS);
        assertThat(new ConfiguredOtpSender(null, new TwilioSmsSender(properties(), messages())).channels())
                .containsExactly(OtpChannel.SMS);
    }

    private OtpProperties properties() {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        return new OtpProperties(Duration.ofMinutes(10), 5, Duration.ofSeconds(60), 3, 10, Duration.ofSeconds(2),
                Duration.ofSeconds(2),
                new OtpProperties.WhatsApp("wa-token", "1234567890", "soukly_code", "v26.0", base),
                new OtpProperties.WhatsAppLink("21650000000", "app-secret", "verify-token", Duration.ofMinutes(30),
                        20, true),
                new OtpProperties.Sms("AC123", "sms-token", null, "Soukly", base));
    }

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("otp/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        messages.setAlwaysUseMessageFormat(true);
        return messages;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.add(new Request(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
