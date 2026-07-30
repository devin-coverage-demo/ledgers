/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.ChartOfAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Complements {@link LedgerServiceImplTest} by covering the ledger lookups, the iban based
 * account lookup and the fields handed to the repository when a ledger is created.
 */
@ExtendWith(MockitoExtension.class)
class LedgerServiceImplLookupTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String USER = "Mr. Jones";
    private static final String LEDGER_ID = "ledgerId";
    private static final String LEDGER_NAME = "ledgerName";

    @InjectMocks
    private LedgerServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;

    @Captor
    private ArgumentCaptor<Ledger> ledgerCaptor;

    @Test
    @DisplayName("should return an empty optional when no ledger has the given id")
    void should_return_empty_optional_when_ledger_id_is_unknown() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());

        // When
        Optional<LedgerBO> result = service.findLedgerById(LEDGER_ID);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should return an empty optional when no ledger has the given name")
    void should_return_empty_optional_when_ledger_name_is_unknown() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.empty());

        // When
        Optional<LedgerBO> result = service.findLedgerByName(LEDGER_NAME);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should map the ledger with its chart of account when a ledger is found by id")
    void should_map_ledger_with_coa_when_found_by_id() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger()));

        // When
        Optional<LedgerBO> result = service.findLedgerById(LEDGER_ID);

        // Then
        assertTrue(result.isPresent());
        LedgerBO found = result.get();
        assertEquals(LEDGER_ID, found.getId());
        assertEquals(LEDGER_NAME, found.getName());
        assertEquals(USER, found.getUserDetails());
        assertEquals(DATE_TIME, found.getCreated());
        assertEquals("coaName", found.getCoa().getName());
    }

    @Test
    @DisplayName("should map the ledger when a ledger is found by name")
    void should_map_ledger_when_found_by_name() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.of(ledger()));

        // When
        Optional<LedgerBO> result = service.findLedgerByName(LEDGER_NAME);

        // Then
        assertTrue(result.isPresent());
        assertEquals(LEDGER_ID, result.get().getId());
        assertEquals(LEDGER_NAME, result.get().getName());
    }

    @Test
    @DisplayName("should persist a ledger carrying a generated id, the resolved chart of account and the ledger name as user details")
    void should_persist_resolved_coa_and_generated_id_when_creating_ledger() {
        // Given
        ChartOfAccount storedCoa = new ChartOfAccount("coaId", DATE_TIME, USER, "short", "long", "coaName");
        when(chartOfAccountRepo.findOptionalByName("coaName")).thenReturn(Optional.of(storedCoa));
        when(ledgerRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        LedgerBO ledgerBO = new LedgerBO(LEDGER_NAME, "clientSuppliedId", DATE_TIME, "clientSuppliedUser", "short", "long", new ChartOfAccountBO("coaName", null, DATE_TIME, USER, "short", "long"));

        // When
        service.newLedger(ledgerBO);

        // Then
        verify(ledgerRepository).save(ledgerCaptor.capture());
        Ledger saved = ledgerCaptor.getValue();
        assertNotEquals("clientSuppliedId", saved.getId());
        assertNotEquals(DATE_TIME, saved.getCreated());
        assertEquals(LEDGER_NAME, saved.getName());
        assertEquals(LEDGER_NAME, saved.getUserDetails());
        assertEquals("short", saved.getShortDesc());
        assertEquals("long", saved.getLongDesc());
        assertSame(storedCoa, saved.getCoa());
    }

    @Test
    @DisplayName("should propagate CHART_OF_ACCOUNT_NOT_FOUND and persist nothing when the chart of account of a new ledger is unknown")
    void should_not_persist_ledger_when_coa_is_unknown() {
        // Given
        when(chartOfAccountRepo.findOptionalByName("coaName")).thenReturn(Optional.empty());
        LedgerBO ledgerBO = new LedgerBO(LEDGER_NAME, null, DATE_TIME, USER, "short", "long", new ChartOfAccountBO("coaName", null, DATE_TIME, USER, "short", "long"));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.newLedger(ledgerBO));

        // Then
        assertEquals(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        verify(ledgerRepository, never()).save(any());
    }

    @Test
    @DisplayName("should key the returned accounts by account name when looking accounts up by ibans")
    void should_key_accounts_by_name_when_looking_up_by_ibans() {
        // Given
        Ledger ledger = ledger();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.getAccountsByIbans(anySet(), any())).thenReturn(List.of(account("DE91100000000123456789"), account("DE56100000000987654321")));
        LedgerBO ledgerBO = new LedgerBO();
        ledgerBO.setId(LEDGER_ID);

        // When
        Map<String, LedgerAccountBO> result = service.finLedgerAccountsByIbans(Set.of("DE91100000000123456789", "DE56100000000987654321"), ledgerBO);

        // Then
        assertEquals(Set.of("DE91100000000123456789", "DE56100000000987654321"), result.keySet());
        assertEquals("DE91100000000123456789", result.get("DE91100000000123456789").getName());
        verify(ledgerAccountRepository).getAccountsByIbans(anySet(), any());
    }

    @Test
    @DisplayName("should propagate LEDGER_NOT_FOUND rather than returning an empty map when the ledger is unknown for an iban lookup")
    void should_propagate_ledger_not_found_when_looking_up_by_ibans_with_unknown_ledger() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        LedgerBO ledgerBO = new LedgerBO();
        ledgerBO.setId(LEDGER_ID);
        Set<String> ibans = Set.of("DE91100000000123456789");

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.finLedgerAccountsByIbans(ibans, ledgerBO));

        // Then
        assertEquals(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        verify(ledgerAccountRepository, never()).getAccountsByIbans(anySet(), any());
    }

    @Test
    @DisplayName("should look the ledger up by id and not by name when the ledger carries both for an iban lookup")
    void should_look_ledger_up_by_id_when_both_id_and_name_are_given_for_ibans() {
        // Given
        Ledger ledger = ledger();
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(ledger));
        when(ledgerAccountRepository.getAccountsByIbans(anySet(), any())).thenReturn(List.of());
        LedgerBO ledgerBO = new LedgerBO();
        ledgerBO.setId(LEDGER_ID);
        ledgerBO.setName(LEDGER_NAME);

        // When
        service.finLedgerAccountsByIbans(Set.of("DE91100000000123456789"), ledgerBO);

        // Then
        verify(ledgerAccountRepository).getAccountsByIbans(anySet(), ledgerCaptor.capture());
        assertSame(ledger, ledgerCaptor.getValue());
        verify(ledgerRepository, never()).findOptionalByName(any());
    }

    private LedgerAccount account(String name) {
        LedgerAccount account = new LedgerAccount();
        account.setId(name + "Id");
        account.setName(name);
        return account;
    }

    private Ledger ledger() {
        ChartOfAccount coa = new ChartOfAccount("coaId", DATE_TIME, USER, "short", "long", "coaName");
        return new Ledger(LEDGER_ID, DATE_TIME, USER, "short", "long", LEDGER_NAME, coa);
    }
}
