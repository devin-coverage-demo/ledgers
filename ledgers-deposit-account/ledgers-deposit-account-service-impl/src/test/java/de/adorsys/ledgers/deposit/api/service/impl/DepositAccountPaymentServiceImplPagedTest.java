/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.domain.PaymentBO;
import de.adorsys.ledgers.deposit.api.domain.PaymentTypeBO;
import de.adorsys.ledgers.deposit.api.domain.TransactionStatusBO;
import de.adorsys.ledgers.deposit.api.service.mappers.PaymentMapper;
import de.adorsys.ledgers.deposit.db.domain.Payment;
import de.adorsys.ledgers.deposit.db.domain.PaymentType;
import de.adorsys.ledgers.deposit.db.domain.TransactionStatus;
import de.adorsys.ledgers.deposit.db.repository.PaymentRepository;
import de.adorsys.ledgers.deposit.db.repository.PaymentTargetRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepositAccountPaymentServiceImplPagedTest {
    private static final String PAYMENT_ID = "payment-id";
    private static final String TARGET_ID = "target-id";
    private static final String ACCOUNT_ID = "account-id";

    @InjectMocks
    private DepositAccountPaymentServiceImpl paymentService;
    @Mock
    private PaymentMapper paymentMapper;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentTargetRepository targetRepository;

    @Test
    @DisplayName("should map the persisted payments of a single type and status to business objects when reading a page")
    void shouldMapPersistedPaymentsWhenReadingPageOfSingleTypeAndStatus() {
        Payment payment = payment();
        when(paymentRepository.findAllByAccountIdInAndPaymentTypeAndTransactionStatus(
                Set.of(ACCOUNT_ID), PaymentType.SINGLE, TransactionStatus.ACSP, Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(payment)));
        when(paymentMapper.toPaymentBO(payment)).thenReturn(paymentBO());

        Page<PaymentBO> result = paymentService.getPaymentsByTypeStatusAndDebtorPaged(
                PaymentTypeBO.SINGLE, TransactionStatusBO.ACSP, Set.of(ACCOUNT_ID), Pageable.unpaged());

        assertEquals(1, result.getTotalElements());
        assertEquals(PAYMENT_ID, result.getContent().get(0).getPaymentId());
    }

    @Test
    @DisplayName("should translate all requested types and statuses to persistence enums when reading a page for multiple types")
    void shouldTranslateAllTypesAndStatusesWhenReadingPageForMultipleTypes() {
        Payment payment = payment();
        when(paymentRepository.findAllByAccountIdInAndPaymentTypeInAndTransactionStatusInOrderByUpdatedDesc(
                Set.of(ACCOUNT_ID),
                Set.of(PaymentType.SINGLE, PaymentType.PERIODIC),
                Set.of(TransactionStatus.ACSP, TransactionStatus.RCVD),
                Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(payment)));
        when(paymentMapper.toPaymentBO(payment)).thenReturn(paymentBO());

        Page<PaymentBO> result = paymentService.getPaymentsByTypeStatusAndDebtorInPaged(
                Set.of(PaymentTypeBO.SINGLE, PaymentTypeBO.PERIODIC),
                Set.of(TransactionStatusBO.ACSP, TransactionStatusBO.RCVD),
                Set.of(ACCOUNT_ID), Pageable.unpaged());

        assertEquals(1, result.getTotalElements());
        assertEquals(PAYMENT_ID, result.getContent().get(0).getPaymentId());
    }

    @Test
    @DisplayName("should report a payment target as existing only when the target repository knows its id")
    void shouldReportTargetExistenceFromRepository() {
        when(targetRepository.existsById(TARGET_ID)).thenReturn(true);
        when(targetRepository.existsById("unknown")).thenReturn(false);

        assertTrue(paymentService.existingTargetById(TARGET_ID));
        assertFalse(paymentService.existingTargetById("unknown"));
    }

    @Test
    @DisplayName("should report a payment as existing only when the payment repository knows its id")
    void shouldReportPaymentExistenceFromRepository() {
        when(paymentRepository.existsById(PAYMENT_ID)).thenReturn(true);
        when(paymentRepository.existsById("unknown")).thenReturn(false);

        assertTrue(paymentService.existingPaymentById(PAYMENT_ID));
        assertFalse(paymentService.existingPaymentById("unknown"));
    }

    private Payment payment() {
        Payment payment = new Payment();
        payment.setPaymentId(PAYMENT_ID);
        payment.setPaymentType(PaymentType.SINGLE);
        payment.setTransactionStatus(TransactionStatus.ACSP);
        return payment;
    }

    private PaymentBO paymentBO() {
        PaymentBO paymentBO = new PaymentBO();
        paymentBO.setPaymentId(PAYMENT_ID);
        paymentBO.setPaymentType(PaymentTypeBO.SINGLE);
        paymentBO.setTransactionStatus(TransactionStatusBO.ACSP);
        return paymentBO;
    }
}
