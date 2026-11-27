package com.vitavet.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class ClinicSchedule {
    private final LocalTime weekdayOpen;
    private final LocalTime weekdayClose;
    private final LocalTime saturdayOpen;
    private final LocalTime saturdayClose;
    private final int intervalMinutes;

    public ClinicSchedule(
            @Value("${vitavet.schedule.weekday-open:09:00}") LocalTime weekdayOpen,
            @Value("${vitavet.schedule.weekday-close:18:00}") LocalTime weekdayClose,
            @Value("${vitavet.schedule.saturday-open:09:00}") LocalTime saturdayOpen,
            @Value("${vitavet.schedule.saturday-close:13:00}") LocalTime saturdayClose,
            @Value("${vitavet.schedule.interval-minutes:30}") int intervalMinutes) {
        this.weekdayOpen = weekdayOpen;
        this.weekdayClose = weekdayClose;
        this.saturdayOpen = saturdayOpen;
        this.saturdayClose = saturdayClose;
        this.intervalMinutes = intervalMinutes;
    }

    public List<LocalTime> candidateStarts(LocalDate date, int durationMinutes) {
        if (date == null || durationMinutes <= 0) return List.of();
        DayOfWeek day = date.getDayOfWeek();
        LocalTime opening;
        LocalTime closing;
        if (day == DayOfWeek.SUNDAY) return List.of();
        if (day == DayOfWeek.SATURDAY) {
            opening = saturdayOpen;
            closing = saturdayClose;
        } else {
            opening = weekdayOpen;
            closing = weekdayClose;
        }
        List<LocalTime> starts = new ArrayList<>();
        for (LocalTime start = opening; !start.plusMinutes(durationMinutes).isAfter(closing);
             start = start.plusMinutes(intervalMinutes)) {
            starts.add(start);
        }
        return starts;
    }

    public boolean isBusinessDay(LocalDate date) {
        return date != null && date.getDayOfWeek() != DayOfWeek.SUNDAY;
    }
}
