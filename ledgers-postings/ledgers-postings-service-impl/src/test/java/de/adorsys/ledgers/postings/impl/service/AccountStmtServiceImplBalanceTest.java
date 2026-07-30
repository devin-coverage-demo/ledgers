/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.AccountStmtBO;
import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.domain.StmtStatusBO;
import de.adorsys.ledgers.postings.db.domain.AccountStmt;
import de.adorsys.ledgers.postings.db.domain.LedgerAccount;
import de.adorsys.ledgers.postings.db.domain.Posting;
import de.adorsys.ledgers.postings.db.domain.PostingLine;
import de.adorsys.ledgers.postings.db.domain.StmtStatus;
import de.adorsys.ledgers.postings.db.repository.AccountStmtRepository;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingLineRepository;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the balance computation of {@link AccountStmtServiceImpl}: totals, posting traces and
 * the choice between starting a new statement and continuing an existing closed one.
 */
@ExtendWith(MockitoExtension.class)
class AccountStmtServiceImplBalanceTest {
    private static final LocalDateTime REF_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String ACCOUNT_ID = "accountId";

    @InjectMocks
    private AccountStmtServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private AccountStmtRepository accountStmtRepository;
    @Mock
    private PostingLineRepository postingLineRepository;

    @Captor
    private ArgumentCaptor<AccountStmt> stmtCaptor;

