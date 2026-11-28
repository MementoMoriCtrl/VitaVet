package com.vitavet.backend.dto;

import java.math.BigDecimal;
import java.util.List;

public record IngresosMensualesResponse(int anio, List<Mes> meses, BigDecimal totalAnual) {
    public record Mes(int mes, BigDecimal monto) { }
}
