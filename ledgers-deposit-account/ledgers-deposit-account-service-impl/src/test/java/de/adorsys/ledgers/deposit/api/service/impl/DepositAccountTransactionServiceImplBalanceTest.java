/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.adorsys.ledgers.deposit.api.domain.AccountReferenceBO;
import de.adorsys.ledgers.deposit.api.domain.AmountBO;
import de.adorsys.ledgers.deposit.api.domain.BalanceBO;
import de.adorsys.ledgers.deposit.api.domain.BalanceTypeBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountDetailsBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentTargetBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentTypeBO;
import de.adorsys.ledgers.deposit.api.service.CurrencyExchangeRatesService;
import de.adorsys.ledgers.deposit.api.service.DepositAccountConfigService;
import de.adorsys.ledgers.deposit.api.service.DepositAccountService;
import de.adorsys.ledgers.deposit.api.service.mappers.PaymentMapper;
import de.adorsys.ledgers.deposit.api.service.mappers.PostingMapper;
import de.adorsys.ledgers.deposit.api.service.mappers.SerializeService;
import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
import de.adorsys.ledgers.postings.api.domain.PostingBO;
import de.adorsys.ledgers.postings.api.service.LedgerService;
import de.adorsys.ledgers.postings.api.service.PostingService;
import de.adorsys.ledgers.util.exception.DepositErrorCode;
import de.adorsys.ledgers.util.exception.DepositModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepositAccountTransactionServiceImplBalanceTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final String DEBTOR_IBAN = "DE11111111111111111111";
    private static final String CREDITOR_IBAN = "DE22222222222222222222";
    private static final String ACCOUNT_ID = "account-id";
    private static final String PAYMENT_ID = "payment-id";

    @InjectMocks
    private DepositAccountTransactionServiceImpl transactionService;

    @Mock
    private DepositAccountService depositAccountService;
    @Mock
    private DepositAccountConfigService depositAccountConfigService;
    @Mock
    private LedgerService ledgerService;
    @Mock
    private PostingService postingService;
    @Mock
    private SerializeService serializeService;
    @Mock
    private PaymentMapper paymentMapper;
    @Mock
    private PostingMapper postingMapper;
    @Mock
    private ObjectMapper objectMapper;
    @Mock
    private CurrencyExchangeRatesService exchangeRatesService;

    @Test
    @DisplayName("should book the payment without a balance on the credit line when the creditor account is unknown to the ledgers")
    void shouldBookPaymentWithoutBalanceOnCreditLineWhenCreditorAccountIsUnknown() {
        PaymentBO payment = payment();
        when(depositAccountConfigService.getLedger()).thenReturn("mockbank");
        when(ledgerService.findLedgerByName("mockbank")).thenReturn(Optional.of(new LedgerBO("mockbank", "ledger-id", null, null, null, null, null)));
        when(postingMapper.buildPosting(any(), anyString(), any(), any(), anyString())).thenReturn(new PostingBO());
        when(exchangeRatesService.getExchangeRates(EUR, EUR, EUR)).thenReturn(Collections.emptyList());
        when(exchangeRatesService.applyRate(BigDecimal.TEN, null)).thenReturn(BigDecimal.TEN);
        when(depositAccountService.getOptionalAccountByIbanAndCurrency(anyString(), eq(EUR))).thenReturn(Optional.of(account()));
        when(ledgerService.findLedgerAccountById("linked")).thenReturn(new LedgerAccountBO());
        when(depositAccountService.getAccountDetailsById(eq(ACCOUNT_ID), any(LocalDateTime.class), anyBoolean()))
                .thenReturn(new DepositAccountDetailsBO(account(), List.of(balance(BigDecimal.valueOf(100)))));
        when(depositAccountService.getAccountDetailsByIbanAndCurrency(eq(CREDITOR_IBAN), eq(EUR), any(LocalDateTime.class), anyBoolean()))
                .thenThrow(DepositModuleException.builder().errorCode(DepositErrorCode.DEPOSIT_ACCOUNT_NOT_FOUND).devMsg("not found").build());

        transactionService.bookPayment(payment, LocalDateTime.now(), "TEST");

        ArgumentCaptor<BalanceBO> balances = ArgumentCaptor.forClass(BalanceBO.class);
        verify(paymentMapper, org.mockito.Mockito.times(2))
                .toPaymentTargetDetails(anyString(), any(PaymentTargetBO.class), any(LocalDate.class), any(), balances.capture());

        BalanceBO debitLineBalance = balances.getAllValues().get(0);
        assertEquals(BigDecimal.valueOf(90), debitLineBalance.getAmount().getAmount());
        assertNull(balances.getAllValues().get(1));
        verify(postingService).newPosting(any(PostingBO.class));
    }

    private BalanceBO balance(BigDecimal amount) {
        BalanceBO balance = new BalanceBO();
        balance.setBalanceType(BalanceTypeBO.INTERIM_AVAILABLE);
        balance.setAmount(new AmountBO(EUR, amount));
        return balance;
    }

    private DepositAccountBO account() {
        DepositAccountBO account = new DepositAccountBO();
        account.setId(ACCOUNT_ID);
        account.setIban(DEBTOR_IBAN);
        account.setCurrency(EUR);
        account.setLinkedAccounts("linked");
        return account;
    }

    private PaymentBO payment() {
        PaymentBO payment = new PaymentBO();
        payment.setPaymentId(PAYMENT_ID);
        payment.setAccountId(ACCOUNT_ID);
        payment.setPaymentType(PaymentTypeBO.SINGLE);
        payment.setPaymentProduct("sepa-credit-transfers");
        payment.setDebtorAccount(reference(DEBTOR_IBAN));
        PaymentTargetBO target = new PaymentTargetBO();
        target.setInstructedAmount(new AmountBO(EUR, BigDecimal.TEN));
        target.setCreditorAccount(reference(CREDITOR_IBAN));
        target.setPayment(payment);
        payment.setTargets(List.of(target));
        return payment;
    }

    private AccountReferenceBO reference(String iban) {
        AccountReferenceBO reference = new AccountReferenceBO();
        reference.setIban(iban);
        reference.setCurrency(EUR);
        return reference;
    }
}
