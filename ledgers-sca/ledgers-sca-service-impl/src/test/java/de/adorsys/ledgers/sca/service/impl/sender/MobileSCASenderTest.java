/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl.sender;

import de.adorsys.ledgers.sca.domain.sca.message.MailScaMessage;
import de.adorsys.ledgers.um.api.domain.ScaMethodTypeBO;
import de.adorsys.ledgers.util.exception.ScaModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static de.adorsys.ledgers.util.exception.SCAErrorCode.SCA_METHOD_NOT_SUPPORTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobileSCASenderTest {
    private final MobileSCASender sender = new MobileSCASender();

    @Test
    @DisplayName("should fail with SCA_METHOD_NOT_SUPPORTED when sending via the mobile method")
    void send_not_supported() {
        MailScaMessage message = new MailScaMessage();
        ScaModuleException exception = assertThrows(ScaModuleException.class, () -> sender.send(message));

        assertSame(SCA_METHOD_NOT_SUPPORTED, exception.getErrorCode());
        assertTrue(exception.getDevMsg().contains("PHONE"), "dev message should name the unsupported channel");
    }

    @Test
    @DisplayName("should register itself for the MOBILE sca method when queried for its type")
    void getType() {
        assertEquals(ScaMethodTypeBO.MOBILE, sender.getType());
    }
}
