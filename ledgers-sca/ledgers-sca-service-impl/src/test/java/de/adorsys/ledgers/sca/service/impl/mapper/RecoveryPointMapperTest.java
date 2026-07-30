/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl.mapper;

import de.adorsys.ledgers.sca.db.domain.RecoveryPointEntity;
import de.adorsys.ledgers.sca.domain.RecoveryPointBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecoveryPointMapperTest {
    private static final LocalDateTime ROLL_BACK_TIME = LocalDateTime.of(2025, 3, 4, 5, 6, 7);
    private static final RecoveryPointMapper MAPPER = Mappers.getMapper(RecoveryPointMapper.class);

    @Test
    @DisplayName("should return null when there is no recovery point to map")
    void mapping_null_sources() {
        assertNull(MAPPER.toBO(null));
        assertNull(MAPPER.toBOs(null));
        assertNull(MAPPER.toEntity(null));
    }

    @Test
    @DisplayName("should return an empty list when no recovery points were found for a branch")
    void toBOs_empty_list() {
        List<RecoveryPointBO> result = MAPPER.toBOs(Collections.emptyList());

        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("should copy id, description, rollback time and branch when mapping an entity to a business object")
    void toBO_full_entity() {
        RecoveryPointBO result = MAPPER.toBO(entity());

        assertEquals(5L, result.getId());
        assertEquals("point description", result.getDescription());
        assertEquals(ROLL_BACK_TIME, result.getRollBackTime());
        assertEquals("branchId", result.getBranchId());
    }

    @Test
    @DisplayName("should map each element when a list of recovery points is mapped")
    void toBOs_maps_each_element() {
        List<RecoveryPointBO> result = MAPPER.toBOs(List.of(entity(), entity()));

        assertEquals(2, result.size());
        assertEquals(MAPPER.toBO(entity()), result.get(0));
        assertEquals(MAPPER.toBO(entity()), result.get(1));
    }

    @Test
    @DisplayName("should copy id, description, rollback time and branch when mapping a business object to an entity")
    void toEntity_full_bo() {
        RecoveryPointBO bo = new RecoveryPointBO();
        bo.setId(7L);
        bo.setDescription("to persist");
        bo.setRollBackTime(ROLL_BACK_TIME);
        bo.setBranchId("branchId");

        RecoveryPointEntity result = MAPPER.toEntity(bo);

        assertEquals(7L, result.getId());
        assertEquals("to persist", result.getDescription());
        assertEquals(ROLL_BACK_TIME, result.getRollBackTime());
        assertEquals("branchId", result.getBranchId());
    }

    private RecoveryPointEntity entity() {
        RecoveryPointEntity entity = new RecoveryPointEntity();
        entity.setId(5L);
        entity.setDescription("point description");
        entity.setRollBackTime(ROLL_BACK_TIME);
        entity.setBranchId("branchId");
        return entity;
    }
}
