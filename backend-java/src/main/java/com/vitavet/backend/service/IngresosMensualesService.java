package com.vitavet.backend.service;

import com.vitavet.backend.dto.IngresosMensualesResponse;
import com.vitavet.backend.model.Pago;
import com.vitavet.backend.repository.PagoRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class IngresosMensualesService {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private final PagoRepository pagos;

    public IngresosMensualesService(PagoRepository pagos) {
        this.pagos = pagos;
    }

    public IngresosMensualesResponse consultar(int year) {
        int currentYear = Year.now(LIMA).getValue();
        if (year < 2000 || year > currentYear) {
            throw new IllegalArgumentException("Selecciona un año entre 2000 y " + currentYear + ".");
        }

        LocalDateTime start = LocalDateTime.of(year, 1, 1, 0, 0);
        LocalDateTime end = start.plusYears(1);
        List<BigDecimal> monthly = new ArrayList<>(12);
        for (int month = 0; month < 12; month++) monthly.add(ZERO);

        Set<Integer> countedPayments = new HashSet<>();
        List<Pago> verifiedPayments = pagos
                .findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
                        "VERIFICADO", start, end);
        for (Pago payment : verifiedPayments) {
            if (payment == null || payment.getIdPago() == null || payment.getFechaVerificacion() == null
                    || payment.getEstado() == null
                    || payment.getMonto() == null || !Double.isFinite(payment.getMonto())) continue;
            if (!"VERIFICADO".equals(payment.getEstado().trim().toUpperCase(Locale.ROOT))) continue;
            if (!countedPayments.add(payment.getIdPago())) continue;

            int monthIndex = payment.getFechaVerificacion().getMonthValue() - 1;
            BigDecimal amount = BigDecimal.valueOf(payment.getMonto()).setScale(2, RoundingMode.HALF_UP);
            monthly.set(monthIndex, monthly.get(monthIndex).add(amount));
        }

        BigDecimal annualTotal = ZERO;
        List<IngresosMensualesResponse.Mes> months = new ArrayList<>(12);
        for (int i = 0; i < monthly.size(); i++) {
            BigDecimal amount = monthly.get(i).setScale(2, RoundingMode.HALF_UP);
            months.add(new IngresosMensualesResponse.Mes(i + 1, amount));
            annualTotal = annualTotal.add(amount);
        }
        return new IngresosMensualesResponse(year, List.copyOf(months), annualTotal);
    }
}
