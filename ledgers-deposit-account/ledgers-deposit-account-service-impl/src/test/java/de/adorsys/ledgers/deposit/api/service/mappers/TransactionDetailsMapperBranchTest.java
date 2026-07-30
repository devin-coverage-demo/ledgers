/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.mappers;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.adorsys.ledgers.deposit.api.domain.TransactionDetailsBO;
import de.adorsys.ledgers.postings.api.domain.PostingLineBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionDetailsMapperBranchTest {
    private final TransactionDetailsMapper mapper = new TransactionDetailsMapper(new ObjectMapper());

    @Test
    @DisplayName("should return empty transaction details when the posting line carries no details")
    void shouldReturnEmptyTransactionDetailsWhenPostingLineHasNoDetails() {
        PostingLineBO line = new PostingLineBO();
        line.setCreditAmount(BigDecimal.ONE);
        line.setDetails(null);

        TransactionDetailsBO result = mapper.toTransactionSigned(line);

        assertEquals(new TransactionDetailsBO(), result);
    }

    @Test
    @DisplayName("should throw IllegalStateException when the posting line details are not valid json")
    void shouldThrowIllegalStateExceptionWhenDetailsAreNotValidJson() {
        PostingLineBO line = new PostingLineBO();
        line.setCreditAmount(BigDecimal.ONE);
        line.setDetails("{not-json");

        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> mapper.toTransactionSigned(line));

        assertTrue(exception.getCause() instanceof java.io.IOException);
    }

    @Test
    @DisplayName("should throw NullPointerException when a credit-less posting line has no details to sign")
    void shouldThrowNullPointerExceptionWhenCreditLessPostingLineHasNoDetails() {
        PostingLineBO line = new PostingLineBO();
        line.setCreditAmount(BigDecimal.ZERO);
        line.setDetails(null);

        assertThrows(NullPointerException.class, () -> mapper.toTransactionSigned(line));
    }
}
