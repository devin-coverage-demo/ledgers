/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.mappers;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.adorsys.ledgers.util.exception.DepositErrorCode;
import de.adorsys.ledgers.util.exception.DepositModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SerializeServiceTest {
    private final SerializeService service = new SerializeService(new ObjectMapper());

    @Test
    @DisplayName("should serialize object properties to a json string when the object is serializable")
    void shouldSerializeToJsonStringWhenObjectIsSerializable() {
        String result = service.serializeOprDetails(new Details("payment-1", 5));

        assertEquals("{\"id\":\"payment-1\",\"amount\":5}", result);
    }

    @Test
    @DisplayName("should serialize object properties to json bytes when the object is serializable")
    void shouldSerializeToJsonBytesWhenObjectIsSerializable() {
        byte[] result = service.serializeObjectToBytes(new Details("payment-1", 5));

        assertEquals("{\"id\":\"payment-1\",\"amount\":5}", new String(result, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("should serialize null to the json null literal when no details are given")
    void shouldSerializeNullToJsonNullLiteral() {
        assertEquals("null", service.serializeOprDetails(null));
    }

    @Test
    @DisplayName("should throw DepositModuleException with PAYMENT_PROCESSING_FAILURE when details can not be serialized to a string")
    void shouldThrowDepositModuleExceptionWhenDetailsCanNotBeSerialized() {
        NotSerializable notSerializable = new NotSerializable();

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.serializeOprDetails(notSerializable));

        assertEquals(DepositErrorCode.PAYMENT_PROCESSING_FAILURE, exception.getErrorCode());
        assertTrue(exception.getDevMsg().startsWith("Payment object can't be serialized, error message: "));
    }

    @Test
    @DisplayName("should throw DepositModuleException with PAYMENT_PROCESSING_FAILURE when an object can not be serialized to bytes")
    void shouldThrowDepositModuleExceptionWhenObjectCanNotBeSerializedToBytes() {
        NotSerializable notSerializable = new NotSerializable();

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.serializeObjectToBytes(notSerializable));

        assertEquals(DepositErrorCode.PAYMENT_PROCESSING_FAILURE, exception.getErrorCode());
        assertTrue(exception.getDevMsg().startsWith("Object can't be serialized, error message: "));
    }

    private static class Details {
        private final String id;
        private final int amount;

        Details(String id, int amount) {
            this.id = id;
            this.amount = amount;
        }

        public String getId() {
            return id;
        }

        public int getAmount() {
            return amount;
        }
    }

    /* No accessible properties, Jackson fails with a JsonProcessingException. */
    private static class NotSerializable {
    }
}
