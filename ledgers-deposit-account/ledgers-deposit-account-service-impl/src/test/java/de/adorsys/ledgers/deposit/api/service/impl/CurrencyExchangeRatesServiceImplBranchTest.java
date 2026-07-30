/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.domain.ExchangeRateBO;
import de.adorsys.ledgers.util.exception.DepositErrorCode;
import de.adorsys.ledgers.util.exception.DepositModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CurrencyExchangeRatesServiceImplBranchTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency CHF = Currency.getInstance("CHF");
    private static final Currency UAH = Currency.getInstance("UAH");

    private final CurrencyExchangeRatesServiceImpl service = new CurrencyExchangeRatesServiceImpl(null, null);

    private void givenRates(Map<Currency, String> rates) {
        ReflectionTestUtils.setField(service, "rates", rates);
    }

    @Test
    @DisplayName("should return a rate for the debtor conversion when the debtor currency differs from the instructed amount currency")
    void shouldReturnRateForDebtorConversionWhenDebtorCurrencyDiffers() {
        givenRates(Map.of(USD, "1.1", CHF, "1.05"));

        List<ExchangeRateBO> result = service.getExchangeRates(USD, EUR, EUR);

        assertEquals(1, result.size());
        ExchangeRateBO rate = result.get(0);
        assertEquals(EUR, rate.getCurrencyFrom());
        assertEquals("1", rate.getRateFrom());
        assertEquals(USD, rate.getCurrencyTo());
        assertEquals("1.1", rate.getRateTo());
    }

    @Test
    @DisplayName("should return no exchange rates when both currencies are quoted at the same rate")
    void shouldReturnNoExchangeRatesWhenBothCurrenciesShareTheSameRate() {
        givenRates(Map.of(USD, "2", CHF, "2"));

        List<ExchangeRateBO> result = service.getExchangeRates(USD, CHF, USD);

        assertEquals(Collections.emptyList(), result);
    }

    @Test
    @DisplayName("should throw DepositModuleException with CURRENCY_NOT_SUPPORTED when applying a rate of an unquoted currency")
    void shouldThrowWhenApplyingRateOfUnquotedCurrency() {
        givenRates(Map.of(USD, "1.1"));

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.applyRate(UAH, EUR, BigDecimal.TEN));

        assertEquals(DepositErrorCode.CURRENCY_NOT_SUPPORTED, exception.getErrorCode());
        assertEquals("Exchange rate for currency: UAH not found", exception.getDevMsg());
    }

    @Test
    @DisplayName("should leave the amount unchanged when no exchange rate is given")
    void shouldLeaveAmountUnchangedWhenNoRateGiven() {
        assertEquals(BigDecimal.TEN, service.applyRate(BigDecimal.TEN, null));
    }

    @Test
    @DisplayName("should convert the amount through both quotes when a rate is given")
    void shouldConvertAmountThroughBothQuotesWhenRateGiven() {
        ExchangeRateBO rate = new ExchangeRateBO(EUR, "2", USD, "3", null, "contract");

        BigDecimal result = service.applyRate(BigDecimal.TEN, rate);

        assertEquals(0, BigDecimal.valueOf(15).compareTo(result));
    }
}
