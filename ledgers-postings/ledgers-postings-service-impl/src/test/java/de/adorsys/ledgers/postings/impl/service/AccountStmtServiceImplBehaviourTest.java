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
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.PostingLineRepository;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the balance computation of {@link AccountStmtServiceImpl}: which posting lines are
 * collected, how they are cumulated into the statement and which trace is retained.
 */
@ExtendWith(MockitoExtension.class)
class AccountStmtServiceImplBehaviourTest {
    private static final String ACCOUNT_ID = "account id";
    private static final String STMT_ID = "stmt id";
    private static final LocalDateTime REF_TIME = LocalDateTime.of(2019, 6, 1, 12, 0);

    @InjectMocks
    private AccountStmtServiceImpl service;

    @Mock
    private AccountStmtRepository accountStmtRepository;
    @Mock
    private PostingLineRepository postingLineRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @Captor
    private ArgumentCaptor<AccountStmt> captor;

    @Test
    @DisplayName("should return a simulated statement with zero totals and the reference posting time when the account has no closed statement and no postings")
    void readStmt_simulated_statement() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(account, StmtStatus.CLOSED, REF_TIME))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(account, REF_TIME))
                .thenReturn(List.of());

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertAll(() -> assertEquals(StmtStatusBO.SIMULATED, result.getStmtStatus()),
                  () -> assertEquals(0, result.getStmtSeqNbr()),
                  () -> assertEquals(BigDecimal.ZERO, result.getTotalDebit()),
                  () -> assertEquals(BigDecimal.ZERO, result.getTotalCredit()),
                  () -> assertEquals(REF_TIME, result.getPstTime()),
                  () -> assertEquals(ACCOUNT_ID, result.getAccount().getId()),
                  () -> assertNotNull(result.getId()),
                  () -> assertNull(result.getYoungestPst()),
                  () -> assertNull(result.getLatestPst()));
        verify(accountStmtRepository, never()).save(any());
    }

    @Test
    @DisplayName("should cumulate the debit and credit amounts of all posting lines and keep the trace of the line with the latest posting time when the lines are not ordered by posting time")
    void readStmt_cumulates_amounts() {
        // Given
        LedgerAccount account = account();
        PostingLine younger = line("opr younger", REF_TIME.minusHours(1), BigDecimal.TEN, BigDecimal.ONE);
        PostingLine older = line("opr older", REF_TIME.minusHours(3), BigDecimal.valueOf(2), BigDecimal.valueOf(5));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(account, REF_TIME))
                .thenReturn(List.of(younger, older));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertAll(() -> assertEquals(BigDecimal.valueOf(12), result.getTotalDebit()),
                  () -> assertEquals(BigDecimal.valueOf(6), result.getTotalCredit()),
                  () -> assertEquals("opr younger", result.getYoungestPst().getSrcOprId()),
                  () -> assertEquals("opr older", result.getLatestPst().getSrcOprId()));
    }

    @Test
    @DisplayName("should replace the youngest trace when a subsequent posting line has a later posting time")
    void readStmt_replaces_youngest_trace() {
        // Given
        LedgerAccount account = account();
        PostingLine older = line("opr older", REF_TIME.minusHours(3), BigDecimal.ONE, BigDecimal.ONE);
        PostingLine younger = line("opr younger", REF_TIME.minusHours(1), BigDecimal.ONE, BigDecimal.ONE);
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(account, REF_TIME))
                .thenReturn(List.of(older, younger));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals("opr younger", result.getYoungestPst().getSrcOprId());
    }

    @Test
    @DisplayName("should describe each processed posting line in the retained trace when a statement is read")
    void readStmt_posting_trace_content() {
        // Given
        LedgerAccount account = account();
        PostingLine line = line("opr id", REF_TIME.minusHours(1), BigDecimal.TEN, BigDecimal.ONE);
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(account, REF_TIME))
                .thenReturn(List.of(line));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertAll(() -> assertEquals("opr id", result.getLatestPst().getSrcOprId()),
                  () -> assertEquals("line hash", result.getLatestPst().getSrcPstHash()),
                  () -> assertEquals(REF_TIME.minusHours(1), result.getLatestPst().getSrcPstTime()),
                  () -> assertEquals(BigDecimal.TEN, result.getLatestPst().getDebitAmount()),
                  () -> assertEquals(BigDecimal.ONE, result.getLatestPst().getCreditAmount()),
                  () -> assertEquals(result.getId(), result.getLatestPst().getTgtPstId()),
                  () -> assertEquals(ACCOUNT_ID, result.getLatestPst().getAccount().getId()),
                  () -> assertNotNull(result.getLatestPst().getId()));
    }

    @Test
    @DisplayName("should collect the posting lines by base line and continue from the recorded totals when the last closed statement documents a posting")
    void readStmt_from_closed_statement_with_posting() {
        // Given
        LedgerAccount account = account();
        AccountStmt closed = new AccountStmt();
        closed.setId(STMT_ID);
        closed.setAccount(account);
        closed.setStmtStatus(StmtStatus.CLOSED);
        closed.setPstTime(REF_TIME.minusDays(1));
        closed.setStmtSeqNbr(3);
        closed.setPosting(new Posting());
        closed.setTotalDebit(BigDecimal.valueOf(100));
        closed.setTotalCredit(BigDecimal.valueOf(50));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(account, StmtStatus.CLOSED, REF_TIME))
                .thenReturn(Optional.of(closed));
        when(postingLineRepository.findByBaseLineAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(STMT_ID, REF_TIME))
                .thenReturn(List.of(line("opr id", REF_TIME.minusHours(2), BigDecimal.TEN, BigDecimal.ONE)));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertAll(() -> assertEquals(STMT_ID, result.getId()),
                  () -> assertEquals(StmtStatusBO.CLOSED, result.getStmtStatus()),
                  () -> assertEquals(3, result.getStmtSeqNbr()),
                  () -> assertEquals(BigDecimal.valueOf(110), result.getTotalDebit()),
                  () -> assertEquals(BigDecimal.valueOf(51), result.getTotalCredit()));
        verify(postingLineRepository, never())
                .findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any());
    }

    @Test
    @DisplayName("should persist the computed statement with its cumulated totals when a statement is created")
    void createStmt_persists_computed_statement() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(account, REF_TIME))
                .thenReturn(List.of(line("opr id", REF_TIME.minusHours(2), BigDecimal.TEN, BigDecimal.ONE)));
        when(accountStmtRepository.save(captor.capture())).thenAnswer(i -> i.getArgument(0));

        // When
        AccountStmtBO result = service.createStmt(accountBO(), REF_TIME);

        // Then
        AccountStmt persisted = captor.getValue();
        assertAll(() -> assertEquals(BigDecimal.valueOf(10), persisted.getTotalDebit()),
                  () -> assertEquals(BigDecimal.valueOf(1), persisted.getTotalCredit()),
                  () -> assertEquals(StmtStatus.SIMULATED, persisted.getStmtStatus()),
                  () -> assertEquals(account, persisted.getAccount()),
                  () -> assertEquals(REF_TIME, persisted.getPstTime()),
                  () -> assertEquals(persisted.getId(), result.getId()),
                  () -> assertEquals(BigDecimal.valueOf(10), result.getTotalDebit()));
    }

    private LedgerAccountBO accountBO() {
        LedgerAccountBO accountBO = new LedgerAccountBO();
        accountBO.setId(ACCOUNT_ID);
        return accountBO;
    }

    private LedgerAccount account() {
        LedgerAccount account = new LedgerAccount();
        account.setId(ACCOUNT_ID);
        account.setName("account name");
        return account;
    }

    private PostingLine line(String oprId, LocalDateTime pstTime, BigDecimal debit, BigDecimal credit) {
        PostingLine line = new PostingLine();
        line.setId(oprId + " line");
        line.setOprId(oprId);
        line.setPstTime(pstTime);
        line.setDebitAmount(debit);
        line.setCreditAmount(credit);
        line.setHash("line hash");
        return line;
    }
}
