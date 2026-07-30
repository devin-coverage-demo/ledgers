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

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Complements {@link AbstractServiceImplTest} by pinning down the error codes, the messages
 * and the lookup precedence of the loading helpers.
 */
@ExtendWith(MockitoExtension.class)
class AbstractServiceImplLookupTest {
    private static final String COA_ID = "coaId";
    private static final String COA_NAME = "coaName";
    private static final String ACCOUNT_ID = "accountId";
    private static final String ACCOUNT_NAME = "accountName";
    private static final String LEDGER_ID = "ledgerId";
    private static final String LEDGER_NAME = "ledgerName";

    @InjectMocks
    private AbstractServiceImpl service;

    @Mock
    private LedgerAccountRepository ledgerAccountRepository;
    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;
    @Mock
    private LedgerRepository ledgerRepository;

    @Captor
    private ArgumentCaptor<Ledger> ledgerCaptor;

    @Test
    @DisplayName("should report CHART_OF_ACCOUNT_NOT_FOUND naming the id when no chart of account has that id")
    void should_report_coa_not_found_with_id_when_coa_id_is_unknown() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());
        ChartOfAccountBO coa = coaBO(COA_ID, COA_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coa));

        // Then
        assertEquals(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Chart of Account with id: coaId not found!", exception.getDevMsg());
    }

    @Test
    @DisplayName("should report CHART_OF_ACCOUNT_NOT_FOUND naming the name when the id is absent and no chart of account has that name")
    void should_report_coa_not_found_with_name_when_only_name_is_given_and_unknown() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.empty());
        ChartOfAccountBO coa = coaBO(null, COA_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coa));

        // Then
        assertEquals(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Chart of Account with name: coaName not found!", exception.getDevMsg());
    }

    @Test
    @DisplayName("should report NOT_ENOUGH_INFO when the chart of account carries neither id nor name")
    void should_report_not_enough_info_when_coa_has_neither_id_nor_name() {
        // Given
        ChartOfAccountBO coa = coaBO(null, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coa));

        // Then
        assertEquals(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        verify(chartOfAccountRepo, never()).findOptionalByName(anyString());
    }

    @Test
    @DisplayName("should load the chart of account by id and not by name when both id and name are given")
    void should_load_coa_by_id_only_when_both_id_and_name_are_given() {
        // Given
        ChartOfAccount stored = new ChartOfAccount();
        stored.setId(COA_ID);
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.of(stored));

        // When
        ChartOfAccount result = service.loadCoa(coaBO(COA_ID, COA_NAME));

        // Then
        assertSame(stored, result);
        verify(chartOfAccountRepo, never()).findOptionalByName(anyString());
    }

    @Test
    @DisplayName("should report LEDGER_ACCOUNT_NOT_FOUND naming the id when no ledger account has that id")
    void should_report_ledger_account_not_found_when_account_id_is_unknown() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());
        LedgerAccountBO account = accountBO(ACCOUNT_ID, ACCOUNT_NAME, ledgerBO(LEDGER_ID, LEDGER_NAME));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(account));

        // Then
        assertEquals(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger Account with id: accountId not found!", exception.getDevMsg());
    }

    @Test
    @DisplayName("should report NOT_ENOUGH_INFO when the ledger account has neither an id nor a ledger")
    void should_report_not_enough_info_when_account_has_neither_id_nor_ledger() {
        // Given
        LedgerAccountBO account = accountBO(null, ACCOUNT_NAME, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(account));

        // Then
        assertEquals(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        verify(ledgerAccountRepository, never()).findOptionalByLedgerAndName(any(), anyString());
    }

    @Test
    @DisplayName("should look the account up with the ledger resolved from the repository when account id is absent")
    void should_use_resolved_ledger_for_account_lookup_when_account_id_is_absent() {
        // Given
        Ledger storedLedger = new Ledger();
        storedLedger.setId(LEDGER_ID);
        storedLedger.setName(LEDGER_NAME);
        LedgerAccount storedAccount = new LedgerAccount();
        storedAccount.setId(ACCOUNT_ID);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(storedLedger));
        when(ledgerAccountRepository.findOptionalByLedgerAndName(any(), anyString())).thenReturn(Optional.of(storedAccount));

        // When
        LedgerAccount result = service.loadLedgerAccountBO(accountBO(null, ACCOUNT_NAME, ledgerBO(LEDGER_ID, null)));

        // Then
        assertSame(storedAccount, result);
        verify(ledgerAccountRepository).findOptionalByLedgerAndName(ledgerCaptor.capture(), anyString());
        assertSame(storedLedger, ledgerCaptor.getValue());
    }

    @Test
    @DisplayName("should report LEDGER_ACCOUNT_NOT_FOUND naming the account name when the ledger exists but the account does not")
    void should_report_ledger_account_not_found_with_name_when_account_name_is_unknown_in_ledger() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.of(new Ledger()));
        when(ledgerAccountRepository.findOptionalByLedgerAndName(any(), anyString())).thenReturn(Optional.empty());
        LedgerAccountBO account = accountBO(null, ACCOUNT_NAME, ledgerBO(null, LEDGER_NAME));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(account));

        // Then
        assertEquals(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger Account with Ledger name : accountName not found!", exception.getDevMsg());
    }

    @Test
    @DisplayName("should report LEDGER_NOT_FOUND naming the id when no ledger has that id")
    void should_report_ledger_not_found_with_id_when_ledger_id_is_unknown() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        LedgerBO ledger = ledgerBO(LEDGER_ID, LEDGER_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertEquals(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger with id: ledgerId not found!", exception.getDevMsg());
        verify(ledgerRepository, never()).findOptionalByName(anyString());
    }

    @Test
    @DisplayName("should report LEDGER_NOT_FOUND naming the name when the id is absent and no ledger has that name")
    void should_report_ledger_not_found_with_name_when_ledger_name_is_unknown() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.empty());
        LedgerBO ledger = ledgerBO(null, LEDGER_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertEquals(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger with Ledger name : ledgerName not found!", exception.getDevMsg());
    }

    @Test
    @DisplayName("should report NOT_ENOUGH_INFO when the ledger carries neither id nor name")
    void should_report_not_enough_info_when_ledger_has_neither_id_nor_name() {
        // Given
        LedgerBO ledger = ledgerBO(null, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertEquals(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        assertEquals("Model Object does not provide sufficient information for loading original instance. Both id and name fields are NULL!", exception.getDevMsg());
    }

    @Test
    @DisplayName("should report NOT_ENOUGH_INFO stating that the model object is null when the chart of account is null")
    void should_report_null_model_object_when_coa_is_null() {
        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(null));

        // Then
        assertEquals(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        assertEquals("Model object can not be null", exception.getDevMsg());
    }

    private ChartOfAccountBO coaBO(String id, String name) {
        ChartOfAccountBO coa = new ChartOfAccountBO();
        coa.setId(id);
        coa.setName(name);
        return coa;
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
