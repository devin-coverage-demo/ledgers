/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl.sender;

import de.adorsys.ledgers.sca.domain.sca.message.AppScaMessage;
import de.adorsys.ledgers.sca.domain.sca.message.PushScaMessage;
import de.adorsys.ledgers.um.api.domain.ScaMethodTypeBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;

import static de.adorsys.ledgers.sca.service.impl.message.OtpHandlerHelper.APP_URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestScaSendersResponseTest {
    private static final String PUSH_URL = "http://localhost:8080/sendit-here";
    private static final String PUSH_MESSAGE = "your tan is 123456";

    @Mock
    private RestTemplate template;

    @InjectMocks
    private AppOtpSender appOtpSender;

    @Test
    @DisplayName("should report failure when the socket service answers with a non 2xx status")
    void appOtpSender_send_non_2xx_status() {
        when(template.exchange(eq(APP_URL), eq(HttpMethod.POST), any(), eq(Void.class)))
                .thenReturn(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build());

        assertFalse(appOtpSender.send(appMessage()));
    }

    @Test
    @DisplayName("should forward the whole app message as request body when notifying the socket service")
    void appOtpSender_send_forwards_message_as_body() {
        ArgumentCaptor<HttpEntity<AppScaMessage>> captor = captor();
        when(template.exchange(eq(APP_URL), eq(HttpMethod.POST), captor.capture(), eq(Void.class)))
                .thenReturn(ResponseEntity.accepted().build());
        AppScaMessage message = appMessage();

        assertTrue(appOtpSender.send(message));
        assertEquals(message, captor.getValue().getBody());
    }

    @Test
    @DisplayName("should register itself for the APP_OTP sca method when queried for its type")
    void appOtpSender_getType() {
        assertEquals(ScaMethodTypeBO.APP_OTP, appOtpSender.getType());
    }

    @Test
    @DisplayName("should report failure when the push endpoint answers with a non 2xx status")
    void pushOtpSender_send_non_2xx_status() {
        PushOtpSender sender = new PushOtpSender(template);
        when(template.exchange(any(URI.class), eq(HttpMethod.PUT), any(), eq(Void.class)))
                .thenReturn(ResponseEntity.status(HttpStatus.BAD_REQUEST).build());

        assertFalse(sender.send(pushMessage()));
    }

    @Test
    @DisplayName("should send only the message text to the configured push url when pushing a tan")
    void pushOtpSender_send_forwards_text_to_url() {
        PushOtpSender sender = new PushOtpSender(template);
        ArgumentCaptor<HttpEntity<String>> captor = captor();
        when(template.exchange(eq(URI.create(PUSH_URL)), eq(HttpMethod.PUT), captor.capture(), eq(Void.class)))
                .thenReturn(ResponseEntity.noContent().build());

        assertTrue(sender.send(pushMessage()));
        assertEquals(PUSH_MESSAGE, captor.getValue().getBody());
    }

    @Test
    @DisplayName("should report failure and not propagate the error when the push endpoint is unreachable")
    void pushOtpSender_send_rest_client_exception() {
        PushOtpSender sender = new PushOtpSender(template);
        when(template.exchange(any(URI.class), eq(HttpMethod.PUT), any(), eq(Void.class)))
                .thenThrow(new RestClientException("connection refused"));

        assertFalse(sender.send(pushMessage()));
        verify(template).exchange(any(URI.class), eq(HttpMethod.PUT), any(), eq(Void.class));
    }

    @Test
    @DisplayName("should register itself for the PUSH_OTP sca method when queried for its type")
    void pushOtpSender_getType() {
        assertEquals(ScaMethodTypeBO.PUSH_OTP, new PushOtpSender(template).getType());
    }

    private AppScaMessage appMessage() {
        AppScaMessage message = new AppScaMessage();
        message.setSocketServiceHttpMethod("POST");
        message.setSocketServicePath(APP_URL);
        message.setAuthCode("123456");
        return message;
    }

    private PushScaMessage pushMessage() {
        PushScaMessage message = new PushScaMessage();
        message.setHttpMethod("PUT");
        message.setUrl(URI.create(PUSH_URL));
        message.setMessage(PUSH_MESSAGE);
        return message;
    }

    @SuppressWarnings("unchecked")
    private <T> ArgumentCaptor<HttpEntity<T>> captor() {
        return ArgumentCaptor.forClass(HttpEntity.class);
    }
}
