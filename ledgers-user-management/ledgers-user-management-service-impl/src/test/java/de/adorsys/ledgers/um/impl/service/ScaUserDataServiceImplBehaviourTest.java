/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.um.impl.service;

import de.adorsys.ledgers.um.api.domain.ScaMethodTypeBO;
import de.adorsys.ledgers.um.api.domain.ScaUserDataBO;
import de.adorsys.ledgers.um.db.domain.ScaUserDataEntity;
import de.adorsys.ledgers.um.db.repository.ScaUserDataRepository;
import de.adorsys.ledgers.um.impl.converter.UserConverter;
import de.adorsys.ledgers.util.exception.SCAErrorCode;
import de.adorsys.ledgers.util.exception.ScaModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScaUserDataServiceImplBehaviourTest {
    private static final String EMAIL = "user@mail.de";
    private static final String SCA_ID = "scaId";

    @InjectMocks
    private ScaUserDataServiceImpl scaUserDataService;
    @Mock
    private ScaUserDataRepository scaUserDataRepository;
    @Mock
    private UserConverter userConverter;

    @Test
    @DisplayName("should fail with USER_SCA_DATA_NOT_FOUND when no sca data matches the email")
    void findByEmail_shouldFail_whenNoScaDataMatches() {
        when(scaUserDataRepository.findByMethodValue(EMAIL)).thenReturn(Collections.emptyList());

        ScaModuleException e = assertThrows(ScaModuleException.class, () -> scaUserDataService.findByEmail(EMAIL));

        assertEquals(SCAErrorCode.USER_SCA_DATA_NOT_FOUND, e.getErrorCode());
        assertEquals("Sca data with email: user@mail.de not found", e.getDevMsg());
    }

    @Test
    @DisplayName("should convert the first match when several sca methods share the same email")
    void findByEmail_shouldUseFirstMatch_whenSeveralScaMethodsShareEmail() {
        ScaUserDataEntity first = entity("first");
        ScaUserDataBO converted = scaBO("first", EMAIL, ScaMethodTypeBO.SMTP_OTP, true);
        when(scaUserDataRepository.findByMethodValue(EMAIL)).thenReturn(Arrays.asList(first, entity("second")));
        when(userConverter.toScaUserDataBO(first)).thenReturn(converted);

        assertEquals(converted, scaUserDataService.findByEmail(EMAIL));
    }

    @Test
    @DisplayName("should fail with USER_SCA_DATA_NOT_FOUND when no sca data exists for the id")
    void findById_shouldFail_whenScaDataDoesNotExist() {
        when(scaUserDataRepository.findById(SCA_ID)).thenReturn(Optional.empty());

        ScaModuleException e = assertThrows(ScaModuleException.class, () -> scaUserDataService.findById(SCA_ID));

        assertEquals(SCAErrorCode.USER_SCA_DATA_NOT_FOUND, e.getErrorCode());
        assertEquals("Sca data with id: scaId not found", e.getDevMsg());
    }

    @Test
    @DisplayName("should invalidate the new sca method when the email of an existing method changed")
    void ifScaChangedEmailNotValid_shouldInvalidate_whenEmailChanged() {
        ScaUserDataBO old = scaBO("1", "old@mail.de", ScaMethodTypeBO.SMTP_OTP, true);
        ScaUserDataBO updated = scaBO("1", "new@mail.de", ScaMethodTypeBO.SMTP_OTP, true);

        scaUserDataService.ifScaChangedEmailNotValid(Collections.singletonList(old), Collections.singletonList(updated));

        assertFalse(updated.isValid());
    }

    @Test
    @DisplayName("should keep the new sca method valid when the email did not change")
    void ifScaChangedEmailNotValid_shouldKeepValid_whenEmailUnchanged() {
        ScaUserDataBO old = scaBO("1", EMAIL, ScaMethodTypeBO.SMTP_OTP, true);
        ScaUserDataBO updated = scaBO("1", EMAIL, ScaMethodTypeBO.SMTP_OTP, true);

        scaUserDataService.ifScaChangedEmailNotValid(Collections.singletonList(old), Collections.singletonList(updated));

        assertTrue(updated.isValid());
    }

    @Test
    @DisplayName("should keep the new sca method valid when the changed method is not an email method")
    void ifScaChangedEmailNotValid_shouldKeepValid_whenMethodIsNotEmail() {
        ScaUserDataBO old = scaBO("1", "old@mail.de", ScaMethodTypeBO.SMTP_OTP, true);
        ScaUserDataBO updated = scaBO("1", "+491234567", ScaMethodTypeBO.MOBILE, true);

        scaUserDataService.ifScaChangedEmailNotValid(Collections.singletonList(old), Collections.singletonList(updated));

        assertTrue(updated.isValid());
    }

    @Test
    @DisplayName("should keep the new sca method valid when it belongs to a different sca id")
    void ifScaChangedEmailNotValid_shouldKeepValid_whenScaIdDiffers() {
        ScaUserDataBO old = scaBO("1", "old@mail.de", ScaMethodTypeBO.SMTP_OTP, true);
        ScaUserDataBO updated = scaBO("2", "new@mail.de", ScaMethodTypeBO.SMTP_OTP, true);

        scaUserDataService.ifScaChangedEmailNotValid(Collections.singletonList(old), Collections.singletonList(updated));

        assertTrue(updated.isValid());
    }

    @Test
    @DisplayName("should invalidate only the method with the changed email when several methods are updated")
    void ifScaChangedEmailNotValid_shouldInvalidateOnlyChangedMethod() {
        List<ScaUserDataBO> old = Arrays.asList(scaBO("1", "one@mail.de", ScaMethodTypeBO.SMTP_OTP, true),
                                                scaBO("2", "two@mail.de", ScaMethodTypeBO.SMTP_OTP, true));
        ScaUserDataBO unchanged = scaBO("1", "one@mail.de", ScaMethodTypeBO.SMTP_OTP, true);
        ScaUserDataBO changed = scaBO("2", "changed@mail.de", ScaMethodTypeBO.SMTP_OTP, true);

        scaUserDataService.ifScaChangedEmailNotValid(old, Arrays.asList(unchanged, changed));

        assertTrue(unchanged.isValid());
        assertFalse(changed.isValid());
    }

    @Test
    @DisplayName("should do nothing when there is no previous sca data")
    void ifScaChangedEmailNotValid_shouldDoNothing_whenOldDataIsEmpty() {
        ScaUserDataBO updated = scaBO("1", "new@mail.de", ScaMethodTypeBO.SMTP_OTP, true);

        scaUserDataService.ifScaChangedEmailNotValid(Collections.emptyList(), Collections.singletonList(updated));

        assertTrue(updated.isValid());
    }

    private ScaUserDataEntity entity(String id) {
        ScaUserDataEntity entity = new ScaUserDataEntity();
        entity.setId(id);
        entity.setMethodValue(EMAIL);
        return entity;
    }

    private ScaUserDataBO scaBO(String id, String methodValue, ScaMethodTypeBO method, boolean valid) {
        return new ScaUserDataBO(id, method, methodValue, false, null, valid);
    }
}
