/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.mappers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentMapperRemittanceTest {
    private final PaymentMapper mapper = Mappers.getMapper(PaymentMapper.class);

    @Test
    @DisplayName("should wrap the remittance information into a json array when converting it to bytes")
    void shouldWrapRemittanceInformationIntoJsonArrayWhenConvertingToBytes() {
        byte[] result = mapper.convertStringToRemittanceInformationUnstructuredByteArray("remittance", new ObjectMapper());

        assertEquals("[\"remittance\"]", new String(result, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("should throw IllegalStateException when the remittance information can not be written as json")
    void shouldThrowIllegalStateExceptionWhenRemittanceCanNotBeWritten() throws JsonProcessingException {
        ObjectMapper failing = Mockito.mock(ObjectMapper.class);
        JsonProcessingException cause = new JsonProcessingException("boom") {
        };
        Mockito.when(failing.writeValueAsBytes(Mockito.any())).thenThrow(cause);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                                                      () -> mapper.convertStringToRemittanceInformationUnstructuredByteArray("remittance", failing));

        assertEquals(cause, exception.getCause());
    }
}
