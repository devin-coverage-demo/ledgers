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
import de.adorsys.ledgers.postings.db.domain.Posting;
import de.adorsys.ledgers.postings.db.domain.PostingLine;
import de.adorsys.ledgers.postings.db.domain.PostingStatus;
import de.adorsys.ledgers.postings.db.domain.PostingType;
import de.adorsys.ledgers.postings.db.domain.StmtStatus;
import de.adorsys.ledgers.postings.db.repository.AccountStmtRepository;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.postings.db.repository.PostingLineRepository;
import de.adorsys.ledgers.postings.db.repository.PostingRepository;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the object graph {@link PostingServiceImpl#newPosting} builds: the generated record data,
 * the antecedent chaining, the discarding of a predecessor posting and the posting lines.
 */
@ExtendWith(MockitoExtension.class)
@SuppressWarnings("CPD-START")
class PostingServiceImplStateTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String LEDGER_ID = "ledgerId";
    private static final String ACCOUNT_ID = "accountId";
    private static final String OPR_ID = "oprId";
    private static final String LINE_ID = "lineId";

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

    @Captor
    private ArgumentCaptor<Posting> postingCaptor;

    @Test
    @DisplayName("should copy the operation data, generate an id, stamp the record time and resolve the ledger when creating a posting")
    void should_generate_record_data_and_resolve_ledger_when_creating_posting() {
        // Given
        Ledger ledger = ledger();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        PostingBO posting = posting();
        posting.setId("clientSuppliedId");
        posting.setRecordTime(DATE_TIME.minusYears(1));
        posting.setValTime(DATE_TIME.plusDays(2));
        posting.setOprTime(DATE_TIME.minusHours(2));
        posting.setOprSrc("oprSrc");

        // When
        PostingBO result = service.newPosting(posting);

        // Then
        verify(postingRepository).save(postingCaptor.capture());
        Posting saved = postingCaptor.getValue();
        assertNotNull(saved.getId());
        assertNotEquals("clientSuppliedId", saved.getId());
        assertNotEquals(DATE_TIME.minusYears(1), saved.getRecordTime());
        assertSame(ledger, saved.getLedger());
        assertEquals(OPR_ID, saved.getOprId());
        assertEquals("oprType", saved.getOprType());
        assertEquals("oprSrc", saved.getOprSrc());
        assertEquals(DATE_TIME.minusHours(2), saved.getOprTime());
        assertEquals(DATE_TIME, saved.getPstTime());
        assertEquals(DATE_TIME.plusDays(2), saved.getValTime());
        assertEquals(PostingType.BUSI_TX, saved.getPstType());
        assertEquals(PostingStatus.POSTED, saved.getPstStatus());
        assertEquals("recordUser", saved.getRecordUser());
        assertEquals("details", saved.getOprDetails().getOpDetails());
        assertNotNull(saved.getHash());
        assertEquals(saved.getId(), result.getId());
    }

    @Test
    @DisplayName("should chain the new posting to the last recorded posting of the ledger when one exists")
    void should_chain_to_last_recorded_posting_when_one_exists() {
        // Given
        Posting antecedent = new Posting();
        antecedent.setId("antecedentId");
        antecedent.setHash("antecedentHash");
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.findFirstByLedgerOrderByRecordTimeDesc(any())).thenReturn(Optional.of(antecedent));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        PostingBO posting = posting();
        posting.setAntecedentId("clientSuppliedAntecedentId");
        posting.setAntecedentHash("clientSuppliedAntecedentHash");

        // When
        service.newPosting(posting);

        // Then
        verify(postingRepository).save(postingCaptor.capture());
        assertEquals("antecedentId", postingCaptor.getValue().getAntecedentId());
        assertEquals("antecedentHash", postingCaptor.getValue().getAntecedentHash());
    }

    @Test
    @DisplayName("should leave the antecedent data empty when the ledger has no recorded posting yet")
    void should_leave_antecedent_empty_when_ledger_has_no_posting_yet() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.findFirstByLedgerOrderByRecordTimeDesc(any())).thenReturn(Optional.empty());
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        PostingBO posting = posting();
        posting.setAntecedentId("clientSuppliedAntecedentId");
        posting.setAntecedentHash("clientSuppliedAntecedentHash");

        // When
        service.newPosting(posting);

        // Then
        verify(postingRepository).save(postingCaptor.capture());
        assertNull(postingCaptor.getValue().getAntecedentId());
        assertNull(postingCaptor.getValue().getAntecedentHash());
    }

    @Test
    @DisplayName("should discard the previous posting of the operation and cross reference both postings when the operation was already posted")
    void should_discard_previous_posting_when_operation_was_already_posted() {
        // Given
        Posting predecessor = new Posting();
        predecessor.setId("predecessorId");
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.findByOprIdAndDiscardingIdIsNull(OPR_ID)).thenReturn(Optional.of(predecessor));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newPosting(posting());

        // Then
        verify(postingRepository, times(2)).save(postingCaptor.capture());
        Posting discarded = postingCaptor.getAllValues().get(0);
        Posting created = postingCaptor.getAllValues().get(1);
        assertSame(predecessor, discarded);
        assertEquals(created.getId(), discarded.getDiscardingId());
        assertEquals(created.getRecordTime(), discarded.getDiscardedTime());
        assertEquals("predecessorId", created.getDiscardedId());
    }

    @Test
    @DisplayName("should persist only the new posting and leave the discard fields empty when the operation was not posted before")
    void should_not_discard_anything_when_operation_was_not_posted_before() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(postingRepository.findByOprIdAndDiscardingIdIsNull(OPR_ID)).thenReturn(Optional.empty());
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newPosting(posting());

        // Then
        verify(postingRepository, times(1)).save(postingCaptor.capture());
        assertNull(postingCaptor.getValue().getDiscardedId());
        assertNull(postingCaptor.getValue().getDiscardedTime());
        assertNull(postingCaptor.getValue().getDiscardingId());
    }

    @Test
    @DisplayName("should base each line on the latest closed statement of its account when one exists")
    void should_base_lines_on_latest_closed_statement_when_one_exists() {
        // Given
        AccountStmt baseLine = new AccountStmt();
        baseLine.setId("baseLineId");
        baseLine.setStmtStatus(StmtStatus.CLOSED);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account()));
        when(accountStmtRepository.findFirstByAccountAndStmtStatusAndPstTimeLessThanOrderByPstTimeDescStmtSeqNbrDesc(any(), any(), any()))
                .thenReturn(Optional.of(baseLine));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newPosting(posting());

        // Then
        verify(postingRepository).save(postingCaptor.capture());
        assertEquals("baseLineId", postingCaptor.getValue().getLines().get(0).getBaseLine());
    }

    @Test
    @DisplayName("should copy the line data, attach the resolved account and denormalise the posting data onto every line")
    void should_denormalise_posting_data_onto_lines_when_creating_posting() {
        // Given
        LedgerAccount account = account();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newPosting(posting());

        // Then
        verify(postingRepository).save(postingCaptor.capture());
        Posting saved = postingCaptor.getValue();
        assertEquals(1, saved.getLines().size());
        PostingLine line = saved.getLines().get(0);
        assertEquals(LINE_ID, line.getId());
        assertSame(account, line.getAccount());
        assertEquals(BigDecimal.TEN, line.getDebitAmount());
        assertEquals(BigDecimal.TEN, line.getCreditAmount());
        assertEquals("srcAccount", line.getSrcAccount());
        assertEquals("subOprSrcId", line.getSubOprSrcId());
        assertEquals("lineDetails", line.getDetails().getOpDetails());
        assertEquals(saved.getOprId(), line.getOprId());
        assertEquals(saved.getPstTime(), line.getPstTime());
        assertEquals(saved.getRecordTime(), line.getRecordTime());
        assertEquals(saved.getPstType(), line.getPstType());
        assertEquals(saved.getPstStatus(), line.getPstStatus());
        assertEquals(saved.getHash(), line.getHash());
    }

    @Test
    @DisplayName("should query the posting lines of the resolved account within the given time range when reading postings by dates")
    void should_query_lines_of_resolved_account_and_range_when_reading_postings_by_dates() {
        // Given
        LedgerAccount account = account();
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));
        when(postingLineRepository.findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(any(), any(), any()))
                .thenReturn(List.of());
        LedgerAccountBO accountBO = new LedgerAccountBO();
        accountBO.setId(ACCOUNT_ID);

        // When
        service.findPostingsByDates(accountBO, DATE_TIME.minusDays(1), DATE_TIME);

        // Then
        verify(postingLineRepository).findByAccountAndPstTimeGreaterThanAndPstTimeLessThanEqualAndDiscardedTimeIsNullOrderByPstTimeDesc(account, DATE_TIME.minusDays(1), DATE_TIME);
    }

    private PostingBO posting() {
        PostingBO posting = new PostingBO();
        posting.setOprId(OPR_ID);
        posting.setOprType("oprType");
        posting.setOprDetails("details");
        posting.setRecordUser("recordUser");
        posting.setPstTime(DATE_TIME);
        posting.setPstType(PostingTypeBO.BUSI_TX);
        posting.setPstStatus(PostingStatusBO.POSTED);
        posting.setLedger(ledgerBO());
        posting.setLines(List.of(line()));
        return posting;
    }

    private PostingLineBO line() {
        PostingLineBO line = new PostingLineBO();
        LedgerAccountBO accountBO = new LedgerAccountBO();
        accountBO.setId(ACCOUNT_ID);
        line.setId(LINE_ID);
        line.setAccount(accountBO);
        line.setDebitAmount(BigDecimal.TEN);
        line.setCreditAmount(BigDecimal.TEN);
        line.setDetails("lineDetails");
        line.setSrcAccount("srcAccount");
        line.setSubOprSrcId("subOprSrcId");
        return line;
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
