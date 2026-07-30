/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.service.domain.ASPSPConfigData;
import de.adorsys.ledgers.deposit.api.service.domain.ASPSPConfigSource;
import de.adorsys.ledgers.deposit.api.service.domain.LedgerAccountModel;
import de.adorsys.ledgers.postings.api.domain.AccountCategoryBO;
import de.adorsys.ledgers.postings.api.domain.BalanceSideBO;
import de.adorsys.ledgers.postings.api.domain.ChartOfAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
import de.adorsys.ledgers.postings.api.service.ChartOfAccountService;
import de.adorsys.ledgers.postings.api.service.LedgerService;
import de.adorsys.ledgers.util.exception.PostingErrorCode;
import de.adorsys.ledgers.util.exception.PostingModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class DepositAccountInitServiceImplTest {
    private static final String LEDGER_NAME = "ledger";
    private static final String COA_FILE = "coa.yml";
    private static final String ACCOUNT_NAME = "1001";
    private static final String PARENT_NAME = "1000";

    @Mock
    private ChartOfAccountService coaService;
    @Mock
    private LedgerService ledgerService;
    @Mock
    private ASPSPConfigSource configSource;

    @InjectMocks
    private DepositAccountInitServiceImpl service;

    @Test
    @DisplayName("should reuse existing ledger and chart of accounts when both already exist")
    void shouldReuseExistingLedgerAndCoaWhenBothExist() {
        LedgerBO existingLedger = new LedgerBO(LEDGER_NAME, new ChartOfAccountBO(LEDGER_NAME));
        mockConfigSource(Collections.emptyList(), Collections.emptyList());
        when(coaService.findChartOfAccountsByName(LEDGER_NAME)).thenReturn(Optional.of(new ChartOfAccountBO(LEDGER_NAME)));
        when(ledgerService.findLedgerByName(LEDGER_NAME)).thenReturn(Optional.of(existingLedger));

        service.initConfigData();

        verify(coaService, never()).newChartOfAccount(any());
        verify(ledgerService, never()).newLedger(any());
    }

    @Test
    @DisplayName("should create chart of accounts and ledger named after the configured ledger when neither exists")
    void shouldCreateCoaAndLedgerWhenNoneExist() {
        mockConfigSource(Collections.emptyList(), Collections.emptyList());
        when(coaService.findChartOfAccountsByName(LEDGER_NAME)).thenReturn(Optional.empty());
        ChartOfAccountBO createdCoa = new ChartOfAccountBO(LEDGER_NAME);
        when(coaService.newChartOfAccount(any())).thenReturn(createdCoa);
        when(ledgerService.findLedgerByName(LEDGER_NAME)).thenReturn(Optional.empty());
        when(ledgerService.newLedger(any())).thenAnswer(i -> i.getArgument(0));

        service.initConfigData();

        ArgumentCaptor<ChartOfAccountBO> coaCaptor = ArgumentCaptor.forClass(ChartOfAccountBO.class);
        verify(coaService).newChartOfAccount(coaCaptor.capture());
        assertEquals(LEDGER_NAME, coaCaptor.getValue().getName());

        ArgumentCaptor<LedgerBO> ledgerCaptor = ArgumentCaptor.forClass(LedgerBO.class);
        verify(ledgerService).newLedger(ledgerCaptor.capture());
        assertEquals(LEDGER_NAME, ledgerCaptor.getValue().getName());
        assertSame(createdCoa, ledgerCaptor.getValue().getCoa());
    }

    @Test
    @DisplayName("should not create a ledger account when it already exists in the ledger")
    void shouldNotCreateLedgerAccountWhenItAlreadyExists() {
        mockConfigSource(List.of(model(ACCOUNT_NAME, null, BalanceSideBO.Dr, AccountCategoryBO.AS)), Collections.emptyList());
        mockExistingLedger();
        when(ledgerService.findLedgerAccount(any(), eq(ACCOUNT_NAME))).thenReturn(new LedgerAccountBO());

        service.initConfigData();

        verify(ledgerService, never()).newLedgerAccount(any(), anyString());
    }

    @Test
    @DisplayName("should create a parentless ledger account with values from the model when the account is missing")
    void shouldCreateParentlessLedgerAccountFromModelWhenMissing() {
        LedgerAccountModel model = model(ACCOUNT_NAME, null, BalanceSideBO.Cr, AccountCategoryBO.LI);
        model.setShortDesc("short description");
        mockConfigSource(List.of(model), Collections.emptyList());
        LedgerBO ledger = mockExistingLedger();
        when(ledgerService.findLedgerAccount(any(), eq(ACCOUNT_NAME)))
                .thenThrow(PostingModuleException.builder().errorCode(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND).devMsg("not found").build());

        service.initConfigData();

        LedgerAccountBO created = captureCreatedAccount();
        assertEquals(ACCOUNT_NAME, created.getName());
        assertEquals("short description", created.getShortDesc());
        assertNull(created.getParent());
        assertEquals(BalanceSideBO.Cr, created.getBalanceSide());
        assertEquals(AccountCategoryBO.LI, created.getCategory());
        assertSame(ledger, created.getLedger());
        assertSame(ledger.getCoa(), created.getCoa());
        assertNotNull(created.getId());
    }

    @Test
    @DisplayName("should inherit balance side and category from the parent when the model does not define them")
    void shouldInheritBalanceSideAndCategoryFromParentWhenModelHasNone() {
        mockConfigSource(List.of(model(ACCOUNT_NAME, PARENT_NAME, null, null)), Collections.emptyList());
        LedgerBO ledger = mockExistingLedger();
        LedgerAccountBO parent = new LedgerAccountBO(PARENT_NAME, ledger);
        parent.setBalanceSide(BalanceSideBO.Dr);
        parent.setCategory(AccountCategoryBO.EX);
        when(ledgerService.findLedgerAccount(any(), eq(ACCOUNT_NAME)))
                .thenThrow(PostingModuleException.builder().errorCode(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND).devMsg("not found").build());
        when(ledgerService.findLedgerAccount(any(), eq(PARENT_NAME))).thenReturn(parent);

        service.initConfigData();

        LedgerAccountBO created = captureCreatedAccount();
        assertSame(parent, created.getParent());
        assertEquals(BalanceSideBO.Dr, created.getBalanceSide());
        assertEquals(AccountCategoryBO.EX, created.getCategory());
    }

    @Test
    @DisplayName("should also create ledger accounts declared as chart of accounts extensions")
    void shouldCreateLedgerAccountsFromCoaExtensions() {
        LedgerAccountModel extension = model("9999", null, BalanceSideBO.Dr, AccountCategoryBO.AS);
        mockConfigSource(Collections.emptyList(), List.of(extension));
        mockExistingLedger();
        when(ledgerService.findLedgerAccount(any(), eq("9999")))
                .thenThrow(PostingModuleException.builder().errorCode(PostingErrorCode.LEDGER_ACCOUNT_NOT_FOUND).devMsg("not found").build());

        service.initConfigData();

        assertEquals("9999", captureCreatedAccount().getName());
    }

    private LedgerAccountBO captureCreatedAccount() {
        ArgumentCaptor<LedgerAccountBO> captor = ArgumentCaptor.forClass(LedgerAccountBO.class);
        verify(ledgerService).newLedgerAccount(captor.capture(), eq("System"));
        return captor.getValue();
    }

    private LedgerBO mockExistingLedger() {
        LedgerBO ledger = new LedgerBO(LEDGER_NAME, new ChartOfAccountBO(LEDGER_NAME));
        lenient().when(coaService.findChartOfAccountsByName(LEDGER_NAME)).thenReturn(Optional.of(ledger.getCoa()));
        when(ledgerService.findLedgerByName(LEDGER_NAME)).thenReturn(Optional.of(ledger));
        return ledger;
    }

    private void mockConfigSource(List<LedgerAccountModel> coa, List<LedgerAccountModel> extensions) {
        ASPSPConfigData configData = new ASPSPConfigData();
        configData.setLedger(LEDGER_NAME);
        configData.setCoaFile(COA_FILE);
        configData.setCoaExtensions(extensions);
        when(configSource.aspspConfigData()).thenReturn(configData);
        when(configSource.chartOfAccount(COA_FILE)).thenReturn(coa);
    }

    private LedgerAccountModel model(String name, String parent, BalanceSideBO balanceSide, AccountCategoryBO category) {
        LedgerAccountModel model = new LedgerAccountModel();
        model.setName(name);
        model.setParent(parent);
        model.setBalanceSide(balanceSide);
        model.setCategory(category);
        return model;
    }
}
