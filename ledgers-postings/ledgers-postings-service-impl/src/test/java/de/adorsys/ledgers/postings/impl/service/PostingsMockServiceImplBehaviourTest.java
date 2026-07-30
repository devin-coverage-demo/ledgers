/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.ChartOfAccountBO;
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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * Covers the mutations {@link PostingsMockServiceImpl} applies to a batch of postings and the
 * caching of the resolved ledger accounts.
 */
@ExtendWith(MockitoExtension.class)
class PostingsMockServiceImplBehaviourTest {
    private static final LocalDateTime PST_TIME = LocalDateTime.of(2019, 6, 1, 12, 0);
    private static final String LEDGER_ID = "ledger id";
    private static final String ACCOUNT_ID = "account id";
    private static final String OPR_ID = "opr id";

    @InjectMocks
    private PostingsMockServiceImpl service;

    @Mock
    private PostingRepository postingRepository;
    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @Captor
    private ArgumentCaptor<List<Posting>> captor;

    @Test
    @DisplayName("should stamp every posting of the batch with a generated id, the resolved ledger, a common record time and the mock antecedent markers when postings are added as batch")
    void addPostingsAsBatch_stamps_postings() {
        // Given
        LocalDateTime before = LocalDateTime.now();
        Ledger ledger = ledger();
        LedgerAccount account = account();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));

        // When
        service.addPostingsAsBatch(List.of(postingBO("first", BigDecimal.TEN, BigDecimal.TEN),
                                           postingBO("second", BigDecimal.ONE, BigDecimal.ONE)));

        // Then
        verify(postingRepository, timeout(1000)).saveAll(captor.capture());
        List<Posting> saved = captor.getValue();
        assertEquals(2, saved.size());
        Posting first = saved.get(0);
        Posting second = saved.get(1);
        assertAll(() -> assertNotNull(first.getId()),
                  () -> assertNotEquals("first", first.getId()),
                  () -> assertNotEquals(first.getId(), second.getId()),
                  () -> assertSame(ledger, first.getLedger()),
                  () -> assertSame(ledger, second.getLedger()),
                  () -> assertEquals(first.getRecordTime(), second.getRecordTime()),
                  () -> assertFalse(first.getRecordTime().isBefore(before), "record time must be set to now"),
                  () -> assertEquals("NO HASH - MOCKED TRANSACTION", first.getAntecedentHash()),
                  () -> assertEquals("NO ID - MOCKED TRANSACTION", first.getAntecedentId()),
                  () -> assertNotNull(first.getHash()),
                  () -> assertNotEquals(first.getHash(), second.getHash()));

        PostingLine line = first.getLines().get(0);
        assertAll(() -> assertSame(account, line.getAccount()),
                  // denormalised from the posting by synchLines()
                  () -> assertEquals(first.getHash(), line.getHash()),
                  () -> assertEquals(first.getOprId(), line.getOprId()),
                  () -> assertEquals(first.getRecordTime(), line.getRecordTime()),
                  () -> assertEquals(PST_TIME, line.getPstTime()));
    }

    @Test
    @DisplayName("should resolve each distinct ledger account only once when several posting lines share the same account")
    void addPostingsAsBatch_caches_accounts() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));

        // When
        service.addPostingsAsBatch(List.of(postingBO("first", BigDecimal.TEN, BigDecimal.TEN),
                                           postingBO("second", BigDecimal.ONE, BigDecimal.ONE)));

        // Then
        verify(postingRepository, timeout(1000)).saveAll(any());
        verify(ledgerAccountRepository, times(1)).findById(ACCOUNT_ID);
    }

    @Test
    @DisplayName("should fail with DOBLE_ENTRY_ERROR reporting both sums and persist nothing when a posting of the batch does not balance")
    void addPostingsAsBatch_unbalanced_posting() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        List<PostingBO> postings = List.of(postingBO("first", BigDecimal.TEN, BigDecimal.ONE));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.addPostingsAsBatch(postings));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.DOBLE_ENTRY_ERROR, exception.getErrorCode()),
                  () -> assertEquals("Debit sums up to 10 while credit sums up to 1", exception.getDevMsg()));
        verify(postingRepository, never()).saveAll(any());
    }

    private PostingBO postingBO(String id, BigDecimal debit, BigDecimal credit) {
        PostingBO posting = new PostingBO();
        posting.setId(id);
        posting.setRecordUser("record user");
        posting.setOprId(OPR_ID + id);
        posting.setOprDetails("operation details");
        posting.setPstTime(PST_TIME);
        posting.setRecordTime(PST_TIME.minusDays(5));
        posting.setPstType(PostingTypeBO.ADJ_TX);
        posting.setPstStatus(PostingStatusBO.OTHER);
        posting.setLedger(ledgerBO());
        posting.setLines(List.of(line(debit, BigDecimal.ZERO), line(BigDecimal.ZERO, credit)));
        return posting;
    }

    private PostingLineBO line(BigDecimal debit, BigDecimal credit) {
        PostingLineBO line = new PostingLineBO();
        LedgerAccountBO accountBO = new LedgerAccountBO();
        accountBO.setId(ACCOUNT_ID);
        line.setAccount(accountBO);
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
        return new Ledger(LEDGER_ID, PST_TIME, "user", "short desc", "long desc", "ledger name",
                          new ChartOfAccount("coa id", PST_TIME, "user", "short desc", "long desc", "coa name"));
    }

    private LedgerBO ledgerBO() {
        return new LedgerBO("ledger name", LEDGER_ID, PST_TIME, "user", "short desc", "long desc",
                            new ChartOfAccountBO("coa name", "coa id", PST_TIME, "user", "short desc", "long desc"));
    }
}
