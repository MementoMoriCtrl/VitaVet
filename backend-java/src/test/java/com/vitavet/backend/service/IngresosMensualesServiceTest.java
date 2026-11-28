package com.vitavet.backend.service;

import com.vitavet.backend.model.Pago;
import com.vitavet.backend.repository.PagoRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;

class IngresosMensualesServiceTest {
    private final PagoRepository pagos = mock(PagoRepository.class);
    private final IngresosMensualesService service = new IngresosMensualesService(pagos);

    @Test
    void sumaVerificadosDeDistintosClientesPorMesYNoDuplicaUnMismoPago() {
        when(pagos.findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
                eq("VERIFICADO"), any(), any())).thenReturn(List.of(
                // Distinct appointment IDs represent payments belonging to separate clients.
                payment(101, 310, "VERIFICADO", 45.50, LocalDateTime.of(2025, 2, 4, 10, 0)),
                payment(102, 680, "verificado", 30.00, LocalDateTime.of(2025, 2, 21, 14, 0)),
                payment(103, 810, "PENDIENTE", 200.00, LocalDateTime.of(2025, 2, 22, 9, 0)),
                payment(104, 920, "RECHAZADO", 300.00, LocalDateTime.of(2025, 3, 1, 9, 0)),
                payment(105, 1050, "VERIFICADO", 12.75, LocalDateTime.of(2025, 12, 31, 23, 59)),
                payment(106, 1110, "PAGADO", 500.00, LocalDateTime.of(2025, 2, 25, 9, 0)),
                payment(101, 310, "VERIFICADO", 999.00, LocalDateTime.of(2025, 2, 4, 10, 0))));

        var result = service.consultar(2025);

        assertEquals(12, result.meses().size());
        assertEquals(2025, result.anio());
        assertEquals("75.50", result.meses().get(1).monto().toPlainString());
        assertEquals("0.00", result.meses().get(2).monto().toPlainString());
        assertEquals("12.75", result.meses().get(11).monto().toPlainString());
        assertEquals("88.25", result.totalAnual().toPlainString());
        verify(pagos).findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
                eq("VERIFICADO"), eq(LocalDateTime.of(2025, 1, 1, 0, 0)),
                eq(LocalDateTime.of(2026, 1, 1, 0, 0)));
    }

    private static Pago payment(int id, int appointmentId, String state, double amount, LocalDateTime verifiedAt) {
        Pago payment = new Pago();
        payment.setIdPago(id);
        payment.setIdCita(appointmentId);
        payment.setEstado(state);
        payment.setMonto(amount);
        payment.setFechaVerificacion(verifiedAt);
        return payment;
    }
}
