package com.vitavet.backend.dto;

import java.time.LocalTime;

public record HorarioDisponible(LocalTime hora, boolean disponible) {
}
