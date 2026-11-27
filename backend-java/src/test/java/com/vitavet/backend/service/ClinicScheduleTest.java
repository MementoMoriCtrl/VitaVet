package com.vitavet.backend.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class ClinicScheduleTest {
    private final ClinicSchedule schedule = new ClinicSchedule(
            LocalTime.of(9, 0), LocalTime.of(18, 0),
            LocalTime.of(9, 0), LocalTime.of(13, 0), 30);

    @Test
    void createsWeekdayStartsEveryThirtyMinutesAndHonorsDurationAndClosing() {
        var starts = schedule.candidateStarts(LocalDate.of(2026, 11, 23), 50);

        assertEquals(LocalTime.of(9, 0), starts.getFirst());
        assertEquals(LocalTime.of(17, 0), starts.getLast());
        assertFalse(starts.contains(LocalTime.of(17, 30)));
        assertEquals(17, starts.size());
    }

    @Test
    void saturdayHasShorterHoursAndSundayHasNoStarts() {
        assertEquals(LocalTime.of(12, 0), schedule.candidateStarts(LocalDate.of(2026, 11, 28), 50).getLast());
        assertTrue(schedule.candidateStarts(LocalDate.of(2026, 11, 29), 30).isEmpty());
    }
}
