/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.ChartOfAccountBO;
import de.adorsys.ledgers.postings.db.domain.ChartOfAccount;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChartOfAccountServiceImplLookupTest {
    private static final String COA_ID = "coaId";
    private static final String COA_NAME = "coaName";
    private static final LocalDateTime CREATED = LocalDateTime.of(2020, 1, 2, 3, 4);

    @InjectMocks
    private ChartOfAccountServiceImpl chartOfAccountService;

    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;

    @Test
    void should_return_the_mapped_chart_of_account_when_one_exists_for_the_id() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.of(coa()));

        // When
        Optional<ChartOfAccountBO> result = chartOfAccountService.findChartOfAccountsById(COA_ID);

        // Then
        assertTrue(result.isPresent());
        assertEquals(COA_ID, result.get().getId());
        assertEquals(COA_NAME, result.get().getName());
        assertEquals(CREATED, result.get().getCreated());
        assertEquals("shortDesc", result.get().getShortDesc());
        assertEquals("longDesc", result.get().getLongDesc());
    }

    @Test
    void should_return_empty_optional_when_no_chart_of_account_has_the_id() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());

        // When
        Optional<ChartOfAccountBO> result = chartOfAccountService.findChartOfAccountsById(COA_ID);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void should_return_the_mapped_chart_of_account_when_one_exists_for_the_name() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.of(coa()));

        // When
        Optional<ChartOfAccountBO> result = chartOfAccountService.findChartOfAccountsByName(COA_NAME);

        // Then
        assertTrue(result.isPresent());
        assertEquals(COA_ID, result.get().getId());
        assertEquals(COA_NAME, result.get().getName());
    }

    @Test
    void should_return_empty_optional_when_no_chart_of_account_has_the_name() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.empty());

        // When
        Optional<ChartOfAccountBO> result = chartOfAccountService.findChartOfAccountsByName(COA_NAME);

        // Then
        assertTrue(result.isEmpty());
    }

    @Test
    void should_persist_a_generated_id_and_creation_time_and_discard_the_submitted_ones_when_creating_a_chart_of_account() {
        // Given
        when(chartOfAccountRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        ChartOfAccountBO submitted = new ChartOfAccountBO(COA_NAME, COA_ID, CREATED, "userDetails", "shortDesc", "longDesc");

        // When
        ChartOfAccountBO result = chartOfAccountService.newChartOfAccount(submitted);

        // Then
        ArgumentCaptor<ChartOfAccount> captor = ArgumentCaptor.forClass(ChartOfAccount.class);
        verify(chartOfAccountRepo).save(captor.capture());
        ChartOfAccount persisted = captor.getValue();
        assertNotNull(persisted.getId());
        assertNotEquals(COA_ID, persisted.getId());
        assertNotEquals(CREATED, persisted.getCreated());
        assertNotNull(persisted.getCreated());
        assertEquals(COA_NAME, persisted.getName());
        assertEquals("userDetails", persisted.getUserDetails());
        assertEquals("shortDesc", persisted.getShortDesc());
        assertEquals("longDesc", persisted.getLongDesc());
        assertEquals(persisted.getId(), result.getId());
    }

    private ChartOfAccount coa() {
        return new ChartOfAccount(COA_ID, CREATED, "userDetails", "shortDesc", "longDesc", COA_NAME);
    }
}
