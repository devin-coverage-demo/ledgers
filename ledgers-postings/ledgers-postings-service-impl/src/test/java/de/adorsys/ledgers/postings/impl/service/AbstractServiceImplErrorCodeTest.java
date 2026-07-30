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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Complements {@link AbstractServiceImplTest}: that test only asserts the exception type,
 * these tests pin the error code carried by the exception and the lookup strategy used.
 */
@ExtendWith(MockitoExtension.class)
class AbstractServiceImplErrorCodeTest {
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

    @Test
    void should_fail_with_NOT_ENOUGH_INFO_when_chart_of_account_is_null() {
        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(null));

        // Then
        assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        assertEquals("Model object can not be null", exception.getDevMsg());
    }

    @Test
    void should_fail_with_NOT_ENOUGH_INFO_when_chart_of_account_has_neither_id_nor_name() {
        // Given
        ChartOfAccountBO coa = coaBO(null, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coa));

        // Then
        assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
    }

    @Test
    void should_fail_with_CHART_OF_ACCOUNT_NOT_FOUND_naming_the_id_when_no_coa_has_that_id() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());
        ChartOfAccountBO coa = coaBO(COA_ID, COA_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coa));

        // Then
        assertSame(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Chart of Account with id: coaId not found!", exception.getDevMsg());
    }

    @Test
    void should_fail_with_CHART_OF_ACCOUNT_NOT_FOUND_naming_the_name_when_no_coa_has_that_name() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.empty());
        ChartOfAccountBO coa = coaBO(null, COA_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadCoa(coa));

        // Then
        assertSame(PostingErrorCode.CHART_OF_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Chart of Account with name: coaName not found!", exception.getDevMsg());
    }

    @Test
    void should_resolve_coa_by_id_only_when_both_id_and_name_are_given() {
        // Given
        ChartOfAccount expected = new ChartOfAccount();
        expected.setId(COA_ID);
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.of(expected));

        // When
        ChartOfAccount result = service.loadCoa(coaBO(COA_ID, COA_NAME));

        // Then
        assertSame(expected, result);
        verify(chartOfAccountRepo, never()).findOptionalByName(anyString());
    }

    @Test
    void should_fail_with_LEDGER_ACCOUNT_NOT_FOUND_naming_the_id_when_no_account_has_that_id() {
        // Given
        when(ledgerAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.empty());
        LedgerAccountBO account = accountBO(ACCOUNT_ID, ACCOUNT_NAME, ledgerBO(LEDGER_ID, LEDGER_NAME));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(account));

        // Then
        assertSame(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger Account with id: accountId not found!", exception.getDevMsg());
    }

    @Test
    void should_fail_with_NOT_ENOUGH_INFO_when_ledger_account_has_a_name_but_no_ledger() {
        // Given
        LedgerAccountBO account = accountBO(null, ACCOUNT_NAME, null);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(account));

        // Then
        assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
    }

    @Test
    void should_query_account_by_the_resolved_ledger_when_looking_up_by_ledger_name_and_account_name() {
        // Given
        Ledger resolvedLedger = new Ledger();
        resolvedLedger.setId(LEDGER_ID);
        resolvedLedger.setName(LEDGER_NAME);
        LedgerAccount expected = new LedgerAccount();
        expected.setId(ACCOUNT_ID);
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.of(resolvedLedger));
        when(ledgerAccountRepository.findOptionalByLedgerAndName(any(), eq(ACCOUNT_NAME))).thenReturn(Optional.of(expected));

        // When
        LedgerAccount result = service.loadLedgerAccountBO(accountBO(null, ACCOUNT_NAME, ledgerBO(null, LEDGER_NAME)));

        // Then
        assertSame(expected, result);
        ArgumentCaptor<Ledger> captor = ArgumentCaptor.forClass(Ledger.class);
        verify(ledgerAccountRepository).findOptionalByLedgerAndName(captor.capture(), eq(ACCOUNT_NAME));
        assertSame(resolvedLedger, captor.getValue());
    }

    @Test
    void should_fail_with_LEDGER_ACCOUNT_NOT_FOUND_naming_the_account_name_when_ledger_holds_no_such_account() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(new Ledger()));
        when(ledgerAccountRepository.findOptionalByLedgerAndName(any(), eq(ACCOUNT_NAME))).thenReturn(Optional.empty());
        LedgerAccountBO account = accountBO(null, ACCOUNT_NAME, ledgerBO(LEDGER_ID, null));

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedgerAccountBO(account));

        // Then
        assertSame(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger Account with Ledger name : accountName not found!", exception.getDevMsg());
    }

    @Test
    void should_resolve_ledger_by_id_only_when_both_id_and_name_are_given() {
        // Given
        Ledger expected = new Ledger();
        expected.setId(LEDGER_ID);
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.of(expected));

        // When
        Ledger result = service.loadLedger(ledgerBO(LEDGER_ID, LEDGER_NAME));

        // Then
        assertSame(expected, result);
        verify(ledgerRepository, never()).findOptionalByName(anyString());
    }

    @Test
    void should_fail_with_LEDGER_NOT_FOUND_naming_the_id_when_no_ledger_has_that_id() {
        // Given
        when(ledgerRepository.findById(LEDGER_ID)).thenReturn(Optional.empty());
        LedgerBO ledger = ledgerBO(LEDGER_ID, LEDGER_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertSame(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger with id: ledgerId not found!", exception.getDevMsg());
    }

    @Test
    void should_fail_with_LEDGER_NOT_FOUND_naming_the_name_when_no_ledger_has_that_name() {
        // Given
        when(ledgerRepository.findOptionalByName(LEDGER_NAME)).thenReturn(Optional.empty());
        Ledger ledger = new Ledger();
        ledger.setName(LEDGER_NAME);

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertSame(PostingErrorCode.LEDGER_NOT_FOUND, exception.getErrorCode());
        assertEquals("Ledger with Ledger name : ledgerName not found!", exception.getDevMsg());
    }

    @Test
    void should_fail_with_NOT_ENOUGH_INFO_when_ledger_has_neither_id_nor_name() {
        // Given
        Ledger ledger = new Ledger();

        // When
        PostingModuleException exception = assertThrows(PostingModuleException.class, () -> service.loadLedger(ledger));

        // Then
        assertSame(PostingErrorCode.NOT_ENOUGH_INFO, exception.getErrorCode());
        assertEquals("Model Object does not provide sufficient information for loading original instance. Both id and name fields are NULL!",
                     exception.getDevMsg());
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
