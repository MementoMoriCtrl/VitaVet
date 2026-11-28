package com.vitavet.backend.service;

import com.vitavet.backend.dto.HistorialClinicoResponse;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class HistorialClinicoPdfServiceTest {
    @Test
    void generaPdfConDatosRealesMarcadorDemoYNumeracionMultipagina() {
        var rows = java.util.stream.IntStream.range(0, 6).mapToObj(index ->
                new HistorialClinicoResponse.Registro(index + 1, LocalDate.of(2026, 1, 1).plusMonths(index),
                        "Consulta preventiva", "Dra. Valeria Torres", "Buen estado general",
                        "Sin signos de alarma", "Evaluación clínica", "Control según calendario preventivo", index == 0))
                .toList();
        var response = new HistorialClinicoResponse(8, "Milo", "Perro", "Mestizo", 4,
                "Propietario Demo", rows);

        String pdf = new String(new HistorialClinicoPdfService().generar(response), java.nio.charset.StandardCharsets.ISO_8859_1);

        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.contains("HISTORIAL CLÍNICO VETERINARIO"));
        assertTrue(pdf.contains("Propietario: Propietario Demo"));
        assertTrue(pdf.contains("DATO DE DEMOSTRACIÓN ACADÉMICA"));
        assertTrue(pdf.contains("Pagina 1 de 2"));
        assertTrue(pdf.contains("Pagina 2 de 2"));
    }
}
