/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl;

import de.adorsys.ledgers.sca.db.domain.AuthCodeStatus;
import de.adorsys.ledgers.sca.db.domain.OpType;
import de.adorsys.ledgers.sca.db.domain.SCAOperationEntity;
import de.adorsys.ledgers.sca.db.domain.ScaStatus;
import de.adorsys.ledgers.sca.db.repository.SCAOperationRepository;
import de.adorsys.ledgers.sca.domain.AuthCodeDataBO;
import de.adorsys.ledgers.sca.domain.OpTypeBO;
import de.adorsys.ledgers.sca.domain.SCAOperationBO;
import de.adorsys.ledgers.sca.domain.ScaStatusBO;
import de.adorsys.ledgers.sca.domain.sca.message.MailScaMessage;
import de.adorsys.ledgers.sca.domain.sca.message.ScaMessage;
import de.adorsys.ledgers.sca.service.AuthCodeGenerator;
import de.adorsys.ledgers.sca.service.SCASender;
import de.adorsys.ledgers.sca.service.ScaMessageResolver;
import de.adorsys.ledgers.sca.service.impl.mapper.SCAOperationMapper;
import de.adorsys.ledgers.um.api.domain.ScaMethodTypeBO;
import de.adorsys.ledgers.um.api.domain.ScaUserDataBO;
import de.adorsys.ledgers.um.api.domain.UserBO;
import de.adorsys.ledgers.um.api.service.UserService;
import de.adorsys.ledgers.util.exception.ScaModuleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static de.adorsys.ledgers.util.exception.SCAErrorCode.AUTH_CODE_GENERATION_FAILURE;
import static de.adorsys.ledgers.util.exception.SCAErrorCode.SCA_METHOD_NOT_SUPPORTED;
import static de.adorsys.ledgers.util.exception.SCAErrorCode.USER_SCA_DATA_NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SCAOperationServiceImplBehaviourTest {
    private static final String AUTH_ID = "authorisationId";
    private static final String OP_ID = "opId";
    private static final String EXTERNAL_ID = "externalId";
    private static final String SCA_DATA_ID = "scaDataId";
    private static final String EMAIL = "user@adorsys.de";
    private static final String GENERATED_TAN = "654321";
    private static final int CONFIGURED_VALIDITY = 600;

    @Mock
    private UserService userService;
    @Mock
    private Environment env;
    @Mock
    private SCAOperationRepository repository;
    @Mock
    private AuthCodeGenerator authCodeGenerator;
    @Mock
    private SCAOperationMapper scaOperationMapper;
    @Mock
    private ScaMessageResolver<ScaMessage> messageResolver;
    @Mock
    private ScaOperationValidationService validationService;

    private SCASender<ScaMessage> emailSender;
    private SCASender<ScaMessage> pushSender;
    private SCAOperationServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        emailSender = mock(SCASender.class);
        pushSender = mock(SCASender.class);
        lenient().when(emailSender.getType()).thenReturn(ScaMethodTypeBO.SMTP_OTP);
        lenient().when(pushSender.getType()).thenReturn(ScaMethodTypeBO.PUSH_OTP);
        service = newService(List.<SCASender<? extends ScaMessage>>of(emailSender, pushSender));
    }

    @Test
    @DisplayName("should deliver the message through the sender of the selected method when senders are registered on startup")
    void afterPropertiesSet_registers_senders_by_type() {
        service.afterPropertiesSet();
        MailScaMessage resolved = new MailScaMessage();
        SCAOperationEntity existing = existingOperation();
        mockGenerateAuthCodeFlow(existing);
        when(messageResolver.resolveMessage(any(), any(), any())).thenReturn(resolved);

        service.generateAuthCode(authCodeData(), user(scaData(ScaMethodTypeBO.SMTP_OTP, true, false)), ScaStatusBO.SCAMETHODSELECTED);

        verify(emailSender).send(resolved);
        verify(pushSender, never()).send(any());
    }

    @Test
    @DisplayName("should report the method as unsupported when no senders were registered on startup")
    void afterPropertiesSet_without_senders() {
        SCAOperationServiceImpl withoutSenders = newService(null);
        assertDoesNotThrow(withoutSenders::afterPropertiesSet);
        SCAOperationEntity existing = existingOperation();
        when(repository.findById(AUTH_ID)).thenReturn(Optional.of(existing));

        UserBO user = user(scaData(ScaMethodTypeBO.SMTP_OTP, true, false));
        AuthCodeDataBO data = authCodeData();
        ScaModuleException exception = assertThrows(ScaModuleException.class,
                                                   () -> withoutSenders.generateAuthCode(data, user, ScaStatusBO.SCAMETHODSELECTED));

        assertSame(SCA_METHOD_NOT_SUPPORTED, exception.getErrorCode());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("should keep the generated tan unsent when the email of the selected email method is not valid")
    void generateAuthCode_invalid_email_is_not_notified() {
        service.afterPropertiesSet();
        SCAOperationEntity existing = existingOperation();
        mockGenerateAuthCodeFlow(existing);

        SCAOperationBO result = service.generateAuthCode(authCodeData(), user(scaData(ScaMethodTypeBO.SMTP_OTP, false, false)), ScaStatusBO.SCAMETHODSELECTED);

        assertEquals(GENERATED_TAN, result.getTan());
        assertEquals(AuthCodeStatus.SENT, existing.getStatus());
        verifyNoInteractions(messageResolver);
        verify(emailSender, never()).send(any());
    }

    @Test
    @DisplayName("should create the operation from the given data when no operation exists for the authorisation")
    void generateAuthCode_creates_missing_operation() {
        service.afterPropertiesSet();
        when(repository.findById(AUTH_ID)).thenReturn(Optional.empty());
        when(repository.save(any(SCAOperationEntity.class))).thenAnswer(a -> a.getArgument(0));
        when(env.getActiveProfiles()).thenReturn(new String[]{"develop"});
        when(authCodeGenerator.generate()).thenReturn(GENERATED_TAN);
        when(scaOperationMapper.toBO(any(SCAOperationEntity.class))).thenReturn(new SCAOperationBO());

        service.generateAuthCode(authCodeData(), user(scaData(ScaMethodTypeBO.SMTP_OTP, false, false)), ScaStatusBO.SCAMETHODSELECTED);

        ArgumentCaptor<SCAOperationEntity> captor = ArgumentCaptor.forClass(SCAOperationEntity.class);
        verify(repository, atLeastOnce()).save(captor.capture());
        SCAOperationEntity created = captor.getValue();
        assertEquals(AUTH_ID, created.getId());
        assertEquals(OP_ID, created.getOpId());
        assertEquals(EXTERNAL_ID, created.getExternalId());
        assertEquals(OpType.PAYMENT, created.getOpType());
        assertEquals(SCA_DATA_ID, created.getScaMethodId());
        assertEquals(ScaStatus.SCAMETHODSELECTED, created.getScaStatus());
        assertEquals(100, created.getScaWeight());
        assertEquals(CONFIGURED_VALIDITY, created.getValiditySeconds());
    }

    @Test
    @DisplayName("should generate a fresh tan when the static tan of a sandbox user is blank")
    void generateAuthCode_blank_static_tan_in_sandbox() {
        service.afterPropertiesSet();
        SCAOperationEntity existing = existingOperation();
        when(repository.findById(AUTH_ID)).thenReturn(Optional.of(existing));
        when(repository.save(any(SCAOperationEntity.class))).thenAnswer(a -> a.getArgument(0));
        when(env.getActiveProfiles()).thenReturn(new String[]{"sandbox"});
        when(userService.decodeStaticTan(any())).thenReturn(" ");
        when(authCodeGenerator.generate()).thenReturn(GENERATED_TAN);
        when(scaOperationMapper.toBO(existing)).thenReturn(new SCAOperationBO());

        SCAOperationBO result = service.generateAuthCode(authCodeData(), user(scaData(ScaMethodTypeBO.SMTP_OTP, false, true)), ScaStatusBO.SCAMETHODSELECTED);

        assertEquals(GENERATED_TAN, result.getTan());
    }

    @Test
    @DisplayName("should fail when the selected sca method is not among the sca data of the user")
    void generateAuthCode_unknown_sca_method_id() {
        service.afterPropertiesSet();
        when(repository.findById(AUTH_ID)).thenReturn(Optional.of(existingOperation()));
        ScaUserDataBO otherMethod = scaData(ScaMethodTypeBO.SMTP_OTP, true, false);
        otherMethod.setId("otherScaDataId");
        UserBO user = user(otherMethod);
        AuthCodeDataBO data = authCodeData();

        ScaModuleException exception = assertThrows(ScaModuleException.class,
                                                   () -> service.generateAuthCode(data, user, ScaStatusBO.SCAMETHODSELECTED));

        assertSame(USER_SCA_DATA_NOT_FOUND, exception.getErrorCode());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("should start a new authorisation as psu authenticated when none exists for the given authorisation id")
    void checkIfExistsOrNew_creates_new_operation() {
        when(repository.findById(AUTH_ID)).thenReturn(Optional.empty());
        when(repository.save(any(SCAOperationEntity.class))).thenAnswer(a -> a.getArgument(0));
        when(scaOperationMapper.toBO(any(SCAOperationEntity.class))).thenReturn(new SCAOperationBO());

        service.checkIfExistsOrNew(authCodeData());

        ArgumentCaptor<SCAOperationEntity> captor = ArgumentCaptor.forClass(SCAOperationEntity.class);
        verify(repository).save(captor.capture());
        assertEquals(ScaStatus.PSUAUTHENTICATED, captor.getValue().getScaStatus());
        assertEquals(AuthCodeStatus.INITIATED, captor.getValue().getStatus());
        verify(validationService, never()).checksOnPresentOperation(any());
    }

    @Test
    @DisplayName("should reject the request when the authorisation id is blank")
    void checkIfExistsOrNew_blank_authorisation_id() {
        AuthCodeDataBO data = authCodeData();
        data.setAuthorisationId(" ");

        ScaModuleException exception = assertThrows(ScaModuleException.class, () -> service.checkIfExistsOrNew(data));

        assertSame(AUTH_CODE_GENERATION_FAILURE, exception.getErrorCode());
        verifyNoInteractions(repository);
    }

    private SCAOperationServiceImpl newService(List<SCASender<? extends ScaMessage>> senders) {
        SCAOperationServiceImpl created = new SCAOperationServiceImpl(userService, env, repository, authCodeGenerator,
                                                                     scaOperationMapper, senders, messageResolver, validationService);
        created.setAuthCodeValiditySeconds(CONFIGURED_VALIDITY);
        created.setAuthCodeFailedMax(5);
        created.setLoginFailedMax(3);
        return created;
    }

    private void mockGenerateAuthCodeFlow(SCAOperationEntity existing) {
        when(repository.findById(AUTH_ID)).thenReturn(Optional.of(existing));
        when(repository.save(any(SCAOperationEntity.class))).thenAnswer(a -> a.getArgument(0));
        when(env.getActiveProfiles()).thenReturn(new String[]{"develop"});
        when(authCodeGenerator.generate()).thenReturn(GENERATED_TAN);
        when(scaOperationMapper.toBO(existing)).thenReturn(new SCAOperationBO());
    }

    private SCAOperationEntity existingOperation() {
        return new SCAOperationEntity(AUTH_ID, OP_ID, EXTERNAL_ID, OpType.PAYMENT, SCA_DATA_ID,
                                      CONFIGURED_VALIDITY, CONFIGURED_VALIDITY, ScaStatus.PSUAUTHENTICATED, 100);
    }

    private AuthCodeDataBO authCodeData() {
        return new AuthCodeDataBO("login", SCA_DATA_ID, OP_ID, EXTERNAL_ID, "Your tan is %s",
                                  0, OpTypeBO.PAYMENT, AUTH_ID, 100);
    }

    private ScaUserDataBO scaData(ScaMethodTypeBO methodType, boolean emailValid, boolean usesStaticTan) {
        return new ScaUserDataBO(SCA_DATA_ID, methodType, EMAIL, usesStaticTan, "staticTan", emailValid);
    }

    private UserBO user(ScaUserDataBO... scaData) {
        UserBO user = new UserBO();
        user.setScaUserData(scaData.length == 0 ? Collections.emptyList() : List.of(scaData));
        return user;
    }
}
