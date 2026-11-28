package com.vitavet.backend.dto;

import java.time.LocalDate;

public record HistorialClinicoUpdateRequest(
        LocalDate fechaAtencion,
        String motivoConsulta,
        String veterinario,
        String evaluacionGeneral,
        String observacionesClinicas,
        String tratamientoProcedimiento,
        String recomendacionesSeguimiento) { }
