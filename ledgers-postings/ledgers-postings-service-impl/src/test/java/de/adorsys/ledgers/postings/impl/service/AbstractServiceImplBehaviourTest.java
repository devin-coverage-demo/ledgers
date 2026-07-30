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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Complements {@link AbstractServiceImplTest} by asserting the error code and the developer
 * message of each failure branch and by asserting which entity is actually returned.
 */
@ExtendWith(MockitoExtension.class)
class AbstractServiceImplBehaviourTest {
    private static final String COA_ID = "coa id";
    private static final String COA_NAME = "coa name";
    private static final String ACCOUNT_ID = "ledger account id";
    private static final String ACCOUNT_NAME = "ledger account name";
    private static final String LEDGER_ID = "ledger id";
    private static final String LEDGER_NAME = "ledger name";

    @InjectMocks
    private AbstractServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;

    @Test
    @DisplayName("should resolve the chart of account by id and ignore the name when both are present")
    void loadCoa_id_wins_over_name() {
        // Given
        ChartOfAccount stored = coa(COA_ID, COA_NAME);
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.of(stored));

        // When
        ChartOfAccount result = service.loadCoa(coaBO(COA_ID, COA_NAME));

        // Then
        assertSame(stored, result);
        verify(chartOfAccountRepo, never()).findOptionalByName(anyString());
    }

    @Test
    @DisplayName("should resolve the chart of account by name when the id is null")
    void loadCoa_by_name_when_id_null() {
        // Given
        ChartOfAccount stored = coa(COA_ID, COA_NAME);
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.of(stored));

        // When
        ChartOfAccount result = service.loadCoa(coaBO(null, COA_NAME));

        // Then
        assertSame(stored, result);
        verify(chartOfAccountRepo, never()).findById(anyString());
    }

    @Test
    @DisplayName("should fail with CHART_OF_ACCOUNT_NOT_FOUND naming the id when no chart of account has that id")
    void loadCoa_by_id_not_found() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());
        ChartOfAccountBO coaBO = coaBO(COA_ID, COA_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coaBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(COA_ID), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should fail with CHART_OF_ACCOUNT_NOT_FOUND naming the name when no chart of account has that name")
    void loadCoa_by_name_not_found() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.empty());
        ChartOfAccountBO coaBO = coaBO(null, COA_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coaBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(COA_NAME), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should fail with NOT_ENOUGH_INFO when the chart of account carries neither id nor name")
    void loadCoa_without_identifier() {
        // Given
        ChartOfAccountBO coaBO = coaBO(null, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coaBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains("does not provide sufficient information"), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should fail with NOT_ENOUGH_INFO reporting a null model when the chart of account is null")
    void loadCoa_null() {
        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(null));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains("can not be null"), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should look the ledger account up with the ledger resolved by name when the account id is null")
    void loadLedgerAccountBO_uses_resolved_ledger() {
        // Given
        Ledger storedLedger = new Ledger();
        storedLedger.setId(LEDGER_ID);
        LedgerAccount storedAccount = new LedgerAccount();
        storedAccount.setId(ACCOUNT_ID);
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.of(storedLedger));
        when(ledgerAccountRepository.findOptionalByLedgerAndName(storedLedger, ACCOUNT_NAME)).thenReturn(Optional.of(storedAccount));

        // When
        LedgerAccount result = service.loadLedgerAccountBO(accountBO(null, ACCOUNT_NAME, ledgerBO(null, LEDGER_NAME)));

        // Then
        assertSame(storedAccount, result);
        verify(ledgerAccountRepository).findOptionalByLedgerAndName(storedLedger, ACCOUNT_NAME);
    }

    @Test
    @DisplayName("should resolve the ledger account by id without consulting the ledger repository when the id is present")
    void loadLedgerAccountBO_id_wins_over_ledger_and_name() {
        // Given
        LedgerAccount storedAccount = new LedgerAccount();
        storedAccount.setId(ACCOUNT_ID);
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(storedAccount));

        // When
        LedgerAccount result = service.loadLedgerAccountBO(accountBO(ACCOUNT_ID, ACCOUNT_NAME, ledgerBO(LEDGER_ID, LEDGER_NAME)));

        // Then
        assertSame(storedAccount, result);
        verifyNoInteractions(ledgerRepository);
    }

    @Test
    @DisplayName("should fail with NOT_ENOUGH_INFO when the ledger account has a name but neither id nor ledger")
    void loadLedgerAccountBO_name_only() {
        // Given
        LedgerAccountBO accountBO = accountBO(null, ACCOUNT_NAME, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(accountBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains("does not provide sufficient information"), exception.getDevMsg()));
        verifyNoInteractions(ledgerAccountRepository, ledgerRepository);
    }

    @Test
    @DisplayName("should fail with LEDGER_ACCOUNT_NOT_FOUND naming the id when no ledger account has that id")
    void loadLedgerAccountBO_by_id_not_found() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());
        LedgerAccountBO accountBO = accountBO(ACCOUNT_ID, ACCOUNT_NAME, ledgerBO(LEDGER_ID, LEDGER_NAME));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(accountBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(ACCOUNT_ID), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should fail with LEDGER_ACCOUNT_NOT_FOUND naming the account name when the ledger holds no such account")
    void loadLedgerAccountBO_by_name_not_found() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(new Ledger()));
        when(ledgerAccountRepository.findOptionalByLedgerAndName(any(), anyString())).thenReturn(Optional.empty());
        LedgerAccountBO accountBO = accountBO(null, ACCOUNT_NAME, ledgerBO(LEDGER_ID, null));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(accountBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(ACCOUNT_NAME), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should fail with LEDGER_NOT_FOUND naming the id when no ledger has that id")
    void loadLedger_by_id_not_found() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        LedgerBO ledgerBO = ledgerBO(LEDGER_ID, LEDGER_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledgerBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(LEDGER_ID), exception.getDevMsg()));
        verify(ledgerRepository, never()).findOptionalByName(anyString());
    }

    @Test
    @DisplayName("should fail with LEDGER_NOT_FOUND naming the name when no ledger has that name")
    void loadLedger_by_name_not_found() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.empty());
        LedgerBO ledgerBO = ledgerBO(null, LEDGER_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledgerBO));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains(LEDGER_NAME), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should return the stored ledger when it is resolved by id")
    void loadLedger_by_id() {
        // Given
        Ledger stored = new Ledger();
        stored.setId(LEDGER_ID);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(stored));

        // When
        Ledger result = service.loadLedger(ledgerBO(LEDGER_ID, LEDGER_NAME));

        // Then
        assertSame(stored, result);
    }

    @Test
    @DisplayName("should fail with NOT_ENOUGH_INFO reporting both null fields when the ledger entity has neither id nor name")
    void loadLedger_entity_without_identifier() {
        // Given
        Ledger ledger = new Ledger();

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains("Both id and name fields are NULL!"), exception.getDevMsg()));
    }

    @Test
    @DisplayName("should fail with NOT_ENOUGH_INFO reporting a null model when the ledger entity is null")
    void loadLedger_entity_null() {
        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger((Ledger) null));

        // Then
        assertAll(() -> assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode()),
                  () -> assertTrue(exception.getDevMsg().contains("can not be null"), exception.getDevMsg()));
    }

    private ChartOfAccount coa(String id, String name) {
        return new ChartOfAccount(id, LocalDateTime.now(), "user", "short desc", "long desc", name);
    }

    private ChartOfAccountBO coaBO(String id, String name) {
        return new ChartOfAccountBO(name, id, LocalDateTime.now(), "user", "short desc", "long desc");
    }

    private LedgerAccountBO accountBO(String id, String name, LedgerBO ledger) {
        LedgerAccountBO account = new LedgerAccountBO();
        account.setId(id);
        account.setName(name);
        account.setLedger(ledger);
        return account;
    }

    private LedgerBO ledgerBO(String id, String name) {
        LedgerBO ledger = new LedgerBO();
        ledger.setId(id);
        ledger.setName(name);
        return ledger;
    }
}
