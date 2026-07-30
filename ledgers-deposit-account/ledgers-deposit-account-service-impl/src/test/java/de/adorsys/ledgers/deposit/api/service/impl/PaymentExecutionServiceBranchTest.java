/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.domain.AccountReferenceBO;
import de.adorsys.ledgers.deposit.api.domain.AmountBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountDetailsBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentTargetBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentTypeBO;
import de.adorsys.ledgers.deposit.api.domain.TransactionStatusBO;
import de.adorsys.ledgers.deposit.api.service.CurrencyExchangeRatesService;
import de.adorsys.ledgers.deposit.api.service.DepositAccountService;
import de.adorsys.ledgers.deposit.api.service.DepositAccountTransactionService;
import de.adorsys.ledgers.deposit.db.domain.AccountReference;
import de.adorsys.ledgers.deposit.db.domain.FrequencyCode;
import de.adorsys.ledgers.deposit.db.domain.Payment;
import de.adorsys.ledgers.deposit.db.domain.PaymentTarget;
import de.adorsys.ledgers.deposit.db.domain.PaymentType;
import de.adorsys.ledgers.deposit.db.domain.TransactionStatus;
import de.adorsys.ledgers.deposit.db.repository.PaymentRepository;
import de.adorsys.ledgers.util.exception.DepositErrorCode;
import de.adorsys.ledgers.util.exception.DepositModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentExecutionServiceBranchTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency USD = Currency.getInstance("USD");
    private static final String IBAN = "DE91100000000123456789";
    private static final String PAYMENT_ID = "payment-id";
    private static final String ACCOUNT_ID = "account-id";
    /* A Wednesday, safely in the future so it is never rolled to another business day. */
    private static final LocalDate FUTURE_BUSINESS_DAY = LocalDate.of(2030, 1, 2);

    @InjectMocks
    private PaymentExecutionService executionService;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private DepositAccountTransactionService txService;
    @Mock
    private DepositAccountService accountService;
    @Mock
    private CurrencyExchangeRatesService exchangeRatesService;

    @Test
    @DisplayName("should throw DepositModuleException with PAYMENT_PROCESSING_FAILURE when the payment has no targets to total up")
    void shouldThrowWhenPaymentHasNoTargets() {
        PaymentBO payment = paymentBO(Collections.emptyList());
        when(accountService.getAccountDetailsById(eq(ACCOUNT_ID), any(LocalDateTime.class), anyBoolean())).thenReturn(accountDetails(EUR));

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> executionService.calculateTotalPaymentAmount(payment));

        assertEquals(DepositErrorCode.PAYMENT_PROCESSING_FAILURE, exception.getErrorCode());
        assertEquals(String.format("Could not calculate total amount for payment: %s.", PAYMENT_ID), exception.getDevMsg());
    }

    @Test
    @DisplayName("should total up all targets in the debtor currency when the targets are instructed in another currency")
    void shouldTotalUpTargetsInDebtorCurrencyWhenTargetsUseAnotherCurrency() {
        PaymentBO payment = paymentBO(List.of(target(USD, BigDecimal.valueOf(10)), target(USD, BigDecimal.valueOf(5))));
        when(accountService.getAccountDetailsById(eq(ACCOUNT_ID), any(LocalDateTime.class), anyBoolean())).thenReturn(accountDetails(EUR));
        when(exchangeRatesService.applyRate(USD, EUR, BigDecimal.valueOf(10))).thenReturn(BigDecimal.valueOf(9));
        when(exchangeRatesService.applyRate(USD, EUR, BigDecimal.valueOf(5))).thenReturn(BigDecimal.valueOf(4));

        AmountBO result = executionService.calculateTotalPaymentAmount(payment);

        assertEquals(EUR, result.getCurrency());
        assertEquals(BigDecimal.valueOf(13), result.getAmount());
    }

    @Test
    @DisplayName("should schedule the payment at the requested execution time when one is given")
    void shouldScheduleAtRequestedExecutionTimeWhenGiven() {
        Payment payment = scheduledPayment(FUTURE_BUSINESS_DAY, LocalTime.of(10, 15));
        when(paymentRepository.save(payment)).thenReturn(payment);

        TransactionStatusBO status = executionService.schedulePayment(payment);

        assertEquals(TransactionStatusBO.ACSP, status);
        assertEquals(LocalDateTime.of(FUTURE_BUSINESS_DAY, LocalTime.of(10, 15)), payment.getNextScheduledExecution());
    }

    @Test
    @DisplayName("should schedule the payment at midnight when no execution time is requested")
    void shouldScheduleAtMidnightWhenNoExecutionTimeRequested() {
        Payment payment = scheduledPayment(FUTURE_BUSINESS_DAY, null);
        when(paymentRepository.save(payment)).thenReturn(payment);

        executionService.schedulePayment(payment);

        assertEquals(LocalDateTime.of(FUTURE_BUSINESS_DAY, LocalTime.MIN), payment.getNextScheduledExecution());
    }

    @Test
    @DisplayName("should schedule the payment for today when the requested execution date is already in the past")
    void shouldScheduleForTodayWhenRequestedExecutionDateIsInThePast() {
        Payment payment = scheduledPayment(LocalDate.now().minusYears(1), LocalTime.of(8, 0));
        when(paymentRepository.save(payment)).thenReturn(payment);

        executionService.schedulePayment(payment);

        assertEquals(TransactionStatus.ACSP, payment.getTransactionStatus());
        assertEquals(LocalTime.of(8, 0), payment.getNextScheduledExecution().toLocalTime());
        assertEquals(businessDayOnOrAfterToday(), payment.getNextScheduledExecution().toLocalDate());
    }

    @Test
    @DisplayName("should finalize the payment and stop scheduling it when the next execution would be after the end date")
    void shouldFinalizePaymentWhenNextExecutionIsAfterEndDate() {
        Payment payment = scheduledPayment(FUTURE_BUSINESS_DAY, null);
        payment.setEndDate(LocalDate.now().minusDays(1));
        payment.getTargets().forEach(t -> t.getCreditorAccount().setCurrency("EUR"));
        when(accountService.getOptionalAccountByIbanAndCurrency(IBAN, EUR)).thenReturn(Optional.of(depositAccountBO(EUR)));
        when(paymentRepository.save(payment)).thenReturn(payment);

        TransactionStatusBO status = executionService.schedulePayment(payment);

        assertEquals(TransactionStatusBO.ACCC, status);
        assertNull(payment.getNextScheduledExecution());
    }

    @Test
    @DisplayName("should schedule a never executed periodic payment on its start date when the start date is past the day of execution")
    void shouldSchedulePeriodicPaymentOnStartDateWhenStartDateIsPastDayOfExecution() {
        Payment payment = periodicPayment(LocalDate.of(2030, 1, 16), 5);
        when(paymentRepository.save(payment)).thenReturn(payment);

        executionService.schedulePayment(payment);

        assertEquals(LocalDate.of(2030, 1, 16), payment.getNextScheduledExecution().toLocalDate());
    }

    @Test
    @DisplayName("should schedule a never executed periodic payment on the day of execution when the start date precedes it")
    void shouldSchedulePeriodicPaymentOnDayOfExecutionWhenStartDatePrecedesIt() {
        Payment payment = periodicPayment(LocalDate.of(2030, 1, 1), 16);
        when(paymentRepository.save(payment)).thenReturn(payment);

        executionService.schedulePayment(payment);

        assertEquals(LocalDate.of(2030, 1, 16), payment.getNextScheduledExecution().toLocalDate());
    }

    private Payment periodicPayment(LocalDate startDate, int dayOfExecution) {
        Payment payment = scheduledPayment(null, null);
        payment.setPaymentType(PaymentType.PERIODIC);
        payment.setStartDate(startDate);
        payment.setDayOfExecution(dayOfExecution);
        payment.setFrequency(FrequencyCode.MONTHLY);
        return payment;
    }

    private LocalDate businessDayOnOrAfterToday() {
        LocalDate date = LocalDate.now();
        while (date.getDayOfWeek().getValue() > 5) {
            date = date.plusDays(1);
        }
        return date;
    }

    private Payment scheduledPayment(LocalDate requestedExecutionDate, LocalTime requestedExecutionTime) {
        Payment payment = new Payment();
        payment.setPaymentId(PAYMENT_ID);
        payment.setPaymentType(PaymentType.SINGLE);
        payment.setExecutionRule("following");
        payment.setTransactionStatus(TransactionStatus.RCVD);
        payment.setRequestedExecutionDate(requestedExecutionDate);
        payment.setRequestedExecutionTime(requestedExecutionTime);
        payment.setTargets(List.of(persistedTarget(payment)));
        return payment;
    }

    private PaymentTarget persistedTarget(Payment payment) {
        PaymentTarget target = new PaymentTarget();
        target.setPaymentId("target-id");
        target.setPayment(payment);
        AccountReference creditor = new AccountReference();
        creditor.setIban(IBAN);
        creditor.setCurrency("EUR");
        target.setCreditorAccount(creditor);
        return target;
    }

    private PaymentBO paymentBO(List<PaymentTargetBO> targets) {
        PaymentBO payment = new PaymentBO();
        payment.setPaymentId(PAYMENT_ID);
        payment.setAccountId(ACCOUNT_ID);
        payment.setPaymentType(PaymentTypeBO.SINGLE);
        payment.setTargets(targets);
        return payment;
    }

    private PaymentTargetBO target(Currency currency, BigDecimal amount) {
        PaymentTargetBO target = new PaymentTargetBO();
        target.setInstructedAmount(new AmountBO(currency, amount));
        AccountReferenceBO creditor = new AccountReferenceBO();
        creditor.setIban(IBAN);
        creditor.setCurrency(currency);
        target.setCreditorAccount(creditor);
        return target;
    }

    private DepositAccountDetailsBO accountDetails(Currency currency) {
        return new DepositAccountDetailsBO(depositAccountBO(currency), Collections.emptyList());
    }

    private DepositAccountBO depositAccountBO(Currency currency) {
        return DepositAccountBO.builder()
                       .id(ACCOUNT_ID)
                       .iban(IBAN)
                       .currency(currency)
                       .creditLimit(BigDecimal.ZERO)
                       .build();
    }
}
