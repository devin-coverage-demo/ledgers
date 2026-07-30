/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl.sender;

import de.adorsys.ledgers.sca.domain.sca.message.MailScaMessage;
import de.adorsys.ledgers.sca.service.SCASender;
import de.adorsys.ledgers.um.api.domain.ScaMethodTypeBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DelegatingScaSendersTest {

    @Mock
    private EmailSender emailSender;

    @Test
    @DisplayName("should hand the message over to the email sender when an email backed sca method is used")
    void send_delegates_message_to_email_sender() {
        MailScaMessage message = new MailScaMessage();
        when(emailSender.send(message)).thenReturn(true);

        for (SCASender<MailScaMessage> sender : emailBackedSenders()) {
            assertTrue(sender.send(message));
        }

        verify(emailSender, times(emailBackedSenders().size())).send(message);
    }

    @Test
    @DisplayName("should report failure when the email sender could not deliver the message")
    void send_returns_false_when_email_sender_fails() {
        MailScaMessage message = new MailScaMessage();
        when(emailSender.send(message)).thenReturn(false);

        for (SCASender<MailScaMessage> sender : emailBackedSenders()) {
            assertFalse(sender.send(message));
        }
    }

    @Test
    @DisplayName("should expose one distinct sca method type per email backed sender")
    void getType_is_distinct_per_sender() {
        List<ScaMethodTypeBO> types = emailBackedSenders().stream()
                                              .map(SCASender::getType)
                                              .collect(Collectors.toList());

        assertEquals(List.of(ScaMethodTypeBO.SMTP_OTP, ScaMethodTypeBO.SMS_OTP,
                             ScaMethodTypeBO.CHIP_OTP, ScaMethodTypeBO.PHOTO_OTP), types);
    }

    private List<SCASender<MailScaMessage>> emailBackedSenders() {
        return List.of(new MailSCASender(emailSender), new SmsOtpSender(emailSender),
                       new ChipOtpSender(emailSender), new PhotoOtpSender(emailSender));
    }
}
