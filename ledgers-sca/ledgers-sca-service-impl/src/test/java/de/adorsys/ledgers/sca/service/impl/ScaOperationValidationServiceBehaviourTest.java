/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl;

import de.adorsys.ledgers.sca.db.domain.AuthCodeStatus;
import de.adorsys.ledgers.sca.db.domain.SCAOperationEntity;
import de.adorsys.ledgers.sca.db.domain.ScaStatus;
import de.adorsys.ledgers.sca.db.repository.SCAOperationRepository;
import de.adorsys.ledgers.sca.domain.AuthCodeDataBO;
import de.adorsys.ledgers.sca.domain.OpTypeBO;
import de.adorsys.ledgers.um.api.domain.ScaUserDataBO;
import de.adorsys.ledgers.um.api.domain.UserBO;
import de.adorsys.ledgers.util.exception.ScaModuleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static de.adorsys.ledgers.util.exception.SCAErrorCode.AUTHENTICATION_FAILURE;
import static de.adorsys.ledgers.util.exception.SCAErrorCode.SCA_OPERATION_EXPIRED;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ScaOperationValidationServiceBehaviourTest {
    private static final String SCA_METHOD_ID = "scaMethodId";

    @InjectMocks
    private ScaOperationValidationService service;

    @Mock
    private SCAOperationRepository repository;

    @BeforeEach
    void prepare() {
        ReflectionTestUtils.setField(service, "finalWeight", 100);
        ReflectionTestUtils.setField(service, "authCodeFailedMax", 5);
        ReflectionTestUtils.setField(service, "loginFailedMax", 3);
    }

    @Test
    @DisplayName("should pin the selected sca method to the operation when the operation has none yet")
    void checkValidityAndAttempts_assigns_sca_method() {
        SCAOperationEntity operation = operation(null, null, 0);
        AuthCodeDataBO data = new AuthCodeDataBO();
        data.setScaUserDataId(SCA_METHOD_ID);

        service.checkValidityAndAttempts(operation, data, userWithScaData());

        assertEquals(SCA_METHOD_ID, operation.getScaMethodId());
    }

    @Test
    @DisplayName("should keep the sca method already pinned to the operation when another one is selected")
    void checkValidityAndAttempts_keeps_existing_sca_method() {
        SCAOperationEntity operation = operation(SCA_METHOD_ID, null, 0);
        AuthCodeDataBO data = new AuthCodeDataBO();
        data.setScaUserDataId("anotherScaMethodId");

        service.checkValidityAndAttempts(operation, data, userWithScaData());

        assertEquals(SCA_METHOD_ID, operation.getScaMethodId());
    }

    @Test
    @DisplayName("should apply the login attempt limit instead of the tan limit when validating a present operation")
    void checksOnPresentOperation_uses_login_attempts_limit() {
        SCAOperationEntity operation = operation(SCA_METHOD_ID, null, 3);

        ScaModuleException exception = assertThrows(ScaModuleException.class, () -> service.checksOnPresentOperation(operation));
        assertSame(AUTHENTICATION_FAILURE, exception.getErrorCode());

        assertDoesNotThrow(() -> service.checkAll(operation, operation.getOpId()));
    }

    @Test
    @DisplayName("should expire and persist the operation when it is validated after its validity period")
    void checkAll_expires_and_persists_operation() {
        SCAOperationEntity operation = operation(SCA_METHOD_ID, null, 0);
        operation.setScaWeight(100);
        operation.setCreated(LocalDateTime.now().minusSeconds(601));

        ScaModuleException exception = assertThrows(ScaModuleException.class, () -> service.checkAll(operation, operation.getOpId()));
        assertSame(SCA_OPERATION_EXPIRED, exception.getErrorCode());

        ArgumentCaptor<SCAOperationEntity> captor = ArgumentCaptor.forClass(SCAOperationEntity.class);
        verify(repository).save(captor.capture());
        SCAOperationEntity saved = captor.getValue();
        assertEquals(AuthCodeStatus.EXPIRED, saved.getStatus());
        assertEquals(ScaStatus.FAILED, saved.getScaStatus());
        assertEquals(0, saved.getScaWeight());
    }

    @Test
    @DisplayName("should not touch the operation when it is validated within its validity period")
    void checkAll_does_not_persist_valid_operation() {
        SCAOperationEntity operation = operation(SCA_METHOD_ID, null, 0);

        service.checkAll(operation, operation.getOpId());

        verify(repository, never()).save(operation);
    }

    @Test
    @DisplayName("should refuse multilevel completion for an operation type that is not multilevel capable")
    void isMultiLevelScaCompleted_unsupported_op_type() {
        SCAOperationEntity operation = operation(SCA_METHOD_ID, ScaStatus.FINALISED, 0);
        operation.setScaWeight(100);

        assertFalse(service.isMultiLevelScaCompleted(Collections.singletonList(operation), OpTypeBO.PIIS_CONSENT));
    }

    @Test
    @DisplayName("should accept multilevel completion when the weights of all finalised authorisations reach the final weight")
    void isMultiLevelScaCompleted_weight_summed_over_users() {
        SCAOperationEntity first = operation(SCA_METHOD_ID, ScaStatus.FINALISED, 0);
        first.setScaWeight(50);
        SCAOperationEntity second = operation(SCA_METHOD_ID, ScaStatus.FINALISED, 0);
        second.setScaWeight(50);
        SCAOperationEntity notFinalised = operation(SCA_METHOD_ID, ScaStatus.PSUAUTHENTICATED, 0);
        notFinalised.setScaWeight(100);

        assertTrue(service.isMultiLevelScaCompleted(List.of(first, second, notFinalised), OpTypeBO.CONSENT));
    }

    @Test
    @DisplayName("should refuse completion when there is no authorisation at all for the operation")
    void completion_checks_on_empty_result() {
        assertFalse(service.isAnyScaCompleted(Collections.emptyList()));
        assertFalse(service.isMultiLevelScaCompleted(Collections.emptyList(), OpTypeBO.PAYMENT));
    }

    private SCAOperationEntity operation(String scaMethodId, ScaStatus scaStatus, int failedCount) {
        SCAOperationEntity operation = new SCAOperationEntity(null, "opId", null, null, scaMethodId, 600, 600, scaStatus, 0);
        operation.setFailledCount(failedCount);
        return operation;
    }

    private UserBO userWithScaData() {
        UserBO user = new UserBO();
        user.setScaUserData(Collections.singletonList(new ScaUserDataBO()));
        return user;
    }
}
