/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.postings.impl.service;

import de.adorsys.ledgers.postings.api.domain.ChartOfAccountBO;
import de.adorsys.ledgers.postings.db.domain.ChartOfAccount;
import de.adorsys.ledgers.postings.db.repository.ChartOfAccountRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers the read operations of {@link ChartOfAccountServiceImpl} and the entity handed to the
 * repository when a new chart of account is created.
 */
@ExtendWith(MockitoExtension.class)
class ChartOfAccountServiceImplBehaviourTest {
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);
    private static final String COA_ID = "coa id";
    private static final String COA_NAME = "coa name";
    private static final String USER = "Mr. Jones";

    @InjectMocks
    private ChartOfAccountServiceImpl service;

    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;

    @Captor
    private ArgumentCaptor<ChartOfAccount> captor;

    @Test
    @DisplayName("should return the mapped chart of account when one exists with the given id")
    void findChartOfAccountsById() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.of(coa()));

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsById(COA_ID);

        // Then
        assertTrue(result.isPresent());
        assertAll(() -> assertEquals(COA_ID, result.get().getId()),
                  () -> assertEquals(COA_NAME, result.get().getName()),
                  () -> assertEquals(DATE_TIME, result.get().getCreated()),
                  () -> assertEquals(USER, result.get().getUserDetails()),
                  () -> assertEquals("short desc", result.get().getShortDesc()),
                  () -> assertEquals("long desc", result.get().getLongDesc()));
    }

    @Test
    @DisplayName("should return an empty optional when no chart of account has the given id")
    void findChartOfAccountsById_not_found() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsById(COA_ID);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should return the mapped chart of account when one exists with the given name")
    void findChartOfAccountsByName() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.of(coa()));

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsByName(COA_NAME);

        // Then
        assertTrue(result.isPresent());
        assertAll(() -> assertEquals(COA_ID, result.get().getId()),
                  () -> assertEquals(COA_NAME, result.get().getName()));
    }

    @Test
    @DisplayName("should return an empty optional when no chart of account has the given name")
    void findChartOfAccountsByName_not_found() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.empty());

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsByName(COA_NAME);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should persist a chart of account with a generated id, a creation time and the submitted descriptions when a new one is created")
    void newChartOfAccount_persists_generated_fields() {
        // Given
        LocalDateTime before = LocalDateTime.now();
        when(chartOfAccountRepo.save(captor.capture())).thenAnswer(i -> i.getArgument(0));
        ChartOfAccountBO input = new ChartOfAccountBO(COA_NAME, COA_ID, DATE_TIME, USER, "short desc", "long desc");

        // When
        service.newChartOfAccount(input);

        // Then
        ChartOfAccount persisted = captor.getValue();
        assertAll(() -> assertNotNull(persisted.getId()),
                  () -> assertNotEquals(COA_ID, persisted.getId(), "the submitted id must not be reused"),
                  () -> assertFalse(persisted.getCreated().isBefore(before), "creation time must be set to now"),
                  () -> assertEquals(USER, persisted.getUserDetails()),
                  () -> assertEquals(COA_NAME, persisted.getName()),
                  () -> assertEquals("short desc", persisted.getShortDesc()),
                  () -> assertEquals("long desc", persisted.getLongDesc()));
        verify(chartOfAccountRepo).save(persisted);
    }

    private ChartOfAccount coa() {
        return new ChartOfAccount(COA_ID, DATE_TIME, USER, "short desc", "long desc", COA_NAME);
    }
}
