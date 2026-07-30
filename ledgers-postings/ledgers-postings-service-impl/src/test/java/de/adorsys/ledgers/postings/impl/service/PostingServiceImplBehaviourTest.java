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
import de.adorsys.ledgers.postings.db.domain.OperationDetails;
import de.adorsys.ledgers.postings.db.domain.Posting;
import de.adorsys.ledgers.postings.db.domain.PostingLine;
import de.adorsys.ledgers.postings.db.domain.PostingStatus;
import de.adorsys.ledgers.postings.db.domain.PostingType;
import de.adorsys.ledgers.postings.db.domain.StmtStatus;
import de.adorsys.ledgers.postings.db.repository.AccountStmtRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingLineRepository;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the posting time validation of {@link PostingServiceImpl} and the state of the posting
 * (and of its predecessor) produced by {@code newPosting}.
 */
@ExtendWith(MockitoExtension.class)
class PostingServiceImplBehaviourTest {
    private static final LocalDateTime PST_TIME = LocalDateTime.of(2019, 6, 1, 12, 0);
    private static final String LEDGER_ID = "ledger id";
    private static final String ACCOUNT_ID = "account id";
    private static final String OPR_ID = "opr id";
    private static final String TRANSACTION_ID = "transaction id";

    @InjectMocks
    private PostingServiceImpl service;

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

    @Captor
    private ArgumentCaptor<Posting> captor;

