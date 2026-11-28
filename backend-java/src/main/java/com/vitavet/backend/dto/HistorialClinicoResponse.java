package com.vitavet.backend.dto;

import java.time.LocalDate;
import java.util.List;

public record HistorialClinicoResponse(
        Integer idMascota, String nombreMascota, String tipo, String raza, Integer edad,
        String propietario, List<Registro> registros) {
    public record Registro(Integer id, LocalDate fechaAtencion, String motivoConsulta,
                           String veterinario, String evaluacionGeneral, String observacionesClinicas,
                           String tratamientoProcedimiento, String recomendacionesSeguimiento,
                           boolean demostracion) { }
}
