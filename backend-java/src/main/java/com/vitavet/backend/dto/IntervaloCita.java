package com.vitavet.backend.dto;

import java.time.LocalTime;

/** Projection for the occupied interval of an appointment and its service duration. */
public interface IntervaloCita {
    LocalTime getHoraInicio();
    Integer getDuracionMinutos();
}
