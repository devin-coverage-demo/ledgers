/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.domain.MockBookingDetailsBO;
import de.adorsys.ledgers.deposit.api.service.DepositAccountConfigService;
import de.adorsys.ledgers.deposit.api.service.mappers.SerializeService;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
import de.adorsys.ledgers.postings.api.domain.PostingBO;
import de.adorsys.ledgers.postings.api.service.LedgerService;
import de.adorsys.ledgers.postings.api.service.PostingMockService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceImplErrorTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final String FAILURE_MESSAGE = "serialization failed";

    @InjectMocks
    private TransactionServiceImpl transactionService;
    @Mock
    private SerializeService serializeService;
    @Mock
    private PostingMockService postingService;
    @Mock
    private LedgerService ledgerService;
    @Mock
    private DepositAccountConfigService depositAccountConfigService;

    @Test
    @DisplayName("should collect the failure and keep booking the remaining transactions when one transaction can not be prepared")
    void shouldCollectFailureAndBookRemainingWhenOneTransactionFails() {
        MockBookingDetailsBO failing = details("failing-account", BigDecimal.TEN);
        MockBookingDetailsBO succeeding = details("valid-account", BigDecimal.TEN);
        when(depositAccountConfigService.getLedger()).thenReturn("ledger");
        when(ledgerService.findLedgerByName("ledger")).thenReturn(Optional.of(new LedgerBO("ledger", null)));
        when(serializeService.serializeOprDetails(any())).thenAnswer(invocation -> {
            if (invocation.getArgument(0).toString().contains("failing-account")) {
                throw new IllegalStateException(FAILURE_MESSAGE);
            }
            return "{}";
        });

        Map<String, String> errors = transactionService.bookMockTransaction(List.of(failing, succeeding));

        assertEquals(1, errors.size());
        assertEquals(FAILURE_MESSAGE, errors.get(failing.toString()));

        ArgumentCaptor<List<PostingBO>> captor = ArgumentCaptor.forClass(List.class);
        verify(postingService).addPostingsAsBatch(captor.capture());
        assertEquals(1, captor.getValue().size());
    }

    @Test
    @DisplayName("should report no errors and book nothing when the transaction list is empty")
    void shouldReportNoErrorsAndBookNothingWhenListIsEmpty() {
        when(depositAccountConfigService.getLedger()).thenReturn("ledger");
        when(ledgerService.findLedgerByName("ledger")).thenReturn(Optional.of(new LedgerBO("ledger", null)));

        Map<String, String> errors = transactionService.bookMockTransaction(List.of());

        assertTrue(errors.isEmpty());
        verify(postingService).addPostingsAsBatch(List.of());
    }

    private MockBookingDetailsBO details(String userAccount, BigDecimal amount) {
        MockBookingDetailsBO details = new MockBookingDetailsBO();
        details.setUserAccount(userAccount);
        details.setOtherAccount("other-account");
        details.setBookingDate(LocalDate.now());
        details.setValueDate(LocalDate.now());
        details.setRemittance("remittance");
        details.setCrDrName("name");
        details.setAmount(amount);
        details.setCurrency(EUR);
        return details;
    }
}
