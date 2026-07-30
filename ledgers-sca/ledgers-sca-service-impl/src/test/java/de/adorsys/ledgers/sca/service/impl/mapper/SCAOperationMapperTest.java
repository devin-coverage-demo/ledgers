/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.sca.service.impl.mapper;

import de.adorsys.ledgers.sca.db.domain.AuthCodeStatus;
import de.adorsys.ledgers.sca.db.domain.OpType;
import de.adorsys.ledgers.sca.db.domain.SCAOperationEntity;
import de.adorsys.ledgers.sca.db.domain.ScaStatus;
import de.adorsys.ledgers.sca.domain.AuthCodeStatusBO;
import de.adorsys.ledgers.sca.domain.OpTypeBO;
import de.adorsys.ledgers.sca.domain.SCAOperationBO;
import de.adorsys.ledgers.sca.domain.ScaStatusBO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SCAOperationMapperTest {
    private static final SCAOperationMapper MAPPER = Mappers.getMapper(SCAOperationMapper.class);

    @Test
    @DisplayName("should return null when there is no sca operation entity to map")
    void toBO_null_entity() {
        assertNull(MAPPER.toBO((SCAOperationEntity) null));
    }

    @Test
    @DisplayName("should copy every persisted attribute of an operation when mapping it to a business object")
    void toBO_full_entity() {
        LocalDateTime created = LocalDateTime.of(2025, 1, 2, 3, 4, 5);
        LocalDateTime statusTime = created.plusMinutes(1);
        SCAOperationEntity entity = new SCAOperationEntity();
        entity.setId("authId");
        entity.setOpId("opId");
        entity.setExternalId("externalId");
        entity.setValiditySeconds(600);
        entity.setAuthCodeHash("hash");
        entity.setStatus(AuthCodeStatus.SENT);
        entity.setHashAlg("HmacSHA256");
        entity.setCreated(created);
        entity.setStatusTime(statusTime);
        entity.setOpType(OpType.CANCEL_PAYMENT);
        entity.setScaMethodId("scaMethodId");
        entity.setFailledCount(2);
        entity.setScaStatus(ScaStatus.UNCONFIRMED);

        SCAOperationBO result = MAPPER.toBO(entity);

        assertEquals("authId", result.getId());
        assertEquals("opId", result.getOpId());
        assertEquals("externalId", result.getExternalId());
        assertEquals(600, result.getValiditySeconds());
        assertEquals("hash", result.getAuthCodeHash());
        assertEquals(AuthCodeStatusBO.SENT, result.getStatus());
        assertEquals("HmacSHA256", result.getHashAlg());
        assertEquals(created, result.getCreated());
        assertEquals(statusTime, result.getStatusTime());
        assertEquals(OpTypeBO.CANCEL_PAYMENT, result.getOpType());
        assertEquals("scaMethodId", result.getScaMethodId());
        assertEquals(2, result.getFailledCount());
        assertEquals(ScaStatusBO.UNCONFIRMED, result.getScaStatus());
        assertNull(result.getTan(), "the tan is never read from the database");
    }

    @Test
    @DisplayName("should leave the sca status unset when the persisted operation has none")
    void toBO_entity_without_sca_status() {
        SCAOperationEntity entity = new SCAOperationEntity();
        entity.setStatus(AuthCodeStatus.INITIATED);
        entity.setOpType(OpType.PAYMENT);

        SCAOperationBO result = MAPPER.toBO(entity);

        assertNull(result.getScaStatus());
    }

    @Test
    @DisplayName("should map every persisted sca status to the business status of the same name")
    void toBO_maps_all_sca_statuses() {
        for (ScaStatus scaStatus : ScaStatus.values()) {
            SCAOperationEntity entity = new SCAOperationEntity();
            entity.setStatus(AuthCodeStatus.INITIATED);
            entity.setOpType(OpType.PAYMENT);
            entity.setScaStatus(scaStatus);

            assertEquals(ScaStatusBO.valueOf(scaStatus.name()), MAPPER.toBO(entity).getScaStatus());
        }
    }

    @Test
    @DisplayName("should convert every auth code status in both directions when the name is known on both sides")
    void authCodeStatus_round_trip() {
        for (AuthCodeStatus status : AuthCodeStatus.values()) {
            AuthCodeStatusBO bo = MAPPER.toBO(status);

            assertEquals(status.name(), bo.name());
            assertEquals(status, MAPPER.toPO(bo));
        }
    }

    @Test
    @DisplayName("should convert every operation type in both directions when the name is known on both sides")
    void opType_round_trip() {
        for (OpType opType : OpType.values()) {
            OpTypeBO bo = MAPPER.toBO(opType);

            assertEquals(opType.name(), bo.name());
            assertEquals(opType, MAPPER.toPO(bo));
        }
    }

    @Test
    @DisplayName("should fail when converting an operation type that has no persistence counterpart")
    void toPO_unknown_op_type() {
        assertThrows(IllegalArgumentException.class, () -> MAPPER.toPO(OpTypeBO.PIIS_CONSENT));
    }
}
