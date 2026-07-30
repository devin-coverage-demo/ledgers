/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.um.impl.service;

import de.adorsys.ledgers.um.api.domain.*;
import de.adorsys.ledgers.um.api.service.ScaUserDataService;
import de.adorsys.ledgers.um.db.domain.*;
import de.adorsys.ledgers.um.db.repository.AisConsentRepository;
import de.adorsys.ledgers.um.db.repository.UserRepository;
import de.adorsys.ledgers.um.impl.converter.AisConsentMapper;
import de.adorsys.ledgers.um.impl.converter.UserConverter;
import de.adorsys.ledgers.util.exception.UserManagementErrorCode;
import de.adorsys.ledgers.util.exception.UserManagementModuleException;
import de.adorsys.ledgers.util.tan.encriptor.TanEncryptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("PMD.TooManyMethods")
class UserServiceImplBehaviourTest {
    private static final String USER_ID = "userId";
    private static final String USER_LOGIN = "login";
    private static final String USER_EMAIL = "user@mail.de";
    private static final String IBAN = "DE12345678";
    private static final String OTHER_IBAN = "DE87654321";
    private static final String ACCOUNT_ID = "accountId";
    private static final String CONSENT_ID = "consentId";
    private static final String PLAIN_TAN = "1234";
    private static final String ENCRYPTED_TAN = "encrypted1234";

    @InjectMocks
    private UserServiceImpl userService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ScaUserDataService scaUserDataService;
    @Mock
    private AisConsentRepository consentRepository;
    @Mock
    private UserConverter userConverter;
    @Mock
    private TanEncryptor tanEncryptor;
    @Mock
    private AisConsentMapper aisConsentMapper;

    @Captor
    private ArgumentCaptor<UserEntity> entityCaptor;
    @Captor
    private ArgumentCaptor<Collection<Boolean>> blockedCaptor;

    // ------------------------------------------------------------------ create

