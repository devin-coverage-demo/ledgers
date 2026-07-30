/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
import de.adorsys.ledgers.postings.api.domain.PostingBO;
import de.adorsys.ledgers.postings.api.domain.PostingLineBO;
import de.adorsys.ledgers.postings.api.domain.PostingStatusBO;
import de.adorsys.ledgers.postings.api.domain.PostingTypeBO;
import de.adorsys.ledgers.postings.db.domain.ChartOfAccount;
import de.adorsys.ledgers.postings.db.domain.Ledger;
import de.adorsys.ledgers.postings.db.domain.LedgerAccount;
import de.adorsys.ledgers.postings.db.domain.Posting;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingRepository;
import de.adorsys.ledgers.util.exception.PostingErrorCode;
import de.adorsys.ledgers.util.exception.PostingModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers what {@link PostingsMockServiceImpl#addPostingsAsBatch} stamps on the mocked postings and
 * how it resolves the referenced accounts.
 */
@ExtendWith(MockitoExtension.class)
@SuppressWarnings("CPD-START")
class PostingsMockServiceImplBatchTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String LEDGER_ID = "ledgerId";
    private static final String ACCOUNT_ID = "accountId";
    private static final String OTHER_ACCOUNT_ID = "otherAccountId";

    @InjectMocks
    private PostingsMockServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private PostingRepository postingRepository;

    @Captor
    private ArgumentCaptor<List<Posting>> postingsCaptor;

    @Test
    @DisplayName("should stamp a generated id, the record time, the resolved ledger and the mocked antecedent data on every posting of the batch")
    void should_stamp_mocked_record_data_on_every_posting_of_the_batch() {
        // Given
        Ledger ledger = ledger();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID)));
        PostingBO first = posting("opr1", BigDecimal.TEN, BigDecimal.TEN);
        first.setId("clientSuppliedId");
        List<PostingBO> postings = List.of(first, posting("opr2", BigDecimal.ONE, BigDecimal.ONE));

        // When
        service.addPostingsAsBatch(postings);

        // Then
        verify(postingRepository, timeout(1000)).saveAll(postingsCaptor.capture());
        List<Posting> saved = postingsCaptor.getValue();
        assertEquals(2, saved.size());
        for (Posting posting : saved) {
            assertNotNull(posting.getId());
            assertNotEquals("clientSuppliedId", posting.getId());
            assertNotNull(posting.getRecordTime());
            assertSame(ledger, posting.getLedger());
            assertEquals("NO HASH - MOCKED TRANSACTION", posting.getAntecedentHash());
            assertEquals("NO ID - MOCKED TRANSACTION", posting.getAntecedentId());
            assertNotNull(posting.getHash());
        }
        assertNotEquals(saved.get(0).getId(), saved.get(1).getId());
        assertEquals(saved.get(0).getRecordTime(), saved.get(1).getRecordTime());
    }

    @Test
    @DisplayName("should denormalise the posting data onto the lines and attach the resolved account when adding a batch")
    void should_attach_resolved_account_and_denormalise_lines_when_adding_batch() {
        // Given
        LedgerAccount account = account(ACCOUNT_ID);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));

        // When
        service.addPostingsAsBatch(List.of(posting("opr1", BigDecimal.TEN, BigDecimal.TEN)));

        // Then
        verify(postingRepository, timeout(1000)).saveAll(postingsCaptor.capture());
        Posting saved = postingsCaptor.getValue().get(0);
        assertSame(account, saved.getLines().get(0).getAccount());
        assertEquals("opr1", saved.getLines().get(0).getOprId());
        assertEquals(saved.getHash(), saved.getLines().get(0).getHash());
        assertEquals(saved.getRecordTime(), saved.getLines().get(0).getRecordTime());
        assertEquals(BigDecimal.TEN, saved.getLines().get(0).getDebitAmount());
    }

    @Test
    @DisplayName("should resolve a repeatedly referenced account only once when adding a batch")
    void should_resolve_repeatedly_referenced_account_only_once() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID)));

        // When
        service.addPostingsAsBatch(List.of(posting("opr1", BigDecimal.TEN, BigDecimal.TEN), posting("opr2", BigDecimal.TEN, BigDecimal.TEN)));

        // Then
        verify(postingRepository, timeout(1000)).saveAll(any());
        verify(ledgerAccountRepository, times(1)).findById(ACCOUNT_ID);
    }

    @Test
    @DisplayName("should resolve every distinct account once when the lines of a posting reference different accounts")
    void should_resolve_every_distinct_account_once() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID)));
        when(ledgerAccountRepository.findById(OTHER_ACCOUNT_ID)).thenReturn(Optional.of(account(OTHER_ACCOUNT_ID)));
        PostingBO posting = posting("opr1", BigDecimal.TEN, BigDecimal.TEN);
        posting.getLines().get(1).getAccount().setId(OTHER_ACCOUNT_ID);

        // When
        service.addPostingsAsBatch(List.of(posting));

        // Then
        verify(postingRepository, timeout(1000)).saveAll(postingsCaptor.capture());
        List<Posting> saved = postingsCaptor.getValue();
        assertEquals(ACCOUNT_ID, saved.get(0).getLines().get(0).getAccount().getId());
        assertEquals(OTHER_ACCOUNT_ID, saved.get(0).getLines().get(1).getAccount().getId());
        verify(ledgerAccountRepository, times(1)).findById(ACCOUNT_ID);
        verify(ledgerAccountRepository, times(1)).findById(OTHER_ACCOUNT_ID);
    }

    @Test
    @DisplayName("should save nothing when a posting later in the batch is unbalanced")
    void should_save_nothing_when_a_later_posting_of_the_batch_is_unbalanced() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID)));
        List<PostingBO> postings = List.of(posting("opr1", BigDecimal.TEN, BigDecimal.TEN), posting("opr2", BigDecimal.TEN, BigDecimal.ONE));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.addPostingsAsBatch(postings));

        // Then
        assertEquals(PostingErrorCode.DOBLE_ENTRY_ERROR, exception.getErrorCode());
        assertEquals("Debit sums up to 10 while credit sums up to 1", exception.getDevMsg());
        verify(postingRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("should propagate LEDGER_NOT_FOUND and save nothing when the ledger of the first posting is unknown")
    void should_propagate_ledger_not_found_when_ledger_of_batch_is_unknown() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        List<PostingBO> postings = List.of(posting("opr1", BigDecimal.TEN, BigDecimal.TEN));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.addPostingsAsBatch(postings));

        // Then
        assertEquals(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        verify(postingRepository, never()).saveAll(any());
    }

    private PostingBO posting(String oprId, BigDecimal debit, BigDecimal credit) {
        PostingBO posting = new PostingBO();
        posting.setOprId(oprId);
        posting.setOprType("oprType");
        posting.setOprDetails("details");
        posting.setRecordUser("recordUser");
        posting.setPstTime(DATE_TIME);
        posting.setPstType(PostingTypeBO.BUSI_TX);
        posting.setPstStatus(PostingStatusBO.POSTED);
        posting.setLedger(ledgerBO());
        posting.setLines(List.of(line(oprId + "Debit", debit, BigDecimal.ZERO), line(oprId + "Credit", BigDecimal.ZERO, credit)));
        return posting;
    }

    private PostingLineBO line(String id, BigDecimal debit, BigDecimal credit) {
        PostingLineBO line = new PostingLineBO();
        LedgerAccountBO accountBO = new LedgerAccountBO();
        accountBO.setId(ACCOUNT_ID);
        line.setId(id);
        line.setAccount(accountBO);
        line.setDebitAmount(debit);
        line.setCreditAmount(credit);
        return line;
    }

    private LedgerAccount account(String id) {
        LedgerAccount account = new LedgerAccount();
        account.setId(id);
        account.setName(id + "Name");
        return account;
    }

    private LedgerBO ledgerBO() {
        LedgerBO ledger = new LedgerBO();
        ledger.setId(LEDGER_ID);
        return ledger;
    }

    private Ledger ledger() {
        ChartOfAccount coa = new ChartOfAccount("coaId", DATE_TIME, "user", "short", "long", "coaName");
        return new Ledger(LEDGER_ID, DATE_TIME, "user", "short", "long", "ledgerName", coa);
    }
}
