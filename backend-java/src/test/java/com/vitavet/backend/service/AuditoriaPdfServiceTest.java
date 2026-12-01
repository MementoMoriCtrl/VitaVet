package com.vitavet.backend.service;

import com.vitavet.backend.dto.AuditoriaResponse;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class AuditoriaPdfServiceTest {
    @Test
    void generaPdfPaginadoConResumenYNumeracion() {
        var items = IntStream.rangeClosed(1, 90).mapToObj(id -> new AuditoriaResponse((long) id,
                4, "Ana Ejemplo", LocalDateTime.of(2026, 11, 30, 10, 0), "CITAS", "CANCELAR",
                "Se canceló una cita.", "Cita", String.valueOf(id),
                id % 2 == 0 ? ResultadoAuditoria.EXITOSA : ResultadoAuditoria.FALLIDA, null, null)).toList();

        byte[] pdf = new AuditoriaPdfService().generar(items, LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30), "Administradora VitaVet");
        String content = new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1);

        assertTrue(content.startsWith("%PDF-1.4"));
        assertTrue(content.contains("Resumen: 90 actividades"));
        assertTrue(content.contains("Pagina 1 de 3"));
        assertTrue(content.contains("Pagina 3 de 3"));
        assertTrue(content.endsWith("%%EOF"));
    }
}