    @Test
    @DisplayName("should generate an id for the saved user when the converted entity has no id")
    void create_shouldGenerateId_whenEntityIdIsNull() {
        UserEntity entity = userEntity(null);
        when(userRepository.findByEmailOrLogin(any(), any())).thenReturn(Optional.empty());
        when(userConverter.toUserPO(any())).thenReturn(entity);
        when(userRepository.save(any())).thenReturn(entity);
        when(userConverter.toUserBO(any())).thenReturn(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        userService.create(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        verify(userRepository).save(entityCaptor.capture());
        assertNotNull(entityCaptor.getValue().getId());
        assertFalse(entityCaptor.getValue().getId().isEmpty());
    }

    @Test
    @DisplayName("should keep the existing id when the converted entity already has one")
    void create_shouldKeepId_whenEntityIdIsPresent() {
        UserEntity entity = userEntity("preExistingId");
        when(userRepository.findByEmailOrLogin(any(), any())).thenReturn(Optional.empty());
        when(userConverter.toUserPO(any())).thenReturn(entity);
        when(userRepository.save(any())).thenReturn(entity);
        when(userConverter.toUserBO(any())).thenReturn(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        userService.create(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        verify(userRepository).save(entityCaptor.capture());
        assertEquals("preExistingId", entityCaptor.getValue().getId());
    }

    @Test
    @DisplayName("should encrypt a non blank static tan before persisting the user")
    void create_shouldEncryptStaticTan_whenTanIsNotBlank() {
        UserEntity entity = userEntity(USER_ID);
        entity.setScaUserData(new ArrayList<>(Arrays.asList(scaEntity("1", PLAIN_TAN), scaEntity("2", "  "))));
        when(userRepository.findByEmailOrLogin(any(), any())).thenReturn(Optional.empty());
        when(userConverter.toUserPO(any())).thenReturn(entity);
        when(tanEncryptor.encryptTan(PLAIN_TAN)).thenReturn(ENCRYPTED_TAN);
        when(userRepository.save(any())).thenReturn(entity);
        when(userConverter.toUserBO(any())).thenReturn(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        userService.create(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        verify(userRepository).save(entityCaptor.capture());
        assertEquals(ENCRYPTED_TAN, entityCaptor.getValue().getScaUserData().get(0).getStaticTan());
        assertEquals("  ", entityCaptor.getValue().getScaUserData().get(1).getStaticTan());
        verify(tanEncryptor, never()).encryptTan("  ");
    }

    @Test
    @DisplayName("should fail with USER_ALREADY_EXISTS and not persist when email or login is taken")
    void create_shouldFail_whenUserAlreadyExists() {
        when(userRepository.findByEmailOrLogin(USER_EMAIL, USER_LOGIN)).thenReturn(Optional.of(userEntity(USER_ID)));

        UserBO toCreate = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.create(toCreate));

        assertEquals(UserManagementErrorCode.USER_ALREADY_EXISTS, e.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("should fail with DUPLICATE_SCA and not persist when two sca methods are equal")
    void create_shouldFail_whenScaMethodsAreDuplicated() {
        when(userRepository.findByEmailOrLogin(any(), any())).thenReturn(Optional.empty());
        UserBO user = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        user.getScaUserData().add(scaBO("1", "same@mail.de", false, null));
        user.getScaUserData().add(scaBO("2", "same@mail.de", false, null));

        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.create(user));

        assertEquals(UserManagementErrorCode.DUPLICATE_SCA, e.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    // ------------------------------------------------------------ tan decoding

    @Test
    @DisplayName("should decrypt the static tan of returned sca data when the method uses a static tan")
    void findById_shouldDecryptStaticTan_whenScaMethodUsesStaticTan() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        userBO.getScaUserData().add(scaBO("1", "a@mail.de", true, ENCRYPTED_TAN));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(userEntity(USER_ID)));
        when(userConverter.toUserBO(any())).thenReturn(userBO);
        when(tanEncryptor.decryptTan(ENCRYPTED_TAN)).thenReturn(PLAIN_TAN);

        UserBO result = userService.findById(USER_ID);

        assertEquals(PLAIN_TAN, result.getScaUserData().get(0).getStaticTan());
    }

    @Test
    @DisplayName("should leave the static tan untouched when the sca method does not use a static tan")
    void findById_shouldNotDecryptStaticTan_whenScaMethodDoesNotUseStaticTan() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        userBO.getScaUserData().add(scaBO("1", "a@mail.de", false, ENCRYPTED_TAN));
        userBO.getScaUserData().add(scaBO("2", "b@mail.de", true, " "));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(userEntity(USER_ID)));
        when(userConverter.toUserBO(any())).thenReturn(userBO);

        UserBO result = userService.findById(USER_ID);

        assertEquals(ENCRYPTED_TAN, result.getScaUserData().get(0).getStaticTan());
        assertEquals(" ", result.getScaUserData().get(1).getStaticTan());
        verify(tanEncryptor, never()).decryptTan(anyString());
    }

    @Test
    @DisplayName("should return the decrypted value when decoding a static tan directly")
    void decodeStaticTan_shouldReturnDecryptedValue() {
        when(tanEncryptor.decryptTan(ENCRYPTED_TAN)).thenReturn(PLAIN_TAN);

        assertEquals(PLAIN_TAN, userService.decodeStaticTan(ENCRYPTED_TAN));
    }

    @Test
    @DisplayName("should fail with USER_NOT_FOUND when no user exists for the given id")
    void findById_shouldFail_whenUserDoesNotExist() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.findById(USER_ID));

        assertEquals(UserManagementErrorCode.USER_NOT_FOUND, e.getErrorCode());
        assertEquals("User with id=userId not found", e.getDevMsg());
    }

    // -------------------------------------------------------- findByLoginOrEmail

    @Test
    @DisplayName("should return the converted user when found by login or email")
    void findByLoginOrEmail_shouldReturnUser_whenPresent() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        when(userRepository.findByLoginOrEmail(USER_EMAIL)).thenReturn(Optional.of(userEntity(USER_ID)));
        when(userConverter.toUserBO(any())).thenReturn(userBO);

        assertEquals(userBO, userService.findByLoginOrEmail(USER_EMAIL));
    }

    @Test
    @DisplayName("should fail with USER_NOT_FOUND when nothing matches the given login or email")
    void findByLoginOrEmail_shouldFail_whenNotFound() {
        when(userRepository.findByLoginOrEmail(USER_EMAIL)).thenReturn(Optional.empty());

        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.findByLoginOrEmail(USER_EMAIL));

        assertEquals(UserManagementErrorCode.USER_NOT_FOUND, e.getErrorCode());
        assertEquals("User with login=user@mail.de not found", e.getDevMsg());
    }

