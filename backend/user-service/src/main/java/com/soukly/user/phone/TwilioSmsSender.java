package com.soukly.user.phone;

import java.net.http.HttpClient;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.soukly.user.account.Language;

/**
 * Sends the code by SMS through Twilio's Messages API ({@code POST /2010-04-01/Accounts/{sid}/Messages.json}). The
 * text is {@code otp/messages_{fr,ar,en}.properties}, in the language of the account, without any link. Neither the
 * code nor the number is logged.
 */
class TwilioSmsSender {

    private static final Logger log = LoggerFactory.getLogger(TwilioSmsSender.class);

    private final OtpProperties.Sms properties;
    private final MessageSource messages;
    private final RestClient client;

    TwilioSmsSender(OtpProperties otp, MessageSource messages) {
        this.properties = otp.sms();
        this.messages = messages;
        HttpClient http = HttpClient.newBuilder().connectTimeout(otp.connectTimeout()).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(otp.readTimeout());
        String user = properties.apiKeySid() == null || properties.apiKeySid().isBlank() ? properties.accountSid()
                : properties.apiKeySid();
        this.client = RestClient.builder()
                .requestFactory(requests)
                .baseUrl(properties.baseUrl().toString())
                .defaultHeaders(headers -> headers.setBasicAuth(user, properties.authToken()))
                .build();
    }

    void send(String phoneE164, String code, Language language) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", phoneE164);
        form.add("Body", text(code, language.locale()));
        if (properties.from().startsWith("MG")) {
            form.add("MessagingServiceSid", properties.from());
        } else {
            form.add("From", properties.from());
        }
        try {
            client.post()
                    .uri("/2010-04-01/Accounts/{sid}/Messages.json", properties.accountSid())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Code sent by SMS to {}", PhoneMask.mask(phoneE164));
        } catch (RestClientResponseException e) {
            log.warn("The SMS provider refused the code for {} with {}", PhoneMask.mask(phoneE164),
                    e.getStatusCode().value());
            throw new OtpDeliveryException("The SMS provider refused the code", e);
        } catch (RestClientException e) {
            log.warn("The SMS provider is unavailable: {}", e.getClass().getSimpleName());
            throw new OtpDeliveryException("The SMS provider is unavailable", e);
        }
    }

    String text(String code, Locale locale) {
        return messages.getMessage("otp.sms", new Object[] { code }, locale);
    }
}
