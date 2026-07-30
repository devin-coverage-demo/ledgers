/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.AccountCategoryBO;
import de.adorsys.ledgers.postings.api.domain.BalanceSideBO;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers how {@link LedgerServiceImpl#newLedgerAccount} derives the ledger, the chart of account,
 * the account category and the balance side of a new account.
 */
@ExtendWith(MockitoExtension.class)
class LedgerServiceImplAccountCreationTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String USER = "Mr. Jones";
    private static final String LEDGER_ID = "ledgerId";
    private static final String PARENT_ID = "parentId";
    private static final String ACCOUNT_NAME = "accountName";

    @InjectMocks
    private LedgerServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;

    @Captor
    private ArgumentCaptor<LedgerAccount> accountCaptor;

    @Test
    @DisplayName("should reject the account with NOT_ENOUGH_INFO when the name consists of whitespace only")
    void should_reject_account_when_name_is_blank() {
        // Given
        LedgerAccountBO account = new LedgerAccountBO();
        account.setName("   ");

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedgerAccount(account, USER));

        // Then
        assertEquals(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        assertEquals("Missing model name.", exception.getDevMsg());
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should fail with NO_CATEGORY naming the short description when there is neither a parent account nor a category")
    void should_fail_with_no_category_when_neither_parent_nor_category_is_given() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        LedgerAccountBO account = accountBO(null, null, null);
        account.setShortDesc("current accounts");

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedgerAccount(account, USER));

        // Then
        assertEquals(PostingErrorCode.NO_CATEGORY, exception.getErrorCode());
        assertEquals("Missing category for: current accounts", exception.getDevMsg());
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should inherit ledger, chart of account, category and balance side from the parent when they are not given")
    void should_inherit_from_parent_when_category_and_balance_side_are_absent() {
        // Given
        LedgerAccount parent = parentAccount(AccountCategory.LI, BalanceSide.Cr);
        when(ledgerAccountRepository.findById(PARENT_ID)).thenReturn(Optional.of(parent));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        LedgerAccountBO account = accountBO(parentBO(), null, null);

        // When
        service.newLedgerAccount(account, USER);

        // Then
        verify(ledgerAccountRepository).save(accountCaptor.capture());
        LedgerAccount saved = accountCaptor.getValue();
        assertSame(parent, saved.getParent());
        assertSame(parent.getLedger(), saved.getLedger());
        assertSame(parent.getLedger().getCoa(), saved.getCoa());
        assertEquals(AccountCategory.LI, saved.getCategory());
        assertEquals(BalanceSide.Cr, saved.getBalanceSide());
        verify(ledgerRepository, never()).findById(any());
    }

    @Test
    @DisplayName("should take the balance side from the parent even when the parent contradicts the given category")
    void should_prefer_parent_balance_side_when_category_is_given_without_balance_side() {
        // Given
        LedgerAccount parent = parentAccount(AccountCategory.LI, BalanceSide.Cr);
        when(ledgerAccountRepository.findById(PARENT_ID)).thenReturn(Optional.of(parent));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newLedgerAccount(accountBO(parentBO(), AccountCategoryBO.AS, null), USER);

        // Then
        verify(ledgerAccountRepository).save(accountCaptor.capture());
        assertEquals(AccountCategory.AS, accountCaptor.getValue().getCategory());
        assertEquals(BalanceSide.Cr, accountCaptor.getValue().getBalanceSide());
    }

    @Test
    @DisplayName("should default the balance side to the category default when there is no parent account")
    void should_default_balance_side_from_category_when_no_parent_is_given() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newLedgerAccount(accountBO(null, AccountCategoryBO.AS, null), USER);

        // Then
        verify(ledgerAccountRepository).save(accountCaptor.capture());
        LedgerAccount saved = accountCaptor.getValue();
        assertNull(saved.getParent());
        assertEquals(AccountCategory.AS, saved.getCategory());
        assertEquals(BalanceSide.Dr, saved.getBalanceSide());
    }

    @Test
    @DisplayName("should keep the given balance side when both category and balance side are provided")
    void should_keep_given_balance_side_when_it_is_provided() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newLedgerAccount(accountBO(null, AccountCategoryBO.AS, BalanceSideBO.DrCr), USER);

        // Then
        verify(ledgerAccountRepository).save(accountCaptor.capture());
        assertEquals(AccountCategory.AS, accountCaptor.getValue().getCategory());
        assertEquals(BalanceSide.DrCr, accountCaptor.getValue().getBalanceSide());
    }

    @Test
    @DisplayName("should stamp a generated id, the creation time and the calling user on the account when creating it")
    void should_stamp_generated_id_creation_time_and_user_when_creating_account() {
        // Given
        Ledger ledger = ledger();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        LedgerAccountBO account = accountBO(null, AccountCategoryBO.AS, null);
        account.setId("clientSuppliedId");
        account.setUserDetails("clientSuppliedUser");
        account.setCreated(DATE_TIME);
        account.setShortDesc("short");
        account.setLongDesc("long");

        // When
        LedgerAccountBO result = service.newLedgerAccount(account, USER);

        // Then
        verify(ledgerAccountRepository).save(accountCaptor.capture());
        LedgerAccount saved = accountCaptor.getValue();
        assertNotNull(saved.getId());
        assertNotEquals("clientSuppliedId", saved.getId());
        assertNotNull(saved.getCreated());
        assertNotEquals(DATE_TIME, saved.getCreated());
        assertEquals(USER, saved.getUserDetails());
        assertEquals(ACCOUNT_NAME, saved.getName());
        assertEquals("short", saved.getShortDesc());
        assertEquals("long", saved.getLongDesc());
        assertSame(ledger, saved.getLedger());
        assertSame(ledger.getCoa(), saved.getCoa());
        assertEquals(saved.getId(), result.getId());
    }

    @Test
    @DisplayName("should propagate LEDGER_NOT_FOUND when no parent is given and the ledger is unknown")
    void should_propagate_ledger_not_found_when_ledger_is_unknown() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        LedgerAccountBO account = accountBO(null, AccountCategoryBO.AS, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedgerAccount(account, USER));

        // Then
        assertEquals(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should propagate LEDGER_ACCOUNT_NOT_FOUND when the given parent account does not exist")
    void should_propagate_account_not_found_when_parent_is_unknown() {
        // Given
        when(ledgerAccountRepository.findById(PARENT_ID)).thenReturn(Optional.empty());
        LedgerAccountBO account = accountBO(parentBO(), AccountCategoryBO.AS, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedgerAccount(account, USER));

        // Then
        assertEquals(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        verify(ledgerAccountRepository, never()).save(any());
    }

    private LedgerAccountBO accountBO(LedgerAccountBO parent, AccountCategoryBO category, BalanceSideBO balanceSide) {
        LedgerAccountBO account = new LedgerAccountBO();
        account.setName(ACCOUNT_NAME);
        account.setParent(parent);
        account.setCategory(category);
        account.setBalanceSide(balanceSide);
        LedgerBO ledger = new LedgerBO();
        ledger.setId(LEDGER_ID);
        account.setLedger(ledger);
        return account;
    }

    private LedgerAccountBO parentBO() {
        LedgerAccountBO parent = new LedgerAccountBO();
        parent.setId(PARENT_ID);
        return parent;
    }

    private LedgerAccount parentAccount(AccountCategory category, BalanceSide balanceSide) {
        LedgerAccount parent = new LedgerAccount();
        parent.setId(PARENT_ID);
        parent.setLedger(ledger());
        parent.setCategory(category);
        parent.setBalanceSide(balanceSide);
        return parent;
    }

    private Ledger ledger() {
        ChartOfAccount coa = new ChartOfAccount("coaId", DATE_TIME, USER, "short", "long", "coaName");
        return new Ledger(LEDGER_ID, DATE_TIME, USER, "short", "long", "ledgerName", coa);
    }
}
