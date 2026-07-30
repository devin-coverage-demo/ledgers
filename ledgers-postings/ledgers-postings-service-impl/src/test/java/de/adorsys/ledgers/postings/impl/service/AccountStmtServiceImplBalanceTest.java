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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountStmtServiceImplBalanceTest {
    private static final String ACCOUNT_ID = "accountId";
    private static final LocalDateTime REF_TIME = LocalDateTime.of(2021, 6, 7, 8, 9);

    @InjectMocks
    private AccountStmtServiceImpl service;

    @Mock
    private AccountStmtRepository accountStmtRepository;
    @Mock
    private PostingLineRepository postingLineRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @Test
    void should_return_a_simulated_statement_with_zero_totals_when_the_account_has_neither_closed_statement_nor_postings() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), eq(StmtStatus.CLOSED), eq(REF_TIME)))
                .thenReturn(Optional.empty());
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), eq(REF_TIME)))
                .thenReturn(Collections.emptyList());

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals(BigDecimal.ZERO, result.getTotalDebit());
        assertEquals(BigDecimal.ZERO, result.getTotalCredit());
        assertEquals(StmtStatusBO.SIMULATED, result.getStmtStatus());
        assertEquals(0, result.getStmtSeqNbr());
        assertEquals(REF_TIME, result.getPstTime());
        assertEquals(ACCOUNT_ID, result.getAccount().getId());
        assertNotNull(result.getId());
        assertNull(result.getLatestPst());
        assertNull(result.getYoungestPst());
    }

    @Test
    void should_sum_debit_and_credit_of_all_posting_lines_when_reading_a_statement() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), eq(REF_TIME)))
                .thenReturn(List.of(line("10.50", "0.50", REF_TIME.minusDays(1)),
                                    line("4.50", "2.50", REF_TIME.minusDays(2))));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals(new BigDecimal("15.00"), result.getTotalDebit());
        assertEquals(new BigDecimal("3.00"), result.getTotalCredit());
        assertEquals(new BigDecimal("12.00"), result.debitBalance());
    }

    @Test
    void should_keep_the_posting_with_the_greatest_posting_time_as_youngest_while_latest_follows_the_processing_order() {
        // Given
        LocalDateTime youngest = REF_TIME.minusDays(1);
        LocalDateTime oldest = REF_TIME.minusDays(10);
        LocalDateTime middle = REF_TIME.minusDays(5);
        PostingLine youngestLine = line("1", "0", youngest);
        youngestLine.setOprId("youngestOprId");
        youngestLine.setHash("youngestHash");
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), eq(REF_TIME)))
                .thenReturn(List.of(youngestLine, line("1", "0", oldest), line("1", "0", middle)));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals(youngest, result.getYoungestPst().getSrcPstTime());
        assertEquals("youngestOprId", result.getYoungestPst().getSrcOprId());
        assertEquals("youngestHash", result.getYoungestPst().getSrcPstHash());
        assertEquals(result.getId(), result.getYoungestPst().getTgtPstId());
        assertEquals(ACCOUNT_ID, result.getYoungestPst().getAccount().getId());
        assertEquals(middle, result.getLatestPst().getSrcPstTime());
    }

    @Test
    void should_load_posting_lines_by_base_line_when_the_closed_statement_already_documents_a_posting() {
        // Given
        AccountStmt closedStmt = new AccountStmt();
        closedStmt.setId("closedStmtId");
        closedStmt.setPosting(new Posting());
        closedStmt.setStmtStatus(StmtStatus.CLOSED);
        closedStmt.setStmtSeqNbr(3);
        closedStmt.setPstTime(REF_TIME.minusDays(20));
        closedStmt.setAccount(account());
        closedStmt.setTotalDebit(new BigDecimal("100"));
        closedStmt.setTotalCredit(new BigDecimal("40"));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), eq(StmtStatus.CLOSED), eq(REF_TIME)))
                .thenReturn(Optional.of(closedStmt));
        when(postingLineRepository.findByBaseLineAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc("closedStmtId", REF_TIME))
                .thenReturn(List.of(line("5", "3", REF_TIME.minusDays(1))));

        // When
        AccountStmtBO result = service.readStmt(accountBO(), REF_TIME);

        // Then
        assertEquals("closedStmtId", result.getId());
        assertEquals(3, result.getStmtSeqNbr());
        assertEquals(StmtStatusBO.CLOSED, result.getStmtStatus());
        assertEquals(new BigDecimal("105"), result.getTotalDebit());
        assertEquals(new BigDecimal("43"), result.getTotalCredit());
        verify(postingLineRepository, never())
                .findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), any());
    }

    @Test
    void should_not_persist_anything_when_only_reading_a_statement() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), eq(REF_TIME)))
                .thenReturn(List.of(line("1", "1", REF_TIME.minusDays(1))));

        // When
        service.readStmt(accountBO(), REF_TIME);

        // Then
        verify(accountStmtRepository, never()).save(any());
    }

    @Test
    void should_persist_the_computed_statement_when_creating_a_statement() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByRecordTimeDesc(any(), eq(REF_TIME)))
                .thenReturn(List.of(line("7", "2", REF_TIME.minusDays(1))));
        when(accountStmtRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        AccountStmtBO result = service.createStmt(accountBO(), REF_TIME);

        // Then
        ArgumentCaptor<AccountStmt> captor = ArgumentCaptor.forClass(AccountStmt.class);
        verify(accountStmtRepository).save(captor.capture());
        AccountStmt persisted = captor.getValue();
        assertEquals(new BigDecimal("7"), persisted.getTotalDebit());
        assertEquals(new BigDecimal("2"), persisted.getTotalCredit());
        assertEquals(StmtStatus.SIMULATED, persisted.getStmtStatus());
        assertEquals(REF_TIME, persisted.getPstTime());
        assertEquals(persisted.getId(), result.getId());
        assertEquals(new BigDecimal("7"), result.getTotalDebit());
    }

    private PostingLine line(String debit, String credit, LocalDateTime pstTime) {
        PostingLine line = new PostingLine();
        line.setDebitAmount(new BigDecimal(debit));
        line.setCreditAmount(new BigDecimal(credit));
        line.setPstTime(pstTime);
        return line;
    }

    private LedgerAccount account() {
        LedgerAccount account = new LedgerAccount();
        account.setId(ACCOUNT_ID);
        return account;
    }

    private LedgerAccountBO accountBO() {
        LedgerAccountBO account = new LedgerAccountBO();
        account.setId(ACCOUNT_ID);
        return account;
    }
}