    @Test
    @DisplayName("should propagate LEDGER_ACCOUNT_NOT_FOUND when the account of the statement is unknown")
    void should_propagate_account_not_found_when_account_is_unknown() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());
        LedgerAccountBO accountBO = accountBO();

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.readStmt(accountBO, REF_TIME));

        // Then
        assertEquals(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        verify(postingLineRepository, never()).findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any());
    }

    @Test
    @DisplayName("should return a simulated statement with zero totals at the reference time when the account has no closed statement and no lines")
    void should_return_zero_simulated_statement_when_account_has_no_statement_and_no_lines() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of());

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals(BigDecimal.ZERO, result.getTotalDebit());
        assertEquals(BigDecimal.ZERO, result.getTotalCredit());
        assertEquals(REF_TIME, result.getPstTime());
        assertEquals(0, result.getStmtSeqNbr());
        assertEquals(StmtStatusBO.SIMULATED, result.getStmtStatus());
        assertEquals(ACCOUNT_ID, result.getAccount().getId());
        assertNull(result.getYoungestPst());
        assertNull(result.getLatestPst());
    }

    @Test
    @DisplayName("should sum the debit and credit amounts of all lines into the statement totals when reading a statement")
    void should_sum_all_line_amounts_into_the_totals_when_reading_statement() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of(line("opr1", new BigDecimal("30.00"), new BigDecimal("5.00"), REF_TIME.minusDays(2)),
                                    line("opr2", new BigDecimal("12.00"), new BigDecimal("7.00"), REF_TIME.minusDays(1))));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals(new BigDecimal("42.00"), result.getTotalDebit());
        assertEquals(new BigDecimal("12.00"), result.getTotalCredit());
        assertEquals(new BigDecimal("30.00"), result.debitBalance());
    }

    @Test
    @DisplayName("should keep the line with the greatest posting time as youngest and the last processed line as latest when the lines are not ordered by posting time")
    void should_track_youngest_and_latest_posting_when_lines_are_not_time_ordered() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of(line("oldest", BigDecimal.ONE, BigDecimal.ZERO, REF_TIME.minusDays(3)),
                                    line("youngest", BigDecimal.ONE, BigDecimal.ZERO, REF_TIME.minusDays(1)),
                                    line("middle", BigDecimal.ONE, BigDecimal.ZERO, REF_TIME.minusDays(2))));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals("youngest", result.getYoungestPst().getSrcOprId());
        assertEquals(REF_TIME.minusDays(1), result.getYoungestPst().getSrcPstTime());
        assertEquals("middle", result.getLatestPst().getSrcOprId());
    }

    @Test
    @DisplayName("should document the source line and the target statement in the posting trace when a line is added")
    void should_document_source_line_and_target_statement_in_posting_trace() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of(line("opr1", new BigDecimal("30.00"), new BigDecimal("5.00"), REF_TIME.minusDays(2))));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals("opr1", result.getLatestPst().getSrcOprId());
        assertEquals("hash-opr1", result.getLatestPst().getSrcPstHash());
        assertEquals(new BigDecimal("30.00"), result.getLatestPst().getDebitAmount());
        assertEquals(new BigDecimal("5.00"), result.getLatestPst().getCreditAmount());
        assertEquals(result.getId(), result.getLatestPst().getTgtPstId());
        assertEquals(ACCOUNT_ID, result.getLatestPst().getAccount().getId());
    }

    @Test
    @DisplayName("should continue from the totals of the existing closed statement and read the lines of that base line when a closed statement exists")
    void should_continue_from_existing_closed_statement_when_one_exists() {
        // Given
        AccountStmt closed = closedStmt();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.of(closed));
        when(postingLineRepository.findByBaseLineAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc("closedStmtId", REF_TIME))
                .thenReturn(List.of(line("opr1", new BigDecimal("10.00"), new BigDecimal("2.00"), REF_TIME.minusDays(1))));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals("closedStmtId", result.getId());
        assertEquals(new BigDecimal("110.00"), result.getTotalDebit());
        assertEquals(new BigDecimal("52.00"), result.getTotalCredit());
        assertEquals(3, result.getStmtSeqNbr());
        verify(postingLineRepository, never()).findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any());
    }

    @Test
    @DisplayName("should read the lines of the account itself when the closed statement has no documenting posting")
    void should_read_lines_of_account_when_closed_statement_has_no_posting() {
        // Given
        AccountStmt closed = closedStmt();
        closed.setPosting(null);
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.of(closed));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(account, REF_TIME))
                .thenReturn(List.of());

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals(new BigDecimal("100.00"), result.getTotalDebit());
        verify(postingLineRepository, never()).findByBaseLineAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any());
    }

    @Test
    @DisplayName("should look for the base line statement of the resolved account with status CLOSED when computing a statement")
    void should_look_for_closed_base_line_of_resolved_account_when_computing_statement() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of());

        // When
        service.readStmt(accountBO(), REF_TIME);

        // Then
        verify(accountStmtRepository).findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(account, StmtStatus.CLOSED, REF_TIME);
    }

    @Test
    @DisplayName("should not persist anything when only reading a statement")
    void should_not_persist_anything_when_reading_statement() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of(line("opr1", BigDecimal.TEN, BigDecimal.ONE, REF_TIME.minusDays(1))));

        // When
        service.readStmt(accountBO(), REF_TIME);

        // Then
        verify(accountStmtRepository, never()).save(any());
    }

    @Test
    @DisplayName("should persist the computed statement with its totals when creating a statement")
    void should_persist_computed_totals_when_creating_statement() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any()))
                .thenReturn(List.of(line("opr1", new BigDecimal("30.00"), new BigDecimal("5.00"), REF_TIME.minusDays(1))));
        when(accountStmtRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        AccountStmtBO result = service.createStmt(accountBO(), REF_TIME);

        // Then
        verify(accountStmtRepository).save(stmtCaptor.capture());
        AccountStmt saved = stmtCaptor.getValue();
        assertEquals(new BigDecimal("30.00"), saved.getTotalDebit());
        assertEquals(new BigDecimal("5.00"), saved.getTotalCredit());
        assertSame(account, saved.getAccount());
        assertEquals(StmtStatus.SIMULATED, saved.getStmtStatus());
        assertEquals(saved.getId(), result.getId());
    }

    private LedgerAccountBO accountBO() {
        LedgerAccountBO account = new LedgerAccountBO();
        account.setId(ACCOUNT_ID);
        return account;
    }

    private LedgerAccount account() {
        LedgerAccount account = new LedgerAccount();
        account.setId(ACCOUNT_ID);
        account.setName("accountName");
        return account;
    }

    private AccountStmt closedStmt() {
        AccountStmt stmt = new AccountStmt();
        stmt.setId("closedStmtId");
        stmt.setAccount(account());
        stmt.setPstTime(REF_TIME.minusDays(10));
        stmt.setStmtStatus(StmtStatus.CLOSED);
        stmt.setStmtSeqNbr(3);
        stmt.setTotalDebit(new BigDecimal("100.00"));
        stmt.setTotalCredit(new BigDecimal("50.00"));
        Posting posting = new Posting();
        posting.setId("documentingPostingId");
        stmt.setPosting(posting);
        return stmt;
    }

    private PostingLine line(String oprId, BigDecimal debit, BigDecimal credit, LocalDateTime pstTime) {
        PostingLine line = new PostingLine();
        line.setId(oprId + "LineId");
        line.setOprId(oprId);
        line.setHash("hash-" + oprId);
        line.setDebitAmount(debit);
        line.setCreditAmount(credit);
        line.setPstTime(pstTime);
        return line;
    }
}
