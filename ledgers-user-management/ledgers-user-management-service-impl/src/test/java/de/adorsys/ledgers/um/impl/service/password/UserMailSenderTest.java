/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.um.impl.service.password;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserMailSenderTest {
    private static final String SUBJECT = "Verification";
    private static final String FROM = "noreply@ledgers.de";
    private static final String TO = "user@mail.de";
    private static final String TEXT = "your code is 1234";

    @InjectMocks
    private UserMailSender userMailSender;
    @Mock
    private JavaMailSender sender;

    @Captor
    private ArgumentCaptor<SimpleMailMessage> messageCaptor;

    @Test
    @DisplayName("should send a message carrying the given subject, sender, recipient and text and report success")
    void send_shouldSendMessageWithGivenFields_andReportSuccess() {
        boolean result = userMailSender.send(SUBJECT, FROM, TO, TEXT);

        assertTrue(result);
        verify(sender).send(messageCaptor.capture());
        SimpleMailMessage message = messageCaptor.getValue();
        assertEquals(SUBJECT, message.getSubject());
        assertEquals(FROM, message.getFrom());
        assertArrayEquals(new String[]{TO}, message.getTo());
        assertEquals(TEXT, message.getText());
    }

    @Test
    @DisplayName("should report failure instead of propagating when the mail server rejects the message")
    void send_shouldReportFailure_whenMailExceptionIsThrown() {
        doThrow(new MailSendException("no SMTP service configured")).when(sender).send(any(SimpleMailMessage.class));

        assertFalse(userMailSender.send(SUBJECT, FROM, TO, TEXT));
    }
}
