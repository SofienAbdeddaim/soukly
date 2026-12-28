package com.soukly.user.phone;

import java.net.http.HttpClient;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.soukly.user.account.Language;

/**
 * Sends the code with the authentication template of the WhatsApp Business Platform (Cloud API, {@code POST
 * /{phone-number-id}/messages}). The text is Meta's preset one for authentication templates ("<code> is your
 * verification code. For your security, do not share this code."), in the language of the account; the copy-code
 * button carries the code too. Neither the code nor the number is logged.
 */
class WhatsAppOtpSender {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppOtpSender.class);

    private final OtpProperties.WhatsApp properties;
    private final RestClient client;

    WhatsAppOtpSender(OtpProperties otp) {
        this.properties = otp.whatsapp();
        HttpClient http = HttpClient.newBuilder().connectTimeout(otp.connectTimeout()).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(otp.readTimeout());
        this.client = RestClient.builder().requestFactory(requests).baseUrl(properties.baseUrl().toString()).build();
    }

    void send(String phoneE164, String code, Language language) {
        Map<String, Object> body = Map.of(
                "messaging_product", "whatsapp",
                "recipient_type", "individual",
                "to", phoneE164.substring(1),
                "type", "template",
                "template", Map.of(
                        "name", properties.templateName(),
                        "language", Map.of("code", language.code()),
                        "components", List.of(
                                Map.of("type", "body", "parameters", List.of(text(code))),
                                Map.of("type", "button", "sub_type", "url", "index", "0",
                                        "parameters", List.of(text(code))))));
        try {
            client.post()
                    .uri("/{version}/{phoneNumberId}/messages", properties.graphVersion(), properties.phoneNumberId())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Code sent by WhatsApp to {}", PhoneMask.mask(phoneE164));
        } catch (RestClientResponseException e) {
            log.warn("WhatsApp refused the code for {} with {}", PhoneMask.mask(phoneE164), e.getStatusCode().value());
            throw new OtpDeliveryException("WhatsApp refused the code", e);
        } catch (RestClientException e) {
            log.warn("WhatsApp is unavailable: {}", e.getClass().getSimpleName());
            throw new OtpDeliveryException("WhatsApp is unavailable", e);
        }
    }

    private static Map<String, String> text(String value) {
        return Map.of("type", "text", "text", value);
    }
}
