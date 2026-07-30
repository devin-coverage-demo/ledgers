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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceImplAccountCreationTest {
    private static final LocalDateTime CREATED = LocalDateTime.of(2019, 5, 6, 7, 8);
    private static final String USER_NAME = "Mr. Jones";
    private static final String LEDGER_ID = "ledgerId";
    private static final String LEDGER_NAME = "ledgerName";
    private static final String PARENT_ID = "parentId";
    private static final String ACCOUNT_NAME = "accountName";
    private static final ChartOfAccount COA = new ChartOfAccount("coaId", CREATED, USER_NAME, "coa short", "coa long", "coaName");
    private static final Ledger LEDGER = new Ledger(LEDGER_ID, CREATED, USER_NAME, "ledger short", "ledger long", LEDGER_NAME, COA);

    @InjectMocks
    private LedgerServiceImpl ledgerService;

    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void should_reject_account_creation_with_NOT_ENOUGH_INFO_when_name_is_blank(String name) {
        // Given
        LedgerAccountBO account = accountBO(name, AccountCategoryBO.AS, null, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> ledgerService.newLedgerAccount(account, USER_NAME));

        // Then
        assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        assertEquals("Missing model name.", exception.getDevMsg());
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    void should_fail_with_NO_CATEGORY_naming_the_short_description_when_neither_category_nor_parent_is_given() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(LEDGER));
        LedgerAccountBO account = accountBO(ACCOUNT_NAME, null, null, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> ledgerService.newLedgerAccount(account, USER_NAME));

        // Then
        assertSame(PostingErrorCode.NO_CATEGORY, exception.getErrorCode());
        assertEquals("Missing category for: short desc", exception.getDevMsg());
        verify(ledgerAccountRepository, never()).save(any());
    }

    @Test
    void should_inherit_ledger_category_and_balance_side_from_the_parent_when_a_parent_account_is_given() {
        // Given
        LedgerAccount parent = new LedgerAccount(PARENT_ID, CREATED, USER_NAME, "parent short", "parent long",
                                                 "parentName", LEDGER, null, COA, BalanceSide.Cr, AccountCategory.AS);
        when(ledgerAccountRepository.findById(PARENT_ID)).thenReturn(Optional.of(parent));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        LedgerAccountBO account = accountBO(ACCOUNT_NAME, null, null, parentBO());

        // When
        LedgerAccountBO result = ledgerService.newLedgerAccount(account, USER_NAME);

        // Then
        LedgerAccount persisted = capturePersistedAccount();
        assertSame(LEDGER, persisted.getLedger());
        assertSame(parent, persisted.getParent());
        assertSame(COA, persisted.getCoa());
        // Parent is an AS account whose default balance side would be Dr: the parent's own side must win.
        assertEquals(BalanceSide.Cr, persisted.getBalanceSide());
        assertEquals(AccountCategory.AS, persisted.getCategory());
        assertEquals(ACCOUNT_NAME, persisted.getName());
        assertEquals(USER_NAME, persisted.getUserDetails());
        assertEquals(AccountCategoryBO.AS, result.getCategory());
        assertEquals(BalanceSideBO.Cr, result.getBalanceSide());
        verify(ledgerRepository, never()).findById(anyString());
    }

    @ParameterizedTest
    @CsvSource({"AS,Dr", "LI,Cr", "EX,Dr", "NOOP,DrCr"})
    void should_derive_the_balance_side_from_the_category_default_when_no_balance_side_and_no_parent_is_given(AccountCategoryBO category, BalanceSide expected) {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(LEDGER));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        ledgerService.newLedgerAccount(accountBO(ACCOUNT_NAME, category, null, null), USER_NAME);

        // Then
        assertEquals(expected, capturePersistedAccount().getBalanceSide());
    }

    @Test
    void should_keep_the_submitted_balance_side_when_it_contradicts_the_category_default() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(LEDGER));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        ledgerService.newLedgerAccount(accountBO(ACCOUNT_NAME, AccountCategoryBO.AS, BalanceSideBO.Cr, null), USER_NAME);

        // Then
        LedgerAccount persisted = capturePersistedAccount();
        assertEquals(BalanceSide.Cr, persisted.getBalanceSide());
        assertEquals(AccountCategory.AS, persisted.getCategory());
    }

    @Test
    void should_generate_id_and_creation_time_and_set_the_ledger_coa_when_no_parent_is_given() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(LEDGER));
        when(ledgerAccountRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        LedgerAccountBO account = accountBO(ACCOUNT_NAME, AccountCategoryBO.LI, null, null);
        account.setId("submittedId");
        account.setCreated(CREATED);

        // When
        LedgerAccountBO result = ledgerService.newLedgerAccount(account, USER_NAME);

        // Then
        LedgerAccount persisted = capturePersistedAccount();
        assertNotNull(persisted.getId());
        assertNotEquals("submittedId", persisted.getId());
        assertNotNull(persisted.getCreated());
        assertNotEquals(CREATED, persisted.getCreated());
        assertSame(LEDGER, persisted.getLedger());
        assertSame(COA, persisted.getCoa());
        assertEquals("short desc", persisted.getShortDesc());
        assertEquals("long desc", persisted.getLongDesc());
        assertEquals(persisted.getId(), result.getId());
    }

    @Test
    void should_return_the_mapped_ledger_when_one_exists_for_the_id() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(LEDGER));

        // When
        Optional<LedgerBO> result = ledgerService.findLedgerById(LEDGER_ID);

        // Then
        assertTrue(result.isPresent());
        assertEquals(LEDGER_ID, result.get().getId());
        assertEquals(LEDGER_NAME, result.get().getName());
        assertEquals(COA.getName(), result.get().getCoa().getName());
    }

    @Test
    void should_return_empty_optional_when_no_ledger_has_the_id() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());

        // When
        Optional<LedgerBO> result = ledgerService.findLedgerById(LEDGER_ID);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void should_return_the_mapped_ledger_when_one_exists_for_the_name() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.of(LEDGER));

        // When
        Optional<LedgerBO> result = ledgerService.findLedgerByName(LEDGER_NAME);

        // Then
        assertTrue(result.isPresent());
        assertEquals(LEDGER_ID, result.get().getId());
        assertEquals(LEDGER_NAME, result.get().getName());
    }

    @Test
    void should_return_empty_optional_when_no_ledger_has_the_name() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.empty());

        // When
        Optional<LedgerBO> result = ledgerService.findLedgerByName(LEDGER_NAME);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void should_key_accounts_by_name_and_query_with_the_resolved_ledger_when_searching_by_ibans() {
        // Given
        Set<String> ibans = Set.of("DE1", "DE2");
        LedgerAccount first = new LedgerAccount("id1", CREATED, USER_NAME, "s", "l", "DE1", LEDGER, null, COA, BalanceSide.Dr, AccountCategory.AS);
        LedgerAccount second = new LedgerAccount("id2", CREATED, USER_NAME, "s", "l", "DE2", LEDGER, null, COA, BalanceSide.Cr, AccountCategory.LI);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(LEDGER));
        when(ledgerAccountRepository.getAccountsByIbans(eq(ibans), any())).thenReturn(List.of(first, second));

        // When
        Map<String, LedgerAccountBO> result = ledgerService.finLedgerAccountsByIbans(ibans, ledgerBO());

        // Then
        assertEquals(Set.of("DE1", "DE2"), result.keySet());
        assertEquals("id1", result.get("DE1").getId());
        assertEquals("id2", result.get("DE2").getId());
        ArgumentCaptor<Ledger> captor = ArgumentCaptor.forClass(Ledger.class);
        verify(ledgerAccountRepository).getAccountsByIbans(eq(ibans), captor.capture());
        assertSame(LEDGER, captor.getValue());
    }

    private LedgerAccount capturePersistedAccount() {
        ArgumentCaptor<LedgerAccount> captor = ArgumentCaptor.forClass(LedgerAccount.class);
        verify(ledgerAccountRepository).save(captor.capture());
        return captor.getValue();
    }

    private LedgerAccountBO accountBO(String name, AccountCategoryBO category, BalanceSideBO balanceSide, LedgerAccountBO parent) {
        LedgerAccountBO account = new LedgerAccountBO();
        account.setName(name);
        account.setShortDesc("short desc");
        account.setLongDesc("long desc");
        account.setLedger(ledgerBO());
        account.setCategory(category);
        account.setBalanceSide(balanceSide);
        account.setParent(parent);
        return account;
    }

    private LedgerAccountBO parentBO() {
        LedgerAccountBO parent = new LedgerAccountBO();
        parent.setId(PARENT_ID);
        return parent;
    }

    private LedgerBO ledgerBO() {
        LedgerBO ledger = new LedgerBO();
        ledger.setId(LEDGER_ID);
        return ledger;
    }
}
