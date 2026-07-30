/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.api.domain.BalanceBO;
import de.adorsys.ledgers.deposit.api.domain.BalanceTypeBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountBO;
import de.adorsys.ledgers.deposit.api.domain.DepositAccountDetailsBO;
import de.adorsys.ledgers.deposit.api.service.CurrencyExchangeRatesService;
import de.adorsys.ledgers.deposit.api.service.DepositAccountConfigService;
import de.adorsys.ledgers.deposit.api.service.mappers.TransactionDetailsMapper;
import de.adorsys.ledgers.deposit.db.domain.AccountType;
import de.adorsys.ledgers.deposit.db.domain.AccountUsage;
import de.adorsys.ledgers.deposit.db.domain.DepositAccount;
import de.adorsys.ledgers.deposit.db.repository.DepositAccountRepository;
import de.adorsys.ledgers.postings.api.domain.AccountStmtBO;
import de.adorsys.ledgers.postings.api.domain.LedgerBO;
import de.adorsys.ledgers.postings.api.domain.PostingTraceBO;
import de.adorsys.ledgers.postings.api.service.AccountStmtService;
import de.adorsys.ledgers.postings.api.service.LedgerService;
import de.adorsys.ledgers.postings.api.service.PostingService;
import de.adorsys.ledgers.util.exception.DepositErrorCode;
import de.adorsys.ledgers.util.exception.DepositModuleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepositAccountServiceImplBranchTest {
    private static final String ACCOUNT_ID = "account-id";
    private static final String LINKED_ACCOUNT = "linked";
    private static final String BRANCH = "branch";
    private static final String IBAN = "DE91100000000123456789";
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final LocalDateTime NOW = LocalDateTime.now();

    @Mock
    private DepositAccountRepository depositAccountRepository;
    @Mock
    private LedgerService ledgerService;
    @Mock
    private DepositAccountConfigService depositAccountConfigService;
    @Mock
    private PostingService postingService;
    @Mock
    private TransactionDetailsMapper transactionDetailsMapper;
    @Mock
    private AccountStmtService accountStmtService;
    @Mock
    private CurrencyExchangeRatesService exchangeRatesService;

    @InjectMocks
    private DepositAccountServiceImpl service;

    @Test
    @DisplayName("should reject a negative credit limit with UNSUPPORTED_CREDIT_LIMIT and leave the account untouched when changing the credit limit")
    void shouldRejectNegativeCreditLimitWhenChangingCreditLimit() {
        DepositAccount account = depositAccount(BigDecimal.TEN);
        when(depositAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.changeCreditLimit(ACCOUNT_ID, BigDecimal.valueOf(-1)));

        assertEquals(DepositErrorCode.UNSUPPORTED_CREDIT_LIMIT, exception.getErrorCode());
        assertEquals("Credit limit value should be positive or zero", exception.getDevMsg());
        assertEquals(BigDecimal.TEN, account.getCreditLimit());
    }

    @Test
    @DisplayName("should accept a zero credit limit when changing the credit limit")
    void shouldAcceptZeroCreditLimitWhenChangingCreditLimit() {
        DepositAccount account = depositAccount(BigDecimal.TEN);
        when(depositAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(account));

        service.changeCreditLimit(ACCOUNT_ID, BigDecimal.ZERO);

        assertEquals(BigDecimal.ZERO, account.getCreditLimit());
    }

    @Test
    @DisplayName("should not create an account when the requested credit limit is negative")
    void shouldNotCreateAccountWhenCreditLimitIsNegative() {
        DepositAccountBO accountBO = DepositAccountBO.builder()
                                             .iban(IBAN)
                                             .currency(EUR)
                                             .creditLimit(BigDecimal.valueOf(-0.01))
                                             .build();
        when(depositAccountRepository.findByIbanAndCurrency(IBAN, "EUR")).thenReturn(Optional.empty());

        DepositModuleException exception = assertThrows(DepositModuleException.class, () -> service.createNewAccount(accountBO, "System", BRANCH));

        assertEquals(DepositErrorCode.UNSUPPORTED_CREDIT_LIMIT, exception.getErrorCode());
        verify(depositAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should query both blocked and unblocked accounts when no blocked filter is given")
    void shouldQueryBlockedAndUnblockedAccountsWhenNoFilterGiven() {
        when(depositAccountRepository.findByBranchInAndIbanContainingAndBlockedInAndSystemBlockedFalse(
                List.of(BRANCH), IBAN, List.of(true, false), Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(depositAccount(BigDecimal.ZERO))));

        Page<DepositAccountBO> result = service.findByBranchIdsAndMultipleParams(List.of(BRANCH), IBAN, null, Pageable.unpaged());

        assertEquals(1, result.getTotalElements());
        assertEquals(IBAN, result.getContent().get(0).getIban());
    }

    @Test
    @DisplayName("should query only blocked accounts when the blocked filter is set")
    void shouldQueryOnlyBlockedAccountsWhenFilterIsSet() {
        when(depositAccountRepository.findByBranchInAndIbanContainingAndBlockedInAndSystemBlockedFalse(
                List.of(BRANCH), IBAN, List.of(true), Pageable.unpaged()))
                .thenReturn(new PageImpl<>(Collections.emptyList()));

        Page<DepositAccountBO> result = service.findByBranchIdsAndMultipleParams(List.of(BRANCH), IBAN, true, Pageable.unpaged());

        assertEquals(0, result.getTotalElements());
    }

    @Test
    @DisplayName("should take last change date and last committed transaction from the youngest posting when the statement has one")
    void shouldTakeLastChangeFromYoungestPostingWhenStatementHasOne() {
        PostingTraceBO youngest = new PostingTraceBO();
        youngest.setSrcPstTime(NOW.minusDays(1));
        youngest.setSrcPstId("posting-id");
        when(depositAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(depositAccount(BigDecimal.ZERO)));
        when(depositAccountConfigService.getLedger()).thenReturn("ledger");
        when(ledgerService.findLedgerByName("ledger")).thenReturn(Optional.of(new LedgerBO("ledger", null)));
        when(accountStmtService.readStmt(any(), eq(NOW))).thenReturn(accountStmt(youngest));

        DepositAccountDetailsBO result = service.getAccountDetailsById(ACCOUNT_ID, NOW, true);

        BalanceBO interim = balanceOfType(result, BalanceTypeBO.INTERIM_AVAILABLE);
        assertEquals(NOW.minusDays(1), interim.getLastChangeDateTime());
        assertEquals("posting-id", interim.getLastCommittedTransaction());
    }

    @Test
    @DisplayName("should fall back to the statement posting time and report no committed transaction when there is no youngest posting")
    void shouldFallBackToStatementTimeWhenNoYoungestPosting() {
        when(depositAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(depositAccount(BigDecimal.ZERO)));
        when(depositAccountConfigService.getLedger()).thenReturn("ledger");
        when(ledgerService.findLedgerByName("ledger")).thenReturn(Optional.of(new LedgerBO("ledger", null)));
        when(accountStmtService.readStmt(any(), eq(NOW))).thenReturn(accountStmt(null));

        DepositAccountDetailsBO result = service.getAccountDetailsById(ACCOUNT_ID, NOW, true);

        BalanceBO closing = balanceOfType(result, BalanceTypeBO.CLOSING_BOOKED);
        assertEquals(NOW, closing.getLastChangeDateTime());
        assertNull(closing.getLastCommittedTransaction());
    }

    @Test
    @DisplayName("should return no balances when account details are requested without balances")
    void shouldReturnNoBalancesWhenRequestedWithoutBalances() {
        when(depositAccountRepository.findById(ACCOUNT_ID)).thenReturn(Optional.of(depositAccount(BigDecimal.ZERO)));

        DepositAccountDetailsBO result = service.getAccountDetailsById(ACCOUNT_ID, NOW, false);

        assertEquals(Collections.emptyList(), result.getBalances());
        verify(accountStmtService, never()).readStmt(any(), any());
    }

    private BalanceBO balanceOfType(DepositAccountDetailsBO details, BalanceTypeBO type) {
        return details.getBalances().stream()
                       .filter(b -> b.getBalanceType() == type)
                       .findFirst()
                       .orElseThrow(() -> new AssertionError("No balance of type " + type));
    }

    private AccountStmtBO accountStmt(PostingTraceBO youngestPst) {
        AccountStmtBO stmt = new AccountStmtBO();
        stmt.setPstTime(NOW);
        stmt.setTotalCredit(BigDecimal.valueOf(100));
        stmt.setTotalDebit(BigDecimal.valueOf(40));
        stmt.setYoungestPst(youngestPst);
        return stmt;
    }

    private DepositAccount depositAccount(BigDecimal creditLimit) {
        return new DepositAccount(ACCOUNT_ID, IBAN, "msisdn", "EUR", "name", "displayName", "product", null,
                                  AccountType.CASH, "bic", LINKED_ACCOUNT, AccountUsage.PRIV, "details", false, false, NOW, creditLimit);
    }
}
