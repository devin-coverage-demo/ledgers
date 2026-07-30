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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Complements {@link ChartOfAccountServiceImplTest} by covering both lookups and by asserting
 * what is actually handed over to the repository on creation.
 */
@ExtendWith(MockitoExtension.class)
class ChartOfAccountServiceImplLookupTest {
    private static final String COA_ID = "coaId";
    private static final String COA_NAME = "coaName";
    private static final String USER = "Mr. Jones";
    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2019, 1, 2, 3, 4);

    @InjectMocks
    private ChartOfAccountServiceImpl service;

    @Mock
    private ChartOfAccountRepository chartOfAccountRepo;

    @Captor
    private ArgumentCaptor<ChartOfAccount> coaCaptor;

    @Test
    @DisplayName("should return an empty optional when no chart of account has the given id")
    void should_return_empty_optional_when_coa_id_is_unknown() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.empty());

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsById(COA_ID);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should return an empty optional when no chart of account has the given name")
    void should_return_empty_optional_when_coa_name_is_unknown() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.empty());

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsByName(COA_NAME);

        // Then
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("should map all persisted fields onto the business object when a chart of account is found by id")
    void should_map_persisted_fields_when_coa_is_found_by_id() {
        // Given
        when(chartOfAccountRepo.findById(COA_ID)).thenReturn(Optional.of(coa()));

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsById(COA_ID);

        // Then
        assertTrue(result.isPresent());
        ChartOfAccountBO found = result.get();
        assertEquals(COA_ID, found.getId());
        assertEquals(COA_NAME, found.getName());
        assertEquals(USER, found.getUserDetails());
        assertEquals("short", found.getShortDesc());
        assertEquals("long", found.getLongDesc());
        assertEquals(DATE_TIME, found.getCreated());
    }

    @Test
    @DisplayName("should map all persisted fields onto the business object when a chart of account is found by name")
    void should_map_persisted_fields_when_coa_is_found_by_name() {
        // Given
        when(chartOfAccountRepo.findOptionalByName(COA_NAME)).thenReturn(Optional.of(coa()));

        // When
        Optional<ChartOfAccountBO> result = service.findChartOfAccountsByName(COA_NAME);

        // Then
        assertTrue(result.isPresent());
        assertEquals(COA_ID, result.get().getId());
        assertEquals(COA_NAME, result.get().getName());
    }

    @Test
    @DisplayName("should persist a chart of account with a freshly generated id and creation time when creating one")
    void should_persist_generated_id_and_creation_time_when_creating_coa() {
        // Given
        when(chartOfAccountRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        // When
        service.newChartOfAccount(new ChartOfAccountBO(COA_NAME, "clientSuppliedId", DATE_TIME, USER, "short", "long"));

        // Then
        verify(chartOfAccountRepo).save(coaCaptor.capture());
        ChartOfAccount saved = coaCaptor.getValue();
        assertNotNull(saved.getId());
        assertNotEquals("clientSuppliedId", saved.getId());
        assertNotNull(saved.getCreated());
        assertNotEquals(DATE_TIME, saved.getCreated());
        assertEquals(COA_NAME, saved.getName());
        assertEquals(USER, saved.getUserDetails());
        assertEquals("short", saved.getShortDesc());
        assertEquals("long", saved.getLongDesc());
    }

    @Test
    @DisplayName("should return the persisted instance rather than the submitted one when creating a chart of account")
    void should_return_persisted_instance_when_creating_coa() {
        // Given
        ChartOfAccount persisted = new ChartOfAccount("persistedId", DATE_TIME, "persistedUser", "short", "long", "persistedName");
        when(chartOfAccountRepo.save(any())).thenReturn(persisted);

        // When
        ChartOfAccountBO result = service.newChartOfAccount(new ChartOfAccountBO(COA_NAME, COA_ID, DATE_TIME, USER, "short", "long"));

        // Then
        assertEquals("persistedId", result.getId());
        assertEquals("persistedName", result.getName());
        assertEquals("persistedUser", result.getUserDetails());
    }

    private ChartOfAccount coa() {
        return new ChartOfAccount(COA_ID, DATE_TIME, USER, "short", "long", COA_NAME);
    }
}
