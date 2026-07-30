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
import de.adorsys.ledgers.postings.db.domain.AccountStmt;
import de.adorsys.ledgers.postings.db.domain.ChartOfAccount;
import de.adorsys.ledgers.postings.db.domain.Ledger;
import de.adorsys.ledgers.postings.db.domain.LedgerAccount;
import de.adorsys.ledgers.postings.db.domain.StmtStatus;
import de.adorsys.ledgers.postings.db.repository.AccountStmtRepository;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingLineRepository;
import de.adorsys.ledgers.postings.db.repository.PostingRepository;
import de.adorsys.ledgers.util.exception.PostingErrorCode;
import de.adorsys.ledgers.util.exception.PostingModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the validation branches of {@link PostingServiceImpl#newPosting} that reject a posting
 * before it is persisted.
 */
@ExtendWith(MockitoExtension.class)
@SuppressWarnings("CPD-START")
class PostingServiceImplValidationTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String LEDGER_ID = "ledgerId";
    private static final String ACCOUNT_ID = "accountId";
    private static final String OPR_ID = "oprId";

    @InjectMocks
    private PostingServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private PostingRepository postingRepository;
    @Mock
    private AccountStmtRepository accountStmtRepository;
    @Mock
    private PostingLineRepository postingLineRepository;

    @Test
    @DisplayName("should reject the posting with POSTING_TIME_MISSING and persist nothing when the posting time is null")
    void should_reject_posting_when_posting_time_is_missing() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        PostingBO posting = posting(BigDecimal.TEN, BigDecimal.TEN);
        posting.setPstTime(null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertEquals(PostingErrorCode.POSTING_TIME_MISSING, exception.getErrorCode());
        assertEquals("Missing posting time", exception.getDevMsg());
        verify(postingRepository, never()).save(any());
    }

    @Test
    @DisplayName("should reject the posting with BASE_LINE_TIME_ERROR naming both times when a closed statement exists at or after the posting time")
    void should_reject_posting_when_account_is_closed_after_the_posting_time() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeGreaterThanEqual(any(), any(), any()))
                .thenReturn(Optional.of(closedStmt(DATE_TIME.plusDays(1))));
        PostingBO posting = posting(BigDecimal.TEN, BigDecimal.TEN);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertEquals(PostingErrorCode.BASE_LINE_TIME_ERROR, exception.getErrorCode());
        assertTrue(exception.getDevMsg().contains(DATE_TIME.toString()), "message must name the posting time: " + exception.getDevMsg());
        assertTrue(exception.getDevMsg().contains(DATE_TIME.plusDays(1).toString()), "message must name the closing time: " + exception.getDevMsg());
        verify(postingRepository, never()).save(any());
    }

    @Test
    @DisplayName("should look for closings on the resolved account and with status CLOSED when validating the posting time")
    void should_query_closings_with_closed_status_when_validating_posting_time() {
        // Given
        LedgerAccount account = account();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newPosting(posting(BigDecimal.TEN, BigDecimal.TEN));

        // Then
        verify(accountStmtRepository).findFirstByAccountAndStmtStatusAndPstTimeGreaterThanEqual(account, StmtStatus.CLOSED, DATE_TIME);
        verify(accountStmtRepository).findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(account, StmtStatus.CLOSED, DATE_TIME);
    }

    @Test
    @DisplayName("should report the debit and credit sums in the error message when the posting is unbalanced")
    void should_report_both_sums_when_posting_is_unbalanced() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        PostingBO posting = posting(new BigDecimal("30.00"), new BigDecimal("20.00"));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertEquals(PostingErrorCode.DOBLE_ENTRY_ERROR, exception.getErrorCode());
        assertEquals("Debit sums up to 30.00 while credit sums up to 20.00", exception.getDevMsg());
        verify(postingRepository, never()).save(any());
    }

    @Test
    @DisplayName("should propagate LEDGER_NOT_FOUND and validate nothing else when the ledger of the posting is unknown")
    void should_propagate_ledger_not_found_when_ledger_of_posting_is_unknown() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        PostingBO posting = posting(BigDecimal.TEN, BigDecimal.ONE);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertEquals(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        verify(postingRepository, never()).save(any());
    }

    private PostingBO posting(BigDecimal debit, BigDecimal credit) {
        PostingBO posting = new PostingBO();
        posting.setOprId(OPR_ID);
        posting.setOprType("oprType");
        posting.setOprDetails("details");
        posting.setRecordUser("recordUser");
        posting.setPstTime(DATE_TIME);
        posting.setPstType(PostingTypeBO.BUSI_TX);
        posting.setPstStatus(PostingStatusBO.POSTED);
        posting.setLedger(ledgerBO());
        posting.setLines(List.of(line(debit, credit)));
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

    private AccountStmt closedStmt(LocalDateTime pstTime) {
        AccountStmt stmt = new AccountStmt();
        stmt.setId("stmtId");
        stmt.setPstTime(pstTime);
        stmt.setStmtStatus(StmtStatus.CLOSED);
        return stmt;
    }

    private LedgerAccount account() {
        LedgerAccount account = new LedgerAccount();
        account.setId(ACCOUNT_ID);
        account.setName("accountName");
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
