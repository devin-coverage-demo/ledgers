/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.service.domain.ASPSPConfigData;
import de.adorsys.ledgers.deposit.api.service.domain.ClearingAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DepositAccountConfigServiceImplTest {
    private static final String LEDGER = "ledger";
    private static final String DEPOSIT_PARENT_ACCOUNT = "2001";
    private static final String CASH_ACCOUNT = "1101";
    private static final String SEPA_CLEARING_ACCOUNT = "3001";
    private static final String OTHERS_CLEARING_ACCOUNT = "3999";

    @Test
    @DisplayName("should expose the configured ledger, deposit parent account and cash account")
    void shouldExposeConfiguredAccountsAndLedger() {
        DepositAccountConfigServiceImpl service = new DepositAccountConfigServiceImpl(configData(List.of(clearingAccount("sepa-credit-transfers", SEPA_CLEARING_ACCOUNT))));

        assertEquals(LEDGER, service.getLedger());
        assertEquals(DEPOSIT_PARENT_ACCOUNT, service.getDepositParentAccount());
        assertEquals(CASH_ACCOUNT, service.getCashAccount());
    }

    @Test
    @DisplayName("should resolve the clearing account of the payment product when it is configured")
    void shouldResolveClearingAccountWhenPaymentProductConfigured() {
        DepositAccountConfigServiceImpl service = new DepositAccountConfigServiceImpl(configData(List.of(
                clearingAccount("others", OTHERS_CLEARING_ACCOUNT),
                clearingAccount("sepa-credit-transfers", SEPA_CLEARING_ACCOUNT))));

        assertEquals(SEPA_CLEARING_ACCOUNT, service.getClearingAccount("sepa-credit-transfers"));
    }

    @Test
    @DisplayName("should match the payment product ignoring case when resolving the clearing account")
    void shouldMatchPaymentProductIgnoringCase() {
        DepositAccountConfigServiceImpl service = new DepositAccountConfigServiceImpl(configData(List.of(clearingAccount("sepa-credit-transfers", SEPA_CLEARING_ACCOUNT))));

        assertEquals(SEPA_CLEARING_ACCOUNT, service.getClearingAccount("SEPA-Credit-Transfers"));
    }

    @Test
    @DisplayName("should fall back to the others clearing account when the payment product is unknown")
    void shouldFallBackToOthersClearingAccountWhenPaymentProductUnknown() {
        DepositAccountConfigServiceImpl service = new DepositAccountConfigServiceImpl(configData(List.of(
                clearingAccount("others", OTHERS_CLEARING_ACCOUNT),
                clearingAccount("sepa-credit-transfers", SEPA_CLEARING_ACCOUNT))));

        assertEquals(OTHERS_CLEARING_ACCOUNT, service.getClearingAccount("instant-sepa-credit-transfers"));
    }

    @Test
    @DisplayName("should throw StackOverflowError when neither the payment product nor others clearing account is configured")
    void shouldFailWhenNeitherPaymentProductNorOthersConfigured() {
        DepositAccountConfigServiceImpl service = new DepositAccountConfigServiceImpl(configData(Collections.emptyList()));

        assertThrows(StackOverflowError.class, () -> service.getClearingAccount("instant-sepa-credit-transfers"));
    }

    @Test
    @DisplayName("should return null for unset configuration values")
    void shouldReturnNullForUnsetConfigurationValues() {
        DepositAccountConfigServiceImpl service = new DepositAccountConfigServiceImpl(new ASPSPConfigData());

        assertNull(service.getLedger());
        assertNull(service.getCashAccount());
        assertNull(service.getDepositParentAccount());
    }

    private ASPSPConfigData configData(List<ClearingAccount> clearingAccounts) {
        ASPSPConfigData configData = new ASPSPConfigData();
        configData.setLedger(LEDGER);
        configData.setDepositParentAccount(DEPOSIT_PARENT_ACCOUNT);
        configData.setCashAccount(CASH_ACCOUNT);
        configData.setClearingAccounts(clearingAccounts);
        return configData;
    }

    private ClearingAccount clearingAccount(String paymentProduct, String accountNbr) {
        ClearingAccount account = new ClearingAccount();
        account.setPaymentProduct(paymentProduct);
        account.setAccountNbr(accountNbr);
        return account;
    }
}
