/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl.message;

import de.adorsys.ledgers.sca.domain.AuthCodeDataBO;
import de.adorsys.ledgers.sca.domain.OpTypeBO;
import de.adorsys.ledgers.sca.domain.sca.message.MailScaMessage;
import de.adorsys.ledgers.sca.domain.sca.message.PushScaMessage;
import de.adorsys.ledgers.um.api.domain.ScaMethodTypeBO;
import de.adorsys.ledgers.um.api.domain.ScaUserDataBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static de.adorsys.ledgers.sca.service.impl.message.OtpHandlerHelper.EMAIL;
import static de.adorsys.ledgers.sca.service.impl.message.OtpHandlerHelper.PUSH_VALUE;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OtpMessageHandlerFallbackTest {
    private static final String TAN = "123456";
    private static final String USER_MESSAGE_TEMPLATE = "Operation specific message, tan: %s";

    @Test
    @DisplayName("should fall back to the user message of the operation when no email body template is configured")
    void emailHandler_getMessage_blank_template() {
        EmailOtpMessageHandler handler = new EmailOtpMessageHandler();
        ReflectionTestUtils.setField(handler, "authCodeEmailBody", " ");
        ReflectionTestUtils.setField(handler, "subject", "subject");
        ReflectionTestUtils.setField(handler, "from", "noreply@adorsys.de");

        MailScaMessage message = handler.getMessage(authData(), scaData(ScaMethodTypeBO.SMTP_OTP), TAN);

        assertEquals("Operation specific message, tan: " + TAN, message.getMessage());
        assertEquals("subject", message.getSubject());
        assertEquals("noreply@adorsys.de", message.getFrom());
        assertEquals(EMAIL, message.getTo());
    }

    @Test
    @DisplayName("should fall back to the user message of the operation when no push body template is configured")
    void pushHandler_getMessage_blank_template() {
        PushOtpMessageHandler handler = new PushOtpMessageHandler();
        ReflectionTestUtils.setField(handler, "authCodePushBody", null);

        PushScaMessage message = handler.getMessage(authData(), scaData(ScaMethodTypeBO.PUSH_OTP), TAN);

        assertEquals("Operation specific message, tan: " + TAN, message.getMessage());
        assertEquals("PUT", message.getHttpMethod());
        assertEquals("http://localhost:8080/sendit-here", message.getUrl().toString());
    }

    @Test
    @DisplayName("should announce the sca method it handles when the resolver asks for the handler type")
    void getType_per_handler() {
        assertEquals(ScaMethodTypeBO.SMTP_OTP, new EmailOtpMessageHandler().getType());
        assertEquals(ScaMethodTypeBO.PUSH_OTP, new PushOtpMessageHandler().getType());
        assertEquals(ScaMethodTypeBO.APP_OTP, new AppOtpMessageHandler().getType());
    }

    private AuthCodeDataBO authData() {
        return new AuthCodeDataBO("login", "scaDataId", "opId", "externalId",
                                  USER_MESSAGE_TEMPLATE, 100, OpTypeBO.PAYMENT, "authId", 100);
    }

    private ScaUserDataBO scaData(ScaMethodTypeBO methodType) {
        return new ScaUserDataBO("scaDataId", methodType,
                                 methodType == ScaMethodTypeBO.PUSH_OTP ? PUSH_VALUE : EMAIL, true, TAN, true);
    }
}
