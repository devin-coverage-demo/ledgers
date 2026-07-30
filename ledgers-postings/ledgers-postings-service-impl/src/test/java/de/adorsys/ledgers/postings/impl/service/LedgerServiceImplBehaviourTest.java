/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.AccountCategoryBO;
import de.adorsys.ledgers.postings.api.domain.BalanceSideBO;
import de.adorsys.ledgers.postings.api.domain.ChartOfAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
import de.adorsys.ledgers.postings.db.domain.AccountCategory;
import de.adorsys.ledgers.postings.db.domain.BalanceSide;
import de.adorsys.ledgers.postings.db.domain.ChartOfAccount;
import de.adorsys.ledgers.postings.db.domain.Ledger;
import de.adorsys.ledgers.postings.db.domain.LedgerAccount;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerAccountRepository;
import de.adorsys.ledgers.postings.db.repository.LedgerRepository;
import de.adorsys.ledgers.util.exception.PostingErrorCode;
import de.adorsys.ledgers.util.exception.PostingModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the read operations of {@link LedgerServiceImpl} and the inheritance rules applied when a
 * new ledger account is derived from a parent account or from its category.
 */
@ExtendWith(MockitoExtension.class)
class LedgerServiceImplBehaviourTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String USER = "Mr. Jones";
    private static final String LEDGER_ID = "ledger id";
    private static final String LEDGER_NAME = "ledger name";
    private static final String COA_ID = "coa id";
    private static final String PARENT_ID = "parent id";
    private static final String ACCOUNT_NAME = "account name";
    private static final String SHORT_DESC = "short desc";

    @InjectMocks
    private LedgerServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;

    @Test
    @DisplayName("should fail with NOT_ENOUGH_INFO when the name of a new ledger account is blank")
    void newLedgerAccount_blank_name() {
        // Given
        LedgerAccountBO input = new LedgerAccountBO();
        input.setName("   ");

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedgerAccount(input, USER));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode()),
                  () -> assertEquals("Missing model name.", exception.getDevMsg()));
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should fail with NO_CATEGORY naming the short description when a new ledger account has neither category nor parent")
    void newLedgerAccount_without_category_and_parent() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        LedgerAccountBO input = new LedgerAccountBO();
        input.setName(ACCOUNT_NAME);
        input.setShortDesc(SHORT_DESC);
        input.setLedger(new LedgerBO(null, LEDGER_ID, null, null, null, null, null));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedgerAccount(input, USER));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NO_CATEGORY, exception.getErrorCode()),
                  () -> assertEquals("Missing category for: " + SHORT_DESC, exception.getDevMsg()));
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should inherit ledger, category and balance side from the parent account when they are not submitted")
    void newLedgerAccount_inherits_from_parent() {
        // Given
        Ledger ledger = ledger();
        LedgerAccount parent = new LedgerAccount(PARENT_ID, DATE_TIME, USER, "parent short", "parent long", "parent name",
                                                ledger, null, ledger.getCoa(), BalanceSide.Dr, AccountCategory.LI);
        when(ledgerAccountRepository.findById(PARENT_ID)).thenReturn(Optional.of(parent));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LedgerAccountBO parentBO = new LedgerAccountBO();
        parentBO.setId(PARENT_ID);
        LedgerAccountBO input = new LedgerAccountBO();
        input.setName(ACCOUNT_NAME);
        input.setShortDesc(SHORT_DESC);
        input.setParent(parentBO);

        // When
        LedgerAccountBO result = service.newLedgerAccount(input, USER);

        // Then
        assertAll(() -> assertEquals(LEDGER_ID, result.getLedger().getId()),
                  () -> assertEquals(COA_ID, result.getCoa().getId()),
                  () -> assertEquals(AccountCategoryBO.LI, result.getCategory()),
                  () -> assertEquals(BalanceSideBO.Dr, result.getBalanceSide()),
                  () -> assertEquals(PARENT_ID, result.getParent().getId()),
                  () -> assertEquals(ACCOUNT_NAME, result.getName()),
                  () -> assertEquals(USER, result.getUserDetails()),
                  () -> assertNotNull(result.getId()),
                  () -> assertNotNull(result.getCreated()));
        verify(ledgerRepository, never()).findById(any());
    }

    @Test
    @DisplayName("should derive the balance side from the category default when no balance side and no parent are submitted")
    void newLedgerAccount_balance_side_from_category() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LedgerAccountBO input = new LedgerAccountBO();
        input.setName(ACCOUNT_NAME);
        input.setShortDesc(SHORT_DESC);
        input.setLedger(new LedgerBO(null, LEDGER_ID, null, null, null, null, null));
        input.setCategory(AccountCategoryBO.RE);

        // When
        LedgerAccountBO result = service.newLedgerAccount(input, USER);

        // Then
        assertAll(() -> assertEquals(BalanceSideBO.Cr, result.getBalanceSide()),
                  () -> assertEquals(AccountCategoryBO.RE, result.getCategory()),
                  () -> assertEquals(LEDGER_ID, result.getLedger().getId()),
                  () -> assertEquals(COA_ID, result.getCoa().getId()));
    }

    @Test
    @DisplayName("should keep the submitted balance side even when it contradicts the category default")
    void newLedgerAccount_keeps_submitted_balance_side() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LedgerAccountBO input = new LedgerAccountBO();
        input.setName(ACCOUNT_NAME);
        input.setLedger(new LedgerBO(null, LEDGER_ID, null, null, null, null, null));
        input.setCategory(AccountCategoryBO.RE);
        input.setBalanceSide(BalanceSideBO.Dr);

        // When
        LedgerAccountBO result = service.newLedgerAccount(input, USER);

        // Then
        assertEquals(BalanceSideBO.Dr, result.getBalanceSide());
    }

    @Test
    @DisplayName("should fail with CHART_OF_ACCOUNT_NOT_FOUND when the chart of account of a new ledger does not exist")
    void newLedger_coa_not_found() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());
        LedgerBO input = new LedgerBO(LEDGER_NAME, null, null, null, null, null, null);
        input.setCoa(new ChartOfAccountBO(null, COA_ID, null, null, null, null));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedger(input));

        // Then
        assertSame(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        verify(ledgerRepository, never()).save(any());
    }

    @Test
    @DisplayName("should return the mapped ledger when one exists with the given id")
    void findLedgerById() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));

        // When
        Optional<LedgerBO> result = service.findLedgerById(LEDGER_ID);

        // Then
        assertTrue(result.isPresent());
        assertAll(() -> assertEquals(LEDGER_ID, result.get().getId()),
                  () -> assertEquals(LEDGER_NAME, result.get().getName()),
                  () -> assertEquals(COA_ID, result.get().getCoa().getId()));
    }

    @Test
    @DisplayName("should return an empty optional when no ledger has the given id")
    void findLedgerById_not_found() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());

        // When
        Optional<LedgerBO> result = service.findLedgerById(LEDGER_ID);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should return the mapped ledger when one exists with the given name")
    void findLedgerByName() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.of(ledger()));

        // When
        Optional<LedgerBO> result = service.findLedgerByName(LEDGER_NAME);

        // Then
        assertTrue(result.isPresent());
        assertAll(() -> assertEquals(LEDGER_ID, result.get().getId()),
                  () -> assertEquals(LEDGER_NAME, result.get().getName()));
    }

    @Test
    @DisplayName("should return an empty optional when no ledger has the given name")
    void findLedgerByName_not_found() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.empty());

        // When
        Optional<LedgerBO> result = service.findLedgerByName(LEDGER_NAME);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should return the mapped ledger account with its category and balance side when one exists with the given id")
    void findLedgerAccountById() {
        // Given
        when(ledgerAccountRepository.findById("account id")).thenReturn(Optional.of(account("account id", ACCOUNT_NAME)));

        // When
        LedgerAccountBO result = service.findLedgerAccountById("account id");

        // Then
        assertAll(() -> assertEquals("account id", result.getId()),
                  () -> assertEquals(ACCOUNT_NAME, result.getName()),
                  () -> assertEquals(AccountCategoryBO.AS, result.getCategory()),
                  () -> assertEquals(BalanceSideBO.Dr, result.getBalanceSide()),
                  () -> assertEquals(LEDGER_ID, result.getLedger().getId()));
    }

    @Test
    @DisplayName("should fail with LEDGER_ACCOUNT_NOT_FOUND naming the id when no ledger account has the given id")
    void findLedgerAccountById_not_found() {
        // Given
        when(ledgerAccountRepository.findById("account id")).thenReturn(Optional.empty());

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.findLedgerAccountById("account id"));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains("account id"), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should key the returned accounts by their name when accounts are looked up by iban")
    void finLedgerAccountsByIbans() {
        // Given
        Ledger ledger = ledger();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.getAccountsByIbans(anySet(), any()))
                .thenReturn(List.of(account("id1", "DE1"), account("id2", "DE2")));

        // When
        Map<String, LedgerAccountBO> result = service.finLedgerAccountsByIbans(Set.of("DE1", "DE2"),
                                                                              new LedgerBO(null, LEDGER_ID, null, null, null, null, null));

        // Then
        assertEquals(Set.of("DE1", "DE2"), result.keySet());
        assertAll(() -> assertEquals("id1", result.get("DE1").getId()),
                  () -> assertEquals("id2", result.get("DE2").getId()));
        verify(ledgerAccountRepository).getAccountsByIbans(Set.of("DE1", "DE2"), ledger);
    }

    private Ledger ledger() {
        return new Ledger(LEDGER_ID, DATE_TIME, USER, "ledger short", "ledger long", LEDGER_NAME, coa());
    }

    private ChartOfAccount coa() {
        return new ChartOfAccount(COA_ID, DATE_TIME, USER, "coa short", "coa long", "coa name");
    }

    private LedgerAccount account(String id, String name) {
        return new LedgerAccount(id, DATE_TIME, USER, SHORT_DESC, "long desc", name,
                                 ledger(), null, coa(), BalanceSide.Dr, AccountCategory.AS);
    }
}