    // --------------------------------------------------------------- consents

    @Test
    @DisplayName("should persist the mapped consent when no consent exists for the given id")
    void storeConsent_shouldPersistNewConsent_whenNoneExists() {
        AisConsentEntity mapped = new AisConsentEntity();
        AisConsentBO consentBO = consentBO();
        when(consentRepository.findById(CONSENT_ID)).thenReturn(Optional.empty());
        when(aisConsentMapper.toAisConsentPO(consentBO)).thenReturn(mapped);
        when(consentRepository.save(mapped)).thenReturn(mapped);
        when(aisConsentMapper.toAisConsentBO(mapped)).thenReturn(consentBO);

        assertEquals(consentBO, userService.storeConsent(consentBO));
        verify(consentRepository).save(mapped);
    }

    @Test
    @DisplayName("should fail with CONSENT_NOT_FOUND when loading an unknown consent")
    void loadConsent_shouldFail_whenConsentDoesNotExist() {
        when(consentRepository.findById(CONSENT_ID)).thenReturn(Optional.empty());

        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.loadConsent(CONSENT_ID));

        assertEquals(UserManagementErrorCode.CONSENT_NOT_FOUND, e.getErrorCode());
        assertEquals("Consent with id=consentId not found", e.getDevMsg());
    }

    // -------------------------------------------------------------- sca update

    @Test
    @DisplayName("should fail with DUPLICATE_SCA and not persist when updating sca data with duplicates")
    void updateScaData_shouldFail_whenScaMethodsAreDuplicated() {
        when(userRepository.findFirstByLogin(USER_LOGIN)).thenReturn(Optional.of(userEntity(USER_ID)));
        List<ScaUserDataBO> duplicated = Arrays.asList(scaBO("1", "same@mail.de", false, null),
                                                       scaBO("2", "same@mail.de", false, null));

        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.updateScaData(duplicated, USER_LOGIN));

        assertEquals(UserManagementErrorCode.DUPLICATE_SCA, e.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("should replace the previous sca methods and encrypt static tans when updating sca data")
    void updateScaData_shouldReplaceScaMethodsAndEncryptTan() {
        UserEntity entity = userEntity(USER_ID);
        entity.getScaUserData().add(scaEntity("old", null));
        ScaUserDataEntity newMethod = scaEntity("new", PLAIN_TAN);
        List<ScaUserDataBO> newData = Collections.singletonList(scaBO("new", "a@mail.de", true, PLAIN_TAN));

        when(userRepository.findFirstByLogin(USER_LOGIN)).thenReturn(Optional.of(entity));
        when(userConverter.toUserBO(any())).thenReturn(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));
        when(userConverter.toScaUserDataListEntity(newData)).thenReturn(Collections.singletonList(newMethod));
        when(tanEncryptor.encryptTan(PLAIN_TAN)).thenReturn(ENCRYPTED_TAN);
        when(userRepository.save(any())).thenReturn(entity);

        userService.updateScaData(newData, USER_LOGIN);

        verify(userRepository).save(entityCaptor.capture());
        List<ScaUserDataEntity> saved = entityCaptor.getValue().getScaUserData();
        assertEquals(1, saved.size());
        assertEquals("new", saved.get(0).getId());
        assertEquals(ENCRYPTED_TAN, saved.get(0).getStaticTan());
    }

    @Test
    @DisplayName("should replace previous account accesses when updating account access")
    void updateAccountAccess_shouldReplacePreviousAccesses() {
        UserEntity entity = userEntity(USER_ID);
        entity.getAccountAccesses().add(accountAccess(OTHER_IBAN, "otherAccount"));
        AccountAccess newAccess = accountAccess(IBAN, ACCOUNT_ID);
        List<AccountAccessBO> newAccesses = Collections.singletonList(new AccountAccessBO(IBAN, AccessTypeBO.OWNER));

        when(userRepository.findFirstByLogin(USER_LOGIN)).thenReturn(Optional.of(entity));
        when(userConverter.toAccountAccessListEntity(newAccesses)).thenReturn(Collections.singletonList(newAccess));
        when(userRepository.save(any())).thenReturn(entity);
        when(userConverter.toUserBO(any())).thenReturn(new UserBO(USER_LOGIN, USER_EMAIL, "pin"));

        userService.updateAccountAccess(USER_LOGIN, newAccesses);

        verify(userRepository).save(entityCaptor.capture());
        assertEquals(Collections.singletonList(newAccess), entityCaptor.getValue().getAccountAccesses());
    }

    // ------------------------------------------------------------ iban filters

    @Test
    @DisplayName("should keep only the accesses matching the requested iban when searching users by iban")
    void findUsersByIban_shouldFilterOutAccessesOfOtherIbans() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        userBO.getAccountAccesses().addAll(Arrays.asList(accountAccessBO(IBAN, ACCOUNT_ID), accountAccessBO(OTHER_IBAN, "other")));
        when(userRepository.findUsersByIban(IBAN)).thenReturn(Collections.singletonList(userEntity(USER_ID)));
        when(userConverter.toUserBOList(any())).thenReturn(Collections.singletonList(userBO));

        List<UserBO> result = userService.findUsersByIban(IBAN);

        assertEquals(1, result.get(0).getAccountAccesses().size());
        assertEquals(IBAN, result.get(0).getAccountAccesses().get(0).getIban());
    }

    @Test
    @DisplayName("should keep only the accesses matching the requested iban when searching owners by iban")
    void findOwnersByIban_shouldFilterOutAccessesOfOtherIbans() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        userBO.getAccountAccesses().addAll(Arrays.asList(accountAccessBO(IBAN, ACCOUNT_ID), accountAccessBO(OTHER_IBAN, "other")));
        when(userRepository.findOwnersByIban(IBAN, AccessType.OWNER)).thenReturn(Collections.singletonList(userEntity(USER_ID)));
        when(userConverter.toUserBOList(any())).thenReturn(Collections.singletonList(userBO));

        List<UserBO> result = userService.findOwnersByIban(IBAN);

        assertEquals(1, result.get(0).getAccountAccesses().size());
        assertEquals(IBAN, result.get(0).getAccountAccesses().get(0).getIban());
    }

    @Test
    @DisplayName("should keep only the accesses matching the requested account id when searching owners by account id")
    void findOwnersByAccountId_shouldFilterOutAccessesOfOtherAccounts() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        userBO.getAccountAccesses().addAll(Arrays.asList(accountAccessBO(IBAN, ACCOUNT_ID), accountAccessBO(OTHER_IBAN, "other")));
        when(userRepository.findOwnersByAccountId(ACCOUNT_ID, AccessType.OWNER)).thenReturn(Collections.singletonList(userEntity(USER_ID)));
        when(userConverter.toUserBOList(any())).thenReturn(Collections.singletonList(userBO));

        List<UserBO> result = userService.findOwnersByAccountId(ACCOUNT_ID);

        assertEquals(1, result.get(0).getAccountAccesses().size());
        assertEquals(ACCOUNT_ID, result.get(0).getAccountAccesses().get(0).getAccountId());
    }

    // ---------------------------------------------------------------- queries

    @Test
    @DisplayName("should query both blocked and unblocked users when the blocked filter is null")
    void findUsersByMultipleParamsPaged_shouldQueryBothBlockedStates_whenBlockedIsNull() {
        when(userRepository.findBranchIdsByMultipleParameters(any(), any(), any(), eq(UserRole.STAFF))).thenReturn(Collections.emptyList());
        when(userConverter.toUserBOList(any())).thenReturn(Collections.emptyList());
        when(userConverter.toUserRole(any())).thenReturn(Collections.singletonList(UserRole.CUSTOMER));
        when(userRepository.findByBranchInAndLoginContainingAndUserRolesInAndBlockedInAndSystemBlockedFalse(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        userService.findUsersByMultipleParamsPaged("", "", "", "", Collections.singletonList(UserRoleBO.CUSTOMER), null, Pageable.unpaged());

        verify(userRepository).findByBranchInAndLoginContainingAndUserRolesInAndBlockedInAndSystemBlockedFalse(any(), any(), any(), blockedCaptor.capture(), any());
        assertEquals(Arrays.asList(true, false), blockedCaptor.getValue());
    }

    @Test
    @DisplayName("should query only the requested blocked state when the blocked filter is set")
    void findUsersByMultipleParamsPaged_shouldQueryOnlyRequestedBlockedState_whenBlockedIsSet() {
        when(userRepository.findBranchIdsByMultipleParameters(any(), any(), any(), eq(UserRole.STAFF))).thenReturn(Collections.emptyList());
        when(userConverter.toUserBOList(any())).thenReturn(Collections.emptyList());
        when(userConverter.toUserRole(any())).thenReturn(Collections.singletonList(UserRole.CUSTOMER));
        when(userRepository.findByBranchInAndLoginContainingAndUserRolesInAndBlockedInAndSystemBlockedFalse(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        userService.findUsersByMultipleParamsPaged("", "", "", "", Collections.singletonList(UserRoleBO.CUSTOMER), true, Pageable.unpaged());

        verify(userRepository).findByBranchInAndLoginContainingAndUserRolesInAndBlockedInAndSystemBlockedFalse(any(), any(), any(), blockedCaptor.capture(), any());
        assertEquals(Collections.singletonList(true), blockedCaptor.getValue());
    }

    @Test
    @DisplayName("should map branch ids to branch logins when resolving branches by multiple parameters")
    void findBranchIdsByMultipleParameters_shouldMapIdToLogin() {
        UserBO branch = new UserBO("branchLogin", USER_EMAIL, "pin");
        branch.setId("branchId");
        when(userRepository.findBranchIdsByMultipleParameters("DE", "branchId", "branchLogin", UserRole.STAFF)).thenReturn(Collections.singletonList(userEntity("branchId")));
        when(userConverter.toUserBOList(any())).thenReturn(Collections.singletonList(branch));

        Map<String, String> result = userService.findBranchIdsByMultipleParameters("DE", "branchId", "branchLogin");

        assertEquals(Collections.singletonMap("branchId", "branchLogin"), result);
    }

    @Test
    @DisplayName("should return the converted page of users when searching by roles")
    void getUsersByRoles_shouldReturnConvertedUsers() {
        UserBO userBO = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        PageRequest pageable = PageRequest.of(0, 10);
        when(userConverter.toUserRole(Collections.singletonList(UserRoleBO.STAFF))).thenReturn(Collections.singletonList(UserRole.STAFF));
        when(userRepository.findByUserRolesIn(Collections.singletonList(UserRole.STAFF), pageable)).thenReturn(new PageImpl<>(Collections.singletonList(userEntity(USER_ID))));
        when(userConverter.toUserBO(any())).thenReturn(userBO);

        Page<UserBO> result = userService.getUsersByRoles(Collections.singletonList(UserRoleBO.STAFF), pageable);

        assertEquals(Collections.singletonList(userBO), result.getContent());
    }

    @Test
    @DisplayName("should return the login of every user of the branch when listing branch logins")
    void findUserLoginsByBranch_shouldReturnLogins() {
        UserEntity first = userEntity("1");
        first.setLogin("first");
        UserEntity second = userEntity("2");
        second.setLogin("second");
        when(userRepository.findByBranch("branch")).thenReturn(Arrays.asList(first, second));

        assertEquals(Arrays.asList("first", "second"), userService.findUserLoginsByBranch("branch"));
    }

    @Test
    @DisplayName("should return an empty list when the branch has no users")
    void findUserLoginsByBranch_shouldReturnEmptyList_whenBranchHasNoUsers() {
        when(userRepository.findByBranch("branch")).thenReturn(Collections.emptyList());

        assertTrue(userService.findUserLoginsByBranch("branch").isEmpty());
    }

    @Test
    @DisplayName("should report presence of a branch code according to the repository")
    void isPresentBranchCode_shouldReflectRepositoryAnswer() {
        when(userRepository.existsById("present")).thenReturn(true);
        when(userRepository.existsById("absent")).thenReturn(false);

        assertTrue(userService.isPresentBranchCode("present"));
        assertFalse(userService.isPresentBranchCode("absent"));
    }

    // -------------------------------------------------------- blocking status

    @Test
    @DisplayName("should update the system blocked status only when a system block is requested")
    void setUserBlockedStatus_shouldUpdateSystemStatus_whenSystemBlock() {
        userService.setUserBlockedStatus(USER_ID, true, true);

        verify(userRepository).updateUserSystemBlockedStatus(USER_ID, true);
        verify(userRepository, never()).updateUserBlockedStatus(anyString(), anyBoolean());
    }

    @Test
    @DisplayName("should update the regular blocked status only when a regular block is requested")
    void setUserBlockedStatus_shouldUpdateRegularStatus_whenNotSystemBlock() {
        userService.setUserBlockedStatus(USER_ID, false, false);

        verify(userRepository).updateUserBlockedStatus(USER_ID, false);
        verify(userRepository, never()).updateUserSystemBlockedStatus(anyString(), anyBoolean());
    }

    // ------------------------------------------------------------- update user

    @Test
    @DisplayName("should re-check email validity against the stored sca data when updating a user")
    void updateUser_shouldCheckScaEmailValidityAgainstStoredData() {
        UserBO stored = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        stored.getScaUserData().add(scaBO("1", "old@mail.de", false, null));
        UserBO toUpdate = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        toUpdate.setId(USER_ID);
        toUpdate.getScaUserData().add(scaBO("1", "new@mail.de", false, null));
        UserEntity entity = userEntity(USER_ID);

        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(entity));
        when(userConverter.toUserBO(any())).thenReturn(stored);
        when(userConverter.toUserPO(toUpdate)).thenReturn(entity);
        when(userRepository.save(entity)).thenReturn(entity);

        userService.updateUser(toUpdate);

        verify(scaUserDataService).ifScaChangedEmailNotValid(stored.getScaUserData(), toUpdate.getScaUserData());
    }

    @Test
    @DisplayName("should fail with USER_NOT_FOUND and not persist when updating a user that does not exist")
    void updateUser_shouldFail_whenUserDoesNotExist() {
        UserBO toUpdate = new UserBO(USER_LOGIN, USER_EMAIL, "pin");
        toUpdate.setId(USER_ID);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        UserManagementModuleException e = assertThrows(UserManagementModuleException.class, () -> userService.updateUser(toUpdate));

        assertEquals(UserManagementErrorCode.USER_NOT_FOUND, e.getErrorCode());
        verify(userRepository, never()).save(any());
    }

    // -------------------------------------------------------------- test data

    private UserEntity userEntity(String id) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setLogin(USER_LOGIN);
        entity.setEmail(USER_EMAIL);
        return entity;
    }

    private ScaUserDataEntity scaEntity(String id, String staticTan) {
        ScaUserDataEntity entity = new ScaUserDataEntity();
        entity.setId(id);
        entity.setScaMethod(ScaMethodType.SMTP_OTP);
        entity.setMethodValue("a@mail.de");
        entity.setStaticTan(staticTan);
        entity.setUsesStaticTan(staticTan != null);
        return entity;
    }

    private ScaUserDataBO scaBO(String id, String methodValue, boolean usesStaticTan, String staticTan) {
        return new ScaUserDataBO(id, ScaMethodTypeBO.SMTP_OTP, methodValue, usesStaticTan, staticTan, true);
    }

    private AccountAccess accountAccess(String iban, String accountId) {
        AccountAccess access = new AccountAccess();
        access.setIban(iban);
        access.setAccountId(accountId);
        access.setAccessType(AccessType.OWNER);
        return access;
    }

    private AccountAccessBO accountAccessBO(String iban, String accountId) {
        return new AccountAccessBO(iban, Currency.getInstance("EUR"), accountId, 100, AccessTypeBO.OWNER);
    }

    private AisConsentBO consentBO() {
        AisConsentBO consent = new AisConsentBO();
        consent.setId(CONSENT_ID);
        return consent;
    }
}
