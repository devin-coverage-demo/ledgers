/*
 * Copyright (c) 2018-2025 adorsys GmbH and Co. KG
 * All rights are reserved.
 */

package de.adorsys.ledgers.deposit.api.service.impl;

import de.adorsys.ledgers.deposit.db.domain.FrequencyCode;
import de.adorsys.ledgers.deposit.db.domain.Payment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExecutionTimeHolderTest {
    private static final LocalDate START_DATE = LocalDate.of(2021, 1, 10);

    @ParameterizedTest(name = "should return {2} as next execution date when frequency is {0} and last execution was {1}")
    @CsvSource({
            "DAILY, 2021-03-10, 2021-03-11",
            "WEEKLY, 2021-03-10, 2021-03-17",
            "EVERYTWOWEEKS, 2021-03-10, 2021-03-24",
            "MONTHLY, 2021-03-10, 2021-04-10",
            "EVERYTWOMONTHS, 2021-03-10, 2021-05-10",
            "QUARTERLY, 2021-03-10, 2021-06-10",
            "SEMIANNUAL, 2021-03-10, 2021-09-10",
            "ANNUAL, 2021-03-10, 2022-03-10"
    })
    void shouldResolveNextExecutionDatePerFrequency(FrequencyCode frequency, LocalDate executedDate, LocalDate expected) {
        Payment payment = payment(frequency, executedDate, null);

        assertEquals(expected, ExecutionTimeHolder.getExecutionDate(payment));
    }

    @Test
    @DisplayName("should apply the requested day of execution when the frequency is monthly or longer")
    void shouldApplyDayOfExecutionWhenFrequencyIsMonthlyOrLonger() {
        Payment payment = payment(FrequencyCode.MONTHLY, LocalDate.of(2021, 3, 10), 25);

        assertEquals(LocalDate.of(2021, 4, 25), ExecutionTimeHolder.getExecutionDate(payment));
    }

    @ParameterizedTest(name = "should ignore the day of execution when frequency is {0}")
    @CsvSource({"DAILY, 2021-03-11", "WEEKLY, 2021-03-17", "EVERYTWOWEEKS, 2021-03-24"})
    void shouldIgnoreDayOfExecutionForShortFrequencies(FrequencyCode frequency, LocalDate expected) {
        Payment payment = payment(frequency, LocalDate.of(2021, 3, 10), 25);

        assertEquals(expected, ExecutionTimeHolder.getExecutionDate(payment));
    }

    @Test
    @DisplayName("should keep the monthly period relative to the start date when an execution was skipped")
    void shouldKeepMonthlyPeriodRelativeToStartDateWhenExecutionWasSkipped() {
        Payment payment = payment(FrequencyCode.MONTHLY, LocalDate.of(2021, 5, 10), null);

        assertEquals(LocalDate.of(2021, 6, 10), ExecutionTimeHolder.getExecutionDate(payment));
    }

    private Payment payment(FrequencyCode frequency, LocalDate executedDate, Integer dayOfExecution) {
        Payment payment = new Payment();
        payment.setFrequency(frequency);
        payment.setStartDate(START_DATE);
        payment.setExecutedDate(executedDate.atStartOfDay());
        payment.setDayOfExecution(dayOfExecution);
        return payment;
    }
}
