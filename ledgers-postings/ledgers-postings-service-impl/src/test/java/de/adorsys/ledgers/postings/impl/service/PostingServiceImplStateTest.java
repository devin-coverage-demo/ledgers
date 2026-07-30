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
import de.adorsys.ledgers.postings.db.domain.AccountStmt;
import de.adorsys.ledgers.postings.db.domain.ChartOfAccount;
import de.adorsys.ledgers.postings.db.domain.Ledger;
import de.adorsys.ledgers.postings.db.domain.LedgerAccount;
import de.adorsys.ledgers.postings.db.domain.Posting;
import de.adorsys.ledgers.postings.db.domain.PostingLine;
import de.adorsys.ledgers.postings.db.domain.StmtStatus;
import de.adorsys.ledgers.postings.db.repository.AccountStmtRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingLineRepository;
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
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PostingServiceImplStateTest {
    private static final String LEDGER_ID = "ledgerId";
    private static final String ACCOUNT_ID = "accountId";
    private static final String OPR_ID = "oprId";
    private static final String SUBMITTED_POSTING_ID = "submittedPostingId";
    private static final LocalDateTime PST_TIME = LocalDateTime.of(2021, 3, 4, 5, 6);

    @InjectMocks
    private PostingServiceImpl postingService;

    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private PostingRepository postingRepository;
    @Mock
    private PostingLineRepository postingLineRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private AccountStmtRepository accountStmtRepository;

    @Test
    void should_fail_with_POSTING_TIME_MISSING_when_the_posting_has_no_posting_time() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        PostingBO posting = postingBO(BigDecimal.TEN, BigDecimal.TEN);
        posting.setPstTime(null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> postingService.newPosting(posting));

        // Then
        assertSame(PostingErrorCode.POSTING_TIME_MISSING, exception.getErrorCode());
        assertEquals("Missing posting time", exception.getDevMsg());
        verify(postingRepository, never()).save(any());
    }

    @Test
    void should_fail_with_BASE_LINE_TIME_ERROR_when_a_closed_statement_exists_at_or_after_the_posting_time() {
        // Given
        LocalDateTime closingTime = PST_TIME.plusDays(1);
        AccountStmt closed = new AccountStmt();
        closed.setPstTime(closingTime);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeGreaterThanEqual(any(), eq(StmtStatus.CLOSED), eq(PST_TIME)))
                .thenReturn(Optional.of(closed));
        PostingBO posting = postingBO(BigDecimal.TEN, BigDecimal.TEN);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> postingService.newPosting(posting));

        // Then
        assertSame(PostingErrorCode.BASE_LINE_TIME_ERROR, exception.getErrorCode());
        assertEquals(String.format("posting time %s is before the last ledger closing %s", PST_TIME, closingTime), exception.getDevMsg());
        verify(postingRepository, never()).save(any());
    }

    @Test
    void should_report_both_sums_with_DOBLE_ENTRY_ERROR_when_debit_and_credit_do_not_match() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        PostingBO posting = postingBO(new BigDecimal("30.00"), new BigDecimal("20.00"));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> postingService.newPosting(posting));

        // Then
        assertSame(PostingErrorCode.DOBLE_ENTRY_ERROR, exception.getErrorCode());
        assertEquals("Debit sums up to 30.00 while credit sums up to 20.00", exception.getDevMsg());
        verify(postingRepository, never()).save(any());
    }

    @Test
    void should_chain_the_new_posting_to_the_last_recorded_one_and_stamp_its_lines_when_posting_is_valid() {
        // Given
        LedgerAccount account = account();
        Posting antecedent = new Posting();
        antecedent.setId("antecedentId");
        antecedent.setHash("antecedentHash");
        AccountStmt baseLineStmt = new AccountStmt();
        baseLineStmt.setId("baseLineStmtId");
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingRepository.findFirstByLedgerOrderByRecordTimeDesc(any())).thenReturn(Optional.of(antecedent));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), eq(StmtStatus.CLOSED), eq(PST_TIME)))
                .thenReturn(Optional.of(baseLineStmt));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        PostingBO result = postingService.newPosting(postingBO(BigDecimal.TEN, BigDecimal.TEN));

        // Then
        ArgumentCaptor<Posting> captor = ArgumentCaptor.forClass(Posting.class);
        verify(postingRepository).save(captor.capture());
        Posting persisted = captor.getValue();
        assertNotNull(persisted.getId());
        assertNotEquals(SUBMITTED_POSTING_ID, persisted.getId());
        assertNotNull(persisted.getRecordTime());
        assertEquals("antecedentHash", persisted.getAntecedentHash());
        assertEquals("antecedentId", persisted.getAntecedentId());
        assertNotNull(persisted.getHash());
        assertEquals(OPR_ID, persisted.getOprId());
        assertEquals(PST_TIME, persisted.getPstTime());
        assertEquals(2, persisted.getLines().size());
        for (PostingLine line : persisted.getLines()) {
            assertSame(account, line.getAccount());
            assertEquals("baseLineStmtId", line.getBaseLine());
            assertEquals(OPR_ID, line.getOprId());
            assertEquals(PST_TIME, line.getPstTime());
            assertEquals(persisted.getHash(), line.getHash());
            assertEquals(persisted.getRecordTime(), line.getRecordTime());
        }
        assertEquals(persisted.getId(), result.getId());
    }

    @Test
    void should_leave_the_base_line_empty_when_the_account_has_no_closed_statement() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        postingService.newPosting(postingBO(BigDecimal.TEN, BigDecimal.TEN));

        // Then
        ArgumentCaptor<Posting> captor = ArgumentCaptor.forClass(Posting.class);
        verify(postingRepository).save(captor.capture());
        assertTrue(captor.getValue().getLines().stream().allMatch(l -> l.getBaseLine() == null));
    }

    @Test
    void should_discard_the_predecessor_posting_and_cross_reference_both_when_the_operation_was_already_posted() {
        // Given
        Posting predecessor = new Posting();
        predecessor.setId("predecessorId");
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.findByOprIdAndDiscardingIdIsNull(OPR_ID)).thenReturn(Optional.of(predecessor));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        postingService.newPosting(postingBO(BigDecimal.TEN, BigDecimal.TEN));

        // Then
        ArgumentCaptor<Posting> captor = ArgumentCaptor.forClass(Posting.class);
        verify(postingRepository, times(2)).save(captor.capture());
        List<Posting> saved = captor.getAllValues();
        Posting discarded = saved.get(0);
        Posting discarding = saved.get(1);
        assertSame(predecessor, discarded);
        assertEquals(discarding.getId(), discarded.getDiscardingId());
        assertEquals(discarding.getRecordTime(), discarded.getDiscardedTime());
        assertEquals("predecessorId", discarding.getDiscardedId());
    }

    @Test
    void should_return_an_empty_list_when_no_posting_matches_the_operation_id() {
        // Given
        when(postingRepository.findByOprId(OPR_ID)).thenReturn(Collections.emptyList());

        // When
        List<PostingBO> result = postingService.findPostingsByOperationId(OPR_ID);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void should_forward_the_resolved_account_and_the_exact_time_bounds_when_reading_postings_by_dates() {
        // Given
        LedgerAccount account = account();
        LocalDateTime from = PST_TIME.minusDays(3);
        LocalDateTime to = PST_TIME;
        PostingLine line = new PostingLine();
        line.setId("lineId");
        line.setDebitAmount(BigDecimal.ONE);
        line.setCreditAmount(BigDecimal.ZERO);
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(account, from, to))
                .thenReturn(List.of(line));

        // When
        List<PostingLineBO> result = postingService.findPostingsByDates(accountBO(), from, to);

        // Then
        assertEquals(1, result.size());
        assertEquals("lineId", result.get(0).getId());
        assertEquals(BigDecimal.ONE, result.get(0).getDebitAmount());
        verify(postingLineRepository)
                .findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(account, from, to);
    }

    @Test
    void should_return_an_empty_list_when_no_posting_line_falls_within_the_given_dates() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(any(), any(), any()))
                .thenReturn(Collections.emptyList());

        // When
        List<PostingLineBO> result = postingService.findPostingsByDates(accountBO(), PST_TIME.minusDays(1), PST_TIME);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void should_name_the_account_and_transaction_in_the_error_when_the_posting_line_is_not_found() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findFirstByIdAndAccount("txId", account)).thenReturn(Optional.empty());
        LedgerAccountBO accountBO = accountBO();

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> postingService.findPostingLineById(accountBO, "txId"));

        // Then
        assertSame(PostingErrorCode.POSTING_NOT_FOUND, exception.getErrorCode());
        assertEquals(String.format("Posting with account id %s  and transaction id %s could not be found", ACCOUNT_ID, "txId"), exception.getDevMsg());
    }

    private PostingBO postingBO(BigDecimal debit, BigDecimal credit) {
        PostingBO posting = new PostingBO();
        posting.setId(SUBMITTED_POSTING_ID);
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
        line.setAccount(accountBO());
        line.setDebitAmount(debit);
        line.setCreditAmount(credit);
        return line;
    }

    private LedgerAccountBO accountBO() {
        LedgerAccountBO account = new LedgerAccountBO();
        account.setId(ACCOUNT_ID);
        return account;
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
        ledger.setCoa(new ChartOfAccountBO("coaName", "coaId", PST_TIME, "user", "short desc", "long desc"));
        return ledger;
    }
}
