/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.mappers;

import de.adorsys.ledgers.deposit.api.domain.AccountReferenceBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountBO;
import de.adorsys.ledgers.deposit.db.domain.AccountReference;
import de.adorsys.ledgers.deposit.db.domain.AccountType;
import de.adorsys.ledgers.deposit.db.domain.AccountUsage;
import de.adorsys.ledgers.deposit.db.domain.DepositAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Currency;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DepositAccountMapperBranchTest {
    private static final Currency EUR = Currency.getInstance("EUR");

    private final DepositAccountMapper mapper = new DepositAccountMapperImpl();

    @Test
    @DisplayName("should map nothing when the source object is null")
    void shouldMapNothingWhenSourceIsNull() {
        assertNull(mapper.toDepositAccountBO(null));
        assertNull(mapper.toDepositAccount(null));
        assertNull(mapper.toAccountReferenceBO(null));
        assertNull(mapper.toAccountReference(null));
        assertNull(mapper.toDepositAccountListBO(null));
    }

    @Test
    @DisplayName("should map an empty list when no accounts are given")
    void shouldMapEmptyListWhenNoAccountsGiven() {
        assertTrue(mapper.toDepositAccountListBO(List.of()).isEmpty());
    }

    @Test
    @DisplayName("should map every account of the list when several accounts are given")
    void shouldMapEveryAccountWhenSeveralAccountsGiven() {
        DepositAccount first = account("id1", "iban1");
        DepositAccount second = account("id2", "iban2");

        List<DepositAccountBO> result = mapper.toDepositAccountListBO(List.of(first, second));

        assertEquals(2, result.size());
        assertEquals("id1", result.get(0).getId());
        assertEquals("iban1", result.get(0).getIban());
        assertEquals("id2", result.get(1).getId());
        assertEquals("iban2", result.get(1).getIban());
    }

    @Test
    @DisplayName("should take iban, currency and msisdn from the account when mapping it to an account reference")
    void shouldTakeIbanCurrencyAndMsisdnWhenMappingAccountToReference() {
        AccountReferenceBO result = mapper.toAccountReferenceBO(account("id", "iban"));

        assertEquals("iban", result.getIban());
        assertEquals(EUR, result.getCurrency());
        assertEquals("msisdn", result.getMsisdn());
    }

    @Test
    @DisplayName("should keep the currency as its ISO code when mapping an account reference to the persistence model")
    void shouldKeepCurrencyAsIsoCodeWhenMappingReferenceToPersistenceModel() {
        AccountReferenceBO reference = new AccountReferenceBO();
        reference.setIban("iban");
        reference.setBban("bban");
        reference.setCurrency(EUR);

        AccountReference result = mapper.toAccountReference(reference);

        assertEquals("iban", result.getIban());
        assertEquals("bban", result.getBban());
        assertEquals("EUR", result.getCurrency());
    }

    @Test
    @DisplayName("should leave the currency unset when the account has no currency")
    void shouldLeaveCurrencyUnsetWhenAccountHasNoCurrency() {
        DepositAccount source = account("id", "iban");
        source.setCurrency(null);

        DepositAccountBO result = mapper.toDepositAccountBO(source);

        assertNull(result.getCurrency());
        assertEquals("iban", result.getIban());
    }

    private DepositAccount account(String id, String iban) {
        return new DepositAccount(id, iban, "msisdn", "EUR", "name", "displayName", "product", null,
                                  AccountType.CASH, "bic", "linked", AccountUsage.PRIV, "details",
                                  false, false, LocalDateTime.now(), BigDecimal.ZERO);
    }
}
