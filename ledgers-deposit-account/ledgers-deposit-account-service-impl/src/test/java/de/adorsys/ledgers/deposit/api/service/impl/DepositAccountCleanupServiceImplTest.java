/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.cleanup.DepositAccountCleanupRepository;
import de.adorsys.ledgers.cleanup.exception.CleanupModuleException;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountBO;
import de.adorsys.ledgers.deposit.api.service.DepositAccountService;
import de.adorsys.ledgers.postings.api.domain.LedgerAccountBO;
import de.adorsys.ledgers.postings.api.service.LedgerService;
import de.adorsys.ledgers.util.exception.DepositErrorCode;
import de.adorsys.ledgers.util.exception.DepositModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepositAccountCleanupServiceImplTest {
    private static final String ACCOUNT_ID = "account-id";
    private static final String LINKED_LEDGER_ACCOUNT_ID = "linked-ledger-account-id";
    private static final String LEDGER_ACCOUNT_ID = "ledger-account-id";
    private static final String BRANCH_ID = "branch-id";
    private static final String USER_ID = "user-id";
    private static final String CLEANUP_DEV_MSG = "Statement failed at db level";

    @Mock
    private DepositAccountService depositAccountService;
    @Mock
    private DepositAccountCleanupRepository depositAccountCleanupRepository;
    @Mock
    private LedgerService ledgerService;

    @InjectMocks
    private DepositAccountCleanupServiceImpl service;

    @Test
    @DisplayName("should delete postings of the ledger account linked to the deposit account when deleting transactions")
    void shouldDeletePostingsOfLinkedLedgerAccountWhenDeletingTransactions() throws CleanupModuleException {
        DepositAccountBO account = new DepositAccountBO();
        account.setLinkedAccounts(LINKED_LEDGER_ACCOUNT_ID);
        when(depositAccountService.getAccountById(ACCOUNT_ID)).thenReturn(account);
        LedgerAccountBO ledgerAccount = new LedgerAccountBO();
        ledgerAccount.setId(LEDGER_ACCOUNT_ID);
        when(ledgerService.findLedgerAccountById(LINKED_LEDGER_ACCOUNT_ID)).thenReturn(ledgerAccount);

        service.deleteTransactions(ACCOUNT_ID);

        verify(depositAccountCleanupRepository).deletePostings(LEDGER_ACCOUNT_ID);
    }

    @Test
    @DisplayName("should throw DepositModuleException with COULD_NOT_EXECUTE_STATEMENT when postings deletion fails")
    void shouldThrowDepositModuleExceptionWhenPostingsDeletionFails() throws CleanupModuleException {
        DepositAccountBO account = new DepositAccountBO();
        account.setLinkedAccounts(LINKED_LEDGER_ACCOUNT_ID);
        when(depositAccountService.getAccountById(ACCOUNT_ID)).thenReturn(account);
        when(ledgerService.findLedgerAccountById(LINKED_LEDGER_ACCOUNT_ID)).thenReturn(new LedgerAccountBO());
        doThrow(CleanupModuleException.builder().devMsg(CLEANUP_DEV_MSG).build())
                .when(depositAccountCleanupRepository).deletePostings(any());

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.deleteTransactions(ACCOUNT_ID));

        assertEquals(DepositErrorCode.COULD_NOT_EXECUTE_STATEMENT, exception.getErrorCode());
        assertEquals(CLEANUP_DEV_MSG, exception.getDevMsg());
    }

    @Test
    @DisplayName("should delegate to the cleanup repository when deleting a branch")
    void shouldDelegateToRepositoryWhenDeletingBranch() throws CleanupModuleException {
        service.deleteBranch(BRANCH_ID);

        verify(depositAccountCleanupRepository).deleteBranch(BRANCH_ID);
    }

    @Test
    @DisplayName("should throw DepositModuleException with COULD_NOT_EXECUTE_STATEMENT when branch deletion fails")
    void shouldThrowDepositModuleExceptionWhenBranchDeletionFails() throws CleanupModuleException {
        doThrow(CleanupModuleException.builder().devMsg(CLEANUP_DEV_MSG).build())
                .when(depositAccountCleanupRepository).deleteBranch(anyString());

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.deleteBranch(BRANCH_ID));

        assertEquals(DepositErrorCode.COULD_NOT_EXECUTE_STATEMENT, exception.getErrorCode());
        assertEquals(CLEANUP_DEV_MSG, exception.getDevMsg());
    }

    @Test
    @DisplayName("should delegate to the cleanup repository when deleting a user")
    void shouldDelegateToRepositoryWhenDeletingUser() throws CleanupModuleException {
        service.deleteUser(USER_ID);

        verify(depositAccountCleanupRepository).deleteUser(USER_ID);
    }

    @Test
    @DisplayName("should throw DepositModuleException with COULD_NOT_EXECUTE_STATEMENT when user deletion fails")
    void shouldThrowDepositModuleExceptionWhenUserDeletionFails() throws CleanupModuleException {
        doThrow(CleanupModuleException.builder().devMsg(CLEANUP_DEV_MSG).build())
                .when(depositAccountCleanupRepository).deleteUser(anyString());

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.deleteUser(USER_ID));

        assertEquals(DepositErrorCode.COULD_NOT_EXECUTE_STATEMENT, exception.getErrorCode());
        assertEquals(CLEANUP_DEV_MSG, exception.getDevMsg());
    }

    @Test
    @DisplayName("should delegate to the cleanup repository when deleting an account")
    void shouldDelegateToRepositoryWhenDeletingAccount() throws CleanupModuleException {
        service.deleteAccount(ACCOUNT_ID);

        verify(depositAccountCleanupRepository).deleteAccount(ACCOUNT_ID);
    }

    @Test
    @DisplayName("should throw DepositModuleException with COULD_NOT_EXECUTE_STATEMENT when account deletion fails")
    void shouldThrowDepositModuleExceptionWhenAccountDeletionFails() throws CleanupModuleException {
        doThrow(CleanupModuleException.builder().devMsg(CLEANUP_DEV_MSG).build())
                .when(depositAccountCleanupRepository).deleteAccount(anyString());

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.deleteAccount(ACCOUNT_ID));

        assertEquals(DepositErrorCode.COULD_NOT_EXECUTE_STATEMENT, exception.getErrorCode());
        assertEquals(CLEANUP_DEV_MSG, exception.getDevMsg());
    }

    @Test
    @DisplayName("should pass branch and revert timestamp to the cleanup repository when rolling back a branch")
    void shouldPassBranchAndTimestampWhenRollingBackBranch() throws CleanupModuleException {
        LocalDateTime revertTimestamp = LocalDateTime.of(2020, 1, 2, 3, 4);

        service.rollBackBranch(BRANCH_ID, revertTimestamp);

        verify(depositAccountCleanupRepository).rollBackBranch(BRANCH_ID, revertTimestamp);
    }

    @Test
    @DisplayName("should throw DepositModuleException with COULD_NOT_EXECUTE_STATEMENT when branch rollback fails")
    void shouldThrowDepositModuleExceptionWhenBranchRollbackFails() throws CleanupModuleException {
        LocalDateTime revertTimestamp = LocalDateTime.of(2020, 1, 2, 3, 4);
        doThrow(CleanupModuleException.builder().devMsg(CLEANUP_DEV_MSG).build())
                .when(depositAccountCleanupRepository).rollBackBranch(anyString(), any());

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.rollBackBranch(BRANCH_ID, revertTimestamp));

        assertEquals(DepositErrorCode.COULD_NOT_EXECUTE_STATEMENT, exception.getErrorCode());
        assertEquals(CLEANUP_DEV_MSG, exception.getDevMsg());
    }
}
