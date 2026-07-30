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
import de.adorsys.ledgers.postings.db.domain.PostingLine;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingRepository;
import de.adorsys.ledgers.util.exception.PostingErrorCode;
import de.adorsys.ledgers.util.exception.PostingModuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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

@ExtendWith(MockitoExtension.class)
class PostingsMockServiceImplStateTest {
    private static final String LEDGER_ID = "ledgerId";
    private static final String ACCOUNT_ID = "accountId";
    private static final String OPR_ID = "oprId";
    private static final LocalDateTime PST_TIME = LocalDateTime.of(2021, 8, 9, 10, 11);

    @InjectMocks
    private PostingsMockServiceImpl service;

    @Mock
    private PostingRepository postingRepository;
    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @Test
    void should_stamp_mocked_hash_markers_ledger_and_record_time_on_every_posting_of_the_batch() {
        // Given
        Ledger ledger = ledger();
        LedgerAccount account = account();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));

        // When
        service.addPostingsAsBatch(List.of(postingBO(BigDecimal.TEN, BigDecimal.TEN)));

        // Then
        List<Posting> saved = captureSavedBatch();
        assertEquals(1, saved.size());
        Posting posting = saved.get(0);
        assertNotNull(posting.getId());
        assertNotEquals("submittedId", posting.getId());
        assertNotNull(posting.getRecordTime());
        assertSame(ledger, posting.getLedger());
        assertEquals("NO HASH - MOCKED TRANSACTION", posting.getAntecedentHash());
        assertEquals("NO ID - MOCKED TRANSACTION", posting.getAntecedentId());
        assertNotNull(posting.getHash());
        for (PostingLine line : posting.getLines()) {
            assertSame(account, line.getAccount());
            assertEquals(OPR_ID, line.getOprId());
            assertEquals(PST_TIME, line.getPstTime());
            assertEquals(posting.getHash(), line.getHash());
            assertEquals(posting.getRecordTime(), line.getRecordTime());
        }
    }

    @Test
    void should_load_a_ledger_account_only_once_when_several_lines_reference_the_same_account() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));

        // When
        service.addPostingsAsBatch(List.of(postingBO(BigDecimal.TEN, BigDecimal.TEN), postingBO(BigDecimal.ONE, BigDecimal.ONE)));

        // Then
        verify(ledgerAccountRepository, times(1)).findById(ACCOUNT_ID);
        assertEquals(2, captureSavedBatch().size());
    }

    @Test
    void should_reject_the_whole_batch_with_DOBLE_ENTRY_ERROR_when_one_posting_is_unbalanced() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        List<PostingBO> postings = List.of(postingBO(new BigDecimal("5.00"), new BigDecimal("3.00")));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.addPostingsAsBatch(postings));

        // Then
        assertSame(PostingErrorCode.DOBLE_ENTRY_ERROR, exception.getErrorCode());
        assertEquals("Debit sums up to 5.00 while credit sums up to 3.00", exception.getDevMsg());
        verify(postingRepository, never()).saveAll(any());
    }

    @SuppressWarnings("unchecked")
    private List<Posting> captureSavedBatch() {
        ArgumentCaptor<List<Posting>> captor = ArgumentCaptor.forClass(List.class);
        verify(postingRepository, timeout(1000)).saveAll(captor.capture());
        return captor.getValue();
    }

    private PostingBO postingBO(BigDecimal debit, BigDecimal credit) {
        PostingBO posting = new PostingBO();
        posting.setId("submittedId");
        posting.setRecordUser("recordUser");
        posting.setOprId(OPR_ID);
        posting.setOprDetails("Operation details");
        posting.setOprType("oprType");
        posting.setPstTime(PST_TIME);
        posting.setRecordTime(PST_TIME.minusDays(5));
        posting.setPstType(PostingTypeBO.BUSI_TX);
        posting.setPstStatus(PostingStatusBO.POSTED);
        posting.setLedger(ledgerBO());
        posting.setLines(List.of(line(debit, BigDecimal.ZERO), line(BigDecimal.ZERO, credit)));
        return posting;
    }

    private PostingLineBO line(BigDecimal debit, BigDecimal credit) {
        PostingLineBO line = new PostingLineBO();
        LedgerAccountBO account = new LedgerAccountBO();
        account.setId(ACCOUNT_ID);
        line.setAccount(account);
        line.setDebitAmount(debit);
        line.setCreditAmount(credit);
        return line;
    }

    private LedgerAccount account() {
        LedgerAccount account = new LedgerAccount();
        account.setId(ACCOUNT_ID);
        return account;
    }

    private Ledger ledger() {
        return new Ledger(LEDGER_ID, PST_TIME, "user", "short desc", "long desc", "ledgerName",
                          new ChartOfAccount("coaId", PST_TIME, "user", "short desc", "long desc", "coaName"));
    }

    private LedgerBO ledgerBO() {
        LedgerBO ledger = new LedgerBO();
        ledger.setId(LEDGER_ID);
        return ledger;
    }
}
