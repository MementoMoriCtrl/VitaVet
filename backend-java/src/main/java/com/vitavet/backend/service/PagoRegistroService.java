package com.vitavet.backend.service;

import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.Pago;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.PagoRepository;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.security.JwtIdentity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

@Service
public class PagoRegistroService {
    private final CitaRepository citas;
    private final PagoRepository pagos;
    private final ServicioRepository servicios;
    private final PagoComprobanteStorage storage;

    public PagoRegistroService(CitaRepository citas, PagoRepository pagos, ServicioRepository servicios,
                               PagoComprobanteStorage storage) {
        this.citas = citas;
        this.pagos = pagos;
        this.servicios = servicios;
        this.storage = storage;
    }

    @Transactional
    public Pago registrar(Integer citaId, String modalidad, String metodo, String numeroOperacion,
                          MultipartFile comprobante, Jwt jwt) {
        Cita cita = citas.findByIdForUpdate(citaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la cita."));
        if (!JwtIdentity.isAdmin(jwt)
                && !citas.existsByIdCitaAndUsuarioId(citaId, JwtIdentity.userId(jwt))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la cita o no te pertenece.");
        }
        String normalizedMode = modalidad == null ? "" : modalidad.trim().toLowerCase(Locale.ROOT);
        String normalizedMethod = metodo == null ? "" : metodo.trim().toLowerCase(Locale.ROOT);
        boolean wallet = normalizedMode.equals("online") &&
                (normalizedMethod.equals("yape") || normalizedMethod.equals("plin"));
        boolean cardRequest = normalizedMode.equals("online") && normalizedMethod.equals("tarjeta");
        boolean clinic = normalizedMode.equals("presencial") && normalizedMethod.equals("efectivo");
        if (!wallet && !cardRequest && !clinic) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona Yape, Plin, tarjeta o pago presencial en efectivo.");
        }
        String operation = numeroOperacion == null ? "" : numeroOperacion.trim();
        if (wallet && (operation.isEmpty() || operation.length() > 80)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresa un número de operación de hasta 80 caracteres.");
        }
        if (cardRequest && (!operation.isEmpty() || comprobante != null && !comprobante.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No se deben enviar datos de tarjeta al servidor. VitaVet no procesa cobros con tarjeta.");
        }
        if (clinic && (comprobante != null && !comprobante.isEmpty() || !operation.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El pago presencial no debe incluir datos de operación digital.");
        }

        Pago existing = pagos.findByIdCita(citaId).orElse(null);
        if (existing != null) {
            if (isUnconfiguredPending(existing)) {
                existing.setModalidad(normalizedMode);
                existing.setMetodo(normalizedMethod);
                existing.setNumeroOperacion(wallet ? operation : null);
                existing.setFechaPago(LocalDateTime.now());
                if (wallet) existing.setComprobanteRef(storage.store(comprobante).reference());
                return pagos.save(existing);
            }
            if (clinic && Objects.equals(existing.getModalidad(), normalizedMode)
                    && Objects.equals(existing.getMetodo(), normalizedMethod)
                    && existing.getNumeroOperacion() == null) return existing;
            if (cardRequest && Objects.equals(existing.getModalidad(), normalizedMode)
                    && Objects.equals(existing.getMetodo(), normalizedMethod)
                    && existing.getNumeroOperacion() == null && existing.getComprobanteRef() == null) return existing;
            if (wallet && "RECHAZADO".equalsIgnoreCase(existing.getEstado())) {
                // The schema has only one current payment row per appointment. Keep its identity,
                // replace the current receipt, and reset the verification fields for a new review.
                PagoComprobanteStorage.StoredImage stored = storage.store(comprobante);
                existing.setModalidad(normalizedMode);
                existing.setMetodo(normalizedMethod);
                existing.setNumeroOperacion(operation);
                existing.setComprobanteRef(stored.reference());
                existing.setFechaPago(LocalDateTime.now());
                existing.setFechaVerificacion(null);
                existing.setMotivoRechazo(null);
                existing.setEstado("Pendiente");
                return pagos.save(existing);
            }
            if (wallet && Objects.equals(existing.getModalidad(), normalizedMode)
                    && Objects.equals(existing.getMetodo(), normalizedMethod)
                    && Objects.equals(existing.getNumeroOperacion(), operation)
                    && existing.getComprobanteRef() != null) return existing;
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cita ya tiene un pago registrado.");
        }

        Pago pago = new Pago();
        pago.setIdCita(citaId);
        pago.setModalidad(normalizedMode);
        pago.setMetodo(normalizedMethod);
        pago.setMonto(importeServicio(cita.getIdServicio()));
        // Reuses the database's existing short state; receiptRef distinguishes online verification in the UI.
        // Reuse the existing persisted state for schema compatibility; the receipt
        // reference distinguishes online verification from an unpaid clinic payment.
        pago.setEstado("Pendiente");
        pago.setNumeroOperacion(wallet ? operation : null);
        pago.setFechaPago(LocalDateTime.now());
        pago = pagos.saveAndFlush(pago);
        if (wallet) {
            PagoComprobanteStorage.StoredImage stored = storage.store(comprobante);
            pago.setComprobanteRef(stored.reference());
        }
        return pagos.save(pago);
    }

    @Transactional
    public Pago registrarPendienteAdministrativo(Integer citaId, Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo ADMIN puede registrar citas para otros clientes.");
        }
        Cita cita = citas.findByIdForUpdate(citaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la cita."));
        Pago existing = pagos.findByIdCita(citaId).orElse(null);
        if (existing != null) return existing;

        Pago payment = new Pago();
        payment.setIdCita(citaId);
        payment.setModalidad("online");
        payment.setMonto(importeServicio(cita.getIdServicio()));
        payment.setEstado("Pendiente");
        payment.setFechaPago(LocalDateTime.now());
        return pagos.save(payment);
    }

    @Transactional
    public void actualizarImportePendiente(Integer citaId, Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo ADMIN puede modificar esta cita.");
        }
        Cita cita = citas.findByIdForUpdate(citaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la cita."));
        Pago existing = pagos.findByIdCita(citaId).orElse(null);
        if (existing == null || existing.getIdPago() == null) return;
        Pago payment = pagos.findByIdForUpdate(existing.getIdPago()).orElse(existing);
        if (!isUnpaidWithoutProof(payment)) return;
        payment.setMonto(importeServicio(cita.getIdServicio()));
        pagos.save(payment);
    }

    private double importeServicio(Integer idServicio) {
        Servicio servicio = servicios.findById(idServicio)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No se encontró el servicio de la cita."));
        if (servicio.getPrecio() == null || !Double.isFinite(servicio.getPrecio()) || servicio.getPrecio() < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El servicio no tiene un importe válido.");
        }
        return BigDecimal.valueOf(servicio.getPrecio()).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static boolean isUnconfiguredPending(Pago payment) {
        return payment != null && "PENDIENTE".equalsIgnoreCase(payment.getEstado())
                && (payment.getModalidad() == null || "online".equalsIgnoreCase(payment.getModalidad()))
                && payment.getMetodo() == null
                && payment.getNumeroOperacion() == null && payment.getComprobanteRef() == null
                && payment.getFechaVerificacion() == null && payment.getMotivoRechazo() == null;
    }

    private static boolean isUnpaidWithoutProof(Pago payment) {
        return "PENDIENTE".equalsIgnoreCase(payment.getEstado())
                && payment.getNumeroOperacion() == null && payment.getComprobanteRef() == null
                && payment.getFechaVerificacion() == null && payment.getMotivoRechazo() == null;
    }
}