    @Test
    @DisplayName("should fail with POSTING_TIME_MISSING when the posting carries no posting time")
    void newPosting_without_posting_time() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        PostingBO posting = postingBO(BigDecimal.TEN, BigDecimal.TEN);
        posting.setPstTime(null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.POSTING_TIME_MISSING, exception.getErrorCode()),
                  () -> assertEquals("Missing posting time", exception.getDevMsg()));
        verify(postingRepository, never()).save(any());
    }

    @Test
    @DisplayName("should fail with BASE_LINE_TIME_ERROR naming both times when a closed statement exists at or after the posting time")
    void newPosting_after_closed_statement() {
        // Given
        LedgerAccount account = account();
        AccountStmt closed = new AccountStmt();
        closed.setPstTime(PST_TIME.plusDays(1));
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeGreaterThanEqual(account, StmtStatus.CLOSED, PST_TIME))
                .thenReturn(Optional.of(closed));
        PostingBO posting = postingBO(BigDecimal.TEN, BigDecimal.TEN);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.BASE_LINE_TIME_ERROR, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(PST_TIME.toString()), exception.getDevMsg()),
                  () -> assertTrue(exception.getDevMsg().contains(PST_TIME.plusDays(1).toString()), exception.getDevMsg()));
        verify(postingRepository, never()).save(any());
    }

    @Test
    @DisplayName("should fail with DOBLE_ENTRY_ERROR reporting both sums when debit and credit do not balance")
    void newPosting_unbalanced_lines() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        PostingBO posting = postingBO(BigDecimal.TEN, BigDecimal.ONE);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newPosting(posting));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.DOBLE_ENTRY_ERROR, exception.getErrorCode()),
                  () -> assertEquals("Debit sums up to 10 while credit sums up to 1", exception.getDevMsg()));
        verify(postingRepository, never()).save(any());
    }

    @Test
    @DisplayName("should persist a posting with a generated id, a record time, the antecedent of the ledger and denormalised lines when a posting is created")
    void newPosting_persists_generated_state() {
        // Given
        LocalDateTime before = LocalDateTime.now();
        Ledger ledger = ledger();
        LedgerAccount account = account();
        AccountStmt baseLine = new AccountStmt();
        baseLine.setId("base line id");
        Posting antecedent = new Posting();
        antecedent.setId("antecedent id");
        antecedent.setHash("antecedent hash");

        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingRepository.findByOprIdAndDiscardingIdIsNull(OPR_ID)).thenReturn(Optional.empty());
        when(postingRepository.findFirstByLedgerOrderByRecordTimeDesc(any())).thenReturn(Optional.of(antecedent));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(account, StmtStatus.CLOSED, PST_TIME))
                .thenReturn(Optional.of(baseLine));
        when(postingRepository.save(captor.capture())).thenAnswer(i -> i.getArgument(0));

        PostingBO input = postingBO(BigDecimal.TEN, BigDecimal.TEN);
        input.setId("submitted id");

        // When
        PostingBO result = service.newPosting(input);

        // Then
        Posting persisted = captor.getValue();
        assertAll(() -> assertNotNull(persisted.getId()),
                  () -> assertNotEquals("submitted id", persisted.getId()),
                  () -> assertFalse(persisted.getRecordTime().isBefore(before), "record time must be set to now"),
                  () -> assertSame(ledger, persisted.getLedger()),
                  () -> assertEquals("antecedent hash", persisted.getAntecedentHash()),
                  () -> assertEquals("antecedent id", persisted.getAntecedentId()),
                  () -> assertNotNull(persisted.getHash()),
                  () -> assertNull(persisted.getDiscardedId()),
                  () -> assertEquals(OPR_ID, persisted.getOprId()),
                  () -> assertEquals("opr source", persisted.getOprSrc()),
                  () -> assertEquals("opr type", persisted.getOprType()),
                  () -> assertEquals(PST_TIME, persisted.getPstTime()),
                  () -> assertEquals(PST_TIME.minusDays(2), persisted.getOprTime()),
                  () -> assertEquals(PST_TIME.plusDays(1), persisted.getValTime()),
                  () -> assertEquals(PostingType.ADJ_TX, persisted.getPstType()),
                  () -> assertEquals(PostingStatus.OTHER, persisted.getPstStatus()),
                  () -> assertEquals("record user", persisted.getRecordUser()),
                  () -> assertEquals("operation details", persisted.getOprDetails().getOpDetails()),
                  () -> assertEquals(2, persisted.getLines().size()),
                  () -> assertEquals(persisted.getId(), result.getId()));

        PostingLine debitLine = persisted.getLines().get(0);
        assertAll(() -> assertEquals("debit line id", debitLine.getId()),
                  () -> assertSame(account, debitLine.getAccount()),
                  () -> assertEquals("base line id", debitLine.getBaseLine()),
                  () -> assertEquals(BigDecimal.TEN, debitLine.getDebitAmount()),
                  () -> assertEquals(BigDecimal.ZERO, debitLine.getCreditAmount()),
                  () -> assertEquals("line details", debitLine.getDetails().getOpDetails()),
                  () -> assertEquals("source account", debitLine.getSrcAccount()),
                  () -> assertEquals("sub opr source id", debitLine.getSubOprSrcId()),
                  // denormalised from the posting by synchLines()
                  () -> assertEquals(persisted.getOprId(), debitLine.getOprId()),
                  () -> assertEquals(persisted.getPstTime(), debitLine.getPstTime()),
                  () -> assertEquals(persisted.getRecordTime(), debitLine.getRecordTime()),
                  () -> assertEquals(persisted.getHash(), debitLine.getHash()),
                  () -> assertEquals(persisted.getPstType(), debitLine.getPstType()),
                  () -> assertEquals(persisted.getPstStatus(), debitLine.getPstStatus()),
                  () -> assertEquals(persisted.getOprSrc(), debitLine.getOprSrc()));
    }

    @Test
    @DisplayName("should discard the predecessor of the same operation and cross reference both postings when a posting is repeated")
    void newPosting_discards_predecessor() {
        // Given
        Posting predecessor = new Posting();
        predecessor.setId("predecessor id");
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.findByOprIdAndDiscardingIdIsNull(OPR_ID)).thenReturn(Optional.of(predecessor));
        when(postingRepository.save(captor.capture())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newPosting(postingBO(BigDecimal.TEN, BigDecimal.TEN));

        // Then
        List<Posting> saved = captor.getAllValues();
        assertEquals(2, saved.size());
        Posting discarded = saved.get(0);
        Posting discarding = saved.get(1);
        assertAll(() -> assertSame(predecessor, discarded),
                  () -> assertEquals(discarding.getId(), discarded.getDiscardingId()),
                  () -> assertEquals(discarding.getRecordTime(), discarded.getDiscardedTime()),
                  () -> assertEquals("predecessor id", discarding.getDiscardedId()));
    }

    @Test
    @DisplayName("should map the stored posting lines of the resolved account when postings are searched by dates")
    void findPostingsByDates_maps_lines() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(account, PST_TIME.minusDays(1), PST_TIME))
                .thenReturn(List.of(storedLine()));

        // When
        List<PostingLineBO> result = service.findPostingsByDates(accountBO(), PST_TIME.minusDays(1), PST_TIME);

        // Then
        assertEquals(1, result.size());
        PostingLineBO line = result.get(0);
        assertAll(() -> assertEquals("stored line id", line.getId()),
                  () -> assertEquals(BigDecimal.TEN, line.getDebitAmount()),
                  () -> assertEquals(BigDecimal.ONE, line.getCreditAmount()),
                  () -> assertEquals(OPR_ID, line.getOprId()),
                  () -> assertEquals(PST_TIME, line.getPstTime()),
                  () -> assertEquals("stored details", line.getDetails()),
                  () -> assertEquals(ACCOUNT_ID, line.getAccount().getId()));
    }

    @Test
    @DisplayName("should return an empty list when the resolved account has no posting line in the given interval")
    void findPostingsByDates_empty() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingLineRepository.findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(any(), any(), any()))
                .thenReturn(List.of());

        // When
        List<PostingLineBO> result = service.findPostingsByDates(accountBO(), PST_TIME.minusDays(1), PST_TIME);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("should forward the resolved account and the pageable and map the page content when postings are searched paged")
    void findPostingsByDatesPaged_maps_content() {
        // Given
        LedgerAccount account = account();
        Pageable pageable = PageRequest.of(1, 5);
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findPostingsByAccountAndDates(account, PST_TIME.minusDays(1), PST_TIME, pageable))
                .thenReturn(new PageImpl<>(List.of(storedLine())));

        // When
        Page<PostingLineBO> result = service.findPostingsByDatesPaged(accountBO(), PST_TIME.minusDays(1), PST_TIME, pageable);

        // Then
        assertEquals(1, result.getContent().size());
        assertEquals("stored line id", result.getContent().get(0).getId());
        verify(postingLineRepository).findPostingsByAccountAndDates(account, PST_TIME.minusDays(1), PST_TIME, pageable);
    }

    @Test
    @DisplayName("should map the posting line of the resolved account when a posting line is searched by transaction id")
    void findPostingLineById_maps_line() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findFirstByIdAndAccount(TRANSACTION_ID, account)).thenReturn(Optional.of(storedLine()));

        // When
        PostingLineBO result = service.findPostingLineById(accountBO(), TRANSACTION_ID);

        // Then
        assertAll(() -> assertEquals("stored line id", result.getId()),
                  () -> assertEquals(BigDecimal.TEN, result.getDebitAmount()),
                  () -> assertEquals(BigDecimal.ONE, result.getCreditAmount()),
                  () -> assertEquals(ACCOUNT_ID, result.getAccount().getId()));
    }

    @Test
    @DisplayName("should fail with POSTING_NOT_FOUND naming account and transaction when no posting line matches the transaction id")
    void findPostingLineById_not_found() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findFirstByIdAndAccount(TRANSACTION_ID, account)).thenReturn(Optional.empty());
        LedgerAccountBO accountBO = accountBO();

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.findPostingLineById(accountBO, TRANSACTION_ID));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.POSTING_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(ACCOUNT_ID), exception.getDevMsg()),
                  () -> assertTrue(exception.getDevMsg().contains(TRANSACTION_ID), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should return an empty list when no posting carries the given operation id")
    void findPostingsByOperationId_empty() {
        // Given
        when(postingRepository.findByOprId(OPR_ID)).thenReturn(List.of());

        // When
        List<PostingBO> result = service.findPostingsByOperationId(OPR_ID);

        // Then
        assertTrue(result.isEmpty());
    }

    private PostingLine storedLine() {
        PostingLine line = new PostingLine();
        line.setId("stored line id");
        line.setAccount(account());
        line.setDebitAmount(BigDecimal.TEN);
        line.setCreditAmount(BigDecimal.ONE);
        line.setOprId(OPR_ID);
        line.setPstTime(PST_TIME);
        OperationDetails details = new OperationDetails();
        details.setOpDetails("stored details");
        line.setDetails(details);
        return line;
    }

    private PostingBO postingBO(BigDecimal debit, BigDecimal credit) {
        PostingBO posting = new PostingBO();
        posting.setRecordUser("record user");
        posting.setOprId(OPR_ID);
        posting.setOprSrc("opr source");
        posting.setOprType("opr type");
        posting.setOprDetails("operation details");
        posting.setOprTime(PST_TIME.minusDays(2));
        posting.setPstTime(PST_TIME);
        posting.setValTime(PST_TIME.plusDays(1));
        posting.setPstType(PostingTypeBO.ADJ_TX);
        posting.setPstStatus(PostingStatusBO.OTHER);
        posting.setLedger(ledgerBO());
        posting.setLines(List.of(line("debit line id", debit, BigDecimal.ZERO), line("credit line id", BigDecimal.ZERO, credit)));
        return posting;
    }

    private PostingLineBO line(String id, BigDecimal debit, BigDecimal credit) {
        PostingLineBO line = new PostingLineBO();
        line.setId(id);
        line.setAccount(accountBO());
        line.setDebitAmount(debit);
        line.setCreditAmount(credit);
        line.setDetails("line details");
        line.setSrcAccount("source account");
        line.setSubOprSrcId("sub opr source id");
        return line;
    }

    private LedgerAccountBO accountBO() {
        LedgerAccountBO accountBO = new LedgerAccountBO();
        accountBO.setId(ACCOUNT_ID);
        return accountBO;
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
