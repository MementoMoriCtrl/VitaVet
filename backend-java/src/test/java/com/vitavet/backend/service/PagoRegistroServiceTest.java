package com.vitavet.backend.service;

import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.Pago;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.PagoRepository;
import com.vitavet.backend.repository.ServicioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PagoRegistroServiceTest {
    private final CitaRepository citas = mock(CitaRepository.class);
    private final PagoRepository pagos = mock(PagoRepository.class);
    private final ServicioRepository servicios = mock(ServicioRepository.class);
    private final PagoComprobanteStorage storage = mock(PagoComprobanteStorage.class);
    private final PagoRegistroService service = new PagoRegistroService(citas, pagos, servicios, storage);
    private final Jwt client = Jwt.withTokenValue("test-token").header("alg", "none")
            .subject("8").claim("rol", "CLIENTE").build();
    private final Jwt admin = Jwt.withTokenValue("admin-token").header("alg", "none")
            .subject("6").claim("rol", "ADMIN").build();

    @Test
    void adminCreaPagoPendienteConPrecioDelServicioSinMetodoNiComprobanteYReintentoEsIdempotente() {
        Cita appointment = new Cita();
        appointment.setIdCita(70);
        appointment.setIdServicio(5);
        Servicio catalogService = new Servicio();
        catalogService.setPrecio(87.50);
        Pago saved = new Pago();
        saved.setIdPago(90);
        saved.setIdCita(70);
        saved.setEstado("Pendiente");
        saved.setMonto(87.50);
        when(citas.findByIdForUpdate(70)).thenReturn(Optional.of(appointment));
        when(pagos.findByIdCita(70)).thenReturn(Optional.empty(), Optional.of(saved));
        when(servicios.findById(5)).thenReturn(Optional.of(catalogService));
        when(pagos.save(any(Pago.class))).thenAnswer(invocation -> {
            Pago payment = invocation.getArgument(0);
            payment.setIdPago(90);
            return payment;
        });

        Pago first = service.registrarPendienteAdministrativo(70, admin);
        Pago retry = service.registrarPendienteAdministrativo(70, admin);

        assertEquals(90, first.getIdPago());
        assertEquals(70, first.getIdCita());
        assertEquals(87.50, first.getMonto());
        assertEquals("Pendiente", first.getEstado());
        assertEquals("online", first.getModalidad());
        assertNull(first.getMetodo());
        assertNull(first.getNumeroOperacion());
        assertNull(first.getComprobanteRef());
        assertEquals(first.getIdPago(), retry.getIdPago());
        verify(pagos, org.mockito.Mockito.times(1)).save(any(Pago.class));
    }

    @Test
    void clienteNoPuedeCrearPendientesAdministrativosYEdicionNoTocaVerificados() {
        assertThrows(ResponseStatusException.class, () -> service.registrarPendienteAdministrativo(71, client));
        verify(citas, org.mockito.Mockito.never()).findByIdForUpdate(71);

        Cita appointment = new Cita();
        appointment.setIdCita(72);
        appointment.setIdServicio(5);
        Pago verified = new Pago();
        verified.setIdPago(92);
        verified.setIdCita(72);
        verified.setEstado("VERIFICADO");
        verified.setMonto(65.00);
        when(citas.findByIdForUpdate(72)).thenReturn(Optional.of(appointment));
        when(pagos.findByIdCita(72)).thenReturn(Optional.of(verified));
        when(pagos.findByIdForUpdate(92)).thenReturn(Optional.of(verified));

        service.actualizarImportePendiente(72, admin);

        assertEquals(65.00, verified.getMonto());
        verify(pagos, org.mockito.Mockito.never()).save(verified);
        verify(servicios, org.mockito.Mockito.never()).findById(5);
    }

    @Test
    void edicionActualizaSoloElImporteDePagoPendienteSinComprobante() {
        Cita appointment = new Cita();
        appointment.setIdServicio(5);
        Pago pending = new Pago();
        pending.setIdPago(93);
        pending.setIdCita(74);
        pending.setEstado("Pendiente");
        pending.setMonto(65.00);
        Servicio currentService = new Servicio();
        currentService.setPrecio(97.25);
        when(citas.findByIdForUpdate(74)).thenReturn(Optional.of(appointment));
        when(pagos.findByIdCita(74)).thenReturn(Optional.of(pending));
        when(pagos.findByIdForUpdate(93)).thenReturn(Optional.of(pending));
        when(servicios.findById(5)).thenReturn(Optional.of(currentService));
        when(pagos.save(pending)).thenReturn(pending);

        service.actualizarImportePendiente(74, admin);

        assertEquals(97.25, pending.getMonto());
        verify(pagos).save(pending);
    }

    @Test
    void continuarDesdePagoPendienteReutilizaLaFilaYConservaElImporteDelServicio() {
        Cita appointment = new Cita();
        Pago pending = new Pago();
        pending.setIdPago(94);
        pending.setIdCita(73);
        pending.setModalidad("online");
        pending.setEstado("Pendiente");
        pending.setMonto(87.50);
        when(citas.findByIdForUpdate(73)).thenReturn(Optional.of(appointment));
        when(citas.existsByIdCitaAndUsuarioId(73, 8)).thenReturn(true);
        when(pagos.findByIdCita(73)).thenReturn(Optional.of(pending));
        when(storage.store(any())).thenReturn(new PagoComprobanteStorage.StoredImage(
                "pending-proof.png", new byte[]{1}, "image/png"));
        when(pagos.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var proof = new org.springframework.mock.web.MockMultipartFile(
                "comprobante", "proof.png", "image/png", new byte[]{1});

        Pago updated = service.registrar(73, "online", "plin", "OP-73", proof, client);

        assertEquals(94, updated.getIdPago());
        assertEquals("online", updated.getModalidad());
        assertEquals(87.50, updated.getMonto());
        assertEquals("plin", updated.getMetodo());
        assertEquals("Pendiente", updated.getEstado());
        assertEquals("pending-proof.png", updated.getComprobanteRef());
        verify(pagos, org.mockito.Mockito.never()).saveAndFlush(any(Pago.class));
    }

    @Test
    void reenvioTrasRechazoActualizaPagoExistenteYLoDevuelveAPendiente() {
        Cita cita = new Cita();
        cita.setIdCita(31);
        Pago rejected = new Pago();
        rejected.setIdPago(41);
        rejected.setIdCita(31);
        rejected.setModalidad("online");
        rejected.setMetodo("yape");
        rejected.setNumeroOperacion("OP-OLD");
        rejected.setComprobanteRef("old-reference.png");
        rejected.setEstado("RECHAZADO");
        rejected.setMotivoRechazo("Imagen ilegible");
        rejected.setFechaVerificacion(java.time.LocalDateTime.now());

        when(citas.findByIdForUpdate(31)).thenReturn(Optional.of(cita));
        when(citas.existsByIdCitaAndUsuarioId(31, 8)).thenReturn(true);
        when(pagos.findByIdCita(31)).thenReturn(Optional.of(rejected));
        when(storage.store(any())).thenReturn(new PagoComprobanteStorage.StoredImage(
                "new-reference.png", new byte[]{1}, "image/png"));
        when(pagos.save(rejected)).thenReturn(rejected);

        Pago result = service.registrar(31, "online", "plin", "OP-NEW",
                new org.springframework.mock.web.MockMultipartFile("comprobante", "new.png", "image/png", new byte[]{1}), client);

        assertEquals(41, result.getIdPago());
        assertEquals("Pendiente", result.getEstado());
        assertEquals("plin", result.getMetodo());
        assertEquals("OP-NEW", result.getNumeroOperacion());
        assertEquals("new-reference.png", result.getComprobanteRef());
        assertNull(result.getFechaVerificacion());
        assertNull(result.getMotivoRechazo());
        verify(pagos).save(rejected);
    }

    @Test
    void reintentoDePagoPresencialDevuelveElRegistroSinCrearOtro() {
        Cita cita = new Cita();
        Pago existing = new Pago();
        existing.setIdPago(42);
        existing.setIdCita(32);
        existing.setModalidad("presencial");
        existing.setMetodo("efectivo");
        existing.setNumeroOperacion(null);
        existing.setEstado("Pendiente");
        when(citas.findByIdForUpdate(32)).thenReturn(Optional.of(cita));
        when(citas.existsByIdCitaAndUsuarioId(32, 8)).thenReturn(true);
        when(pagos.findByIdCita(32)).thenReturn(Optional.of(existing));

        Pago result = service.registrar(32, "presencial", "efectivo", "", null, client);

        assertEquals(42, result.getIdPago());
        verify(pagos, org.mockito.Mockito.never()).save(any(Pago.class));
    }

    @Test
    void registraPagoOnlinePendienteDeVerificacionConMontoDelServicio() {
        Cita cita = new Cita();
        cita.setIdServicio(5);
        when(citas.findByIdForUpdate(36)).thenReturn(Optional.of(cita));
        when(citas.existsByIdCitaAndUsuarioId(36, 8)).thenReturn(true);
        when(pagos.findByIdCita(36)).thenReturn(Optional.empty());
        Servicio servicio = new Servicio();
        servicio.setPrecio(87.50);
        when(servicios.findById(5)).thenReturn(Optional.of(servicio));
        when(pagos.saveAndFlush(any(Pago.class))).thenAnswer(invocation -> {
            Pago payment = invocation.getArgument(0);
            payment.setIdPago(91);
            return payment;
        });
        when(storage.store(any())).thenReturn(new PagoComprobanteStorage.StoredImage(
                "online-proof.png", new byte[]{1}, "image/png"));
        when(pagos.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Pago result = service.registrar(36, "online", "yape", "OP-YAPE-36",
                new org.springframework.mock.web.MockMultipartFile("comprobante", "proof.png", "image/png", new byte[]{1}), client);

        assertEquals("online", result.getModalidad());
        assertEquals("yape", result.getMetodo());
        assertEquals("Pendiente", result.getEstado());
        assertEquals(87.50, result.getMonto());
        assertEquals("OP-YAPE-36", result.getNumeroOperacion());
        assertEquals("online-proof.png", result.getComprobanteRef());
        verify(citas).findByIdForUpdate(36);
    }

    @Test
    void registraPagoPresencialPendienteSinOperacionNiComprobante() {
        Cita cita = new Cita();
        cita.setIdServicio(5);
        when(citas.findByIdForUpdate(37)).thenReturn(Optional.of(cita));
        when(citas.existsByIdCitaAndUsuarioId(37, 8)).thenReturn(true);
        when(pagos.findByIdCita(37)).thenReturn(Optional.empty());
        Servicio servicio = new Servicio();
        servicio.setPrecio(65.00);
        when(servicios.findById(5)).thenReturn(Optional.of(servicio));
        when(pagos.saveAndFlush(any(Pago.class))).thenAnswer(invocation -> {
            Pago payment = invocation.getArgument(0);
            payment.setIdPago(92);
            return payment;
        });
        when(pagos.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Pago result = service.registrar(37, "presencial", "efectivo", "", null, client);

        assertEquals("presencial", result.getModalidad());
        assertEquals("efectivo", result.getMetodo());
        assertEquals("Pendiente", result.getEstado());
        assertEquals(65.00, result.getMonto());
        assertNull(result.getNumeroOperacion());
        assertNull(result.getComprobanteRef());
        verify(storage, org.mockito.Mockito.never()).store(any());
        verify(citas).findByIdForUpdate(37);
    }

    @Test
    void rechazaUnSegundoPagoConDatosDistintosSinCrearDuplicado() {
        Cita cita = new Cita();
        Pago existing = new Pago();
        existing.setIdCita(33);
        existing.setModalidad("online");
        existing.setMetodo("yape");
        existing.setEstado("Pendiente");
        existing.setComprobanteRef("receipt.png");
        when(citas.findByIdForUpdate(33)).thenReturn(Optional.of(cita));
        when(citas.existsByIdCitaAndUsuarioId(33, 8)).thenReturn(true);
        when(pagos.findByIdCita(33)).thenReturn(Optional.of(existing));

        assertThrows(ResponseStatusException.class, () -> service.registrar(33, "online", "plin", "OTHER",
                new org.springframework.mock.web.MockMultipartFile("comprobante", "new.png", "image/png", new byte[]{1}), client));
        verify(pagos, org.mockito.Mockito.never()).save(any(Pago.class));
    }

    @Test
    void registraSolicitudTarjetaSinPersistirOperacionComprobanteNiDatosSensibles() {
        Cita cita = new Cita();
        cita.setIdServicio(5);
        when(citas.findByIdForUpdate(35)).thenReturn(Optional.of(cita));
        when(citas.existsByIdCitaAndUsuarioId(35, 8)).thenReturn(true);
        when(pagos.findByIdCita(35)).thenReturn(Optional.empty());
        Servicio servicio = new Servicio();
        servicio.setPrecio(92.30);
        when(servicios.findById(5)).thenReturn(Optional.of(servicio));
        when(pagos.saveAndFlush(any(Pago.class))).thenAnswer(invocation -> {
            Pago payment = invocation.getArgument(0);
            payment.setIdPago(90);
            return payment;
        });
        when(pagos.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Pago result = service.registrar(35, "online", "tarjeta", "", null, client);

        assertEquals("tarjeta", result.getMetodo());
        assertEquals("Pendiente", result.getEstado());
        assertEquals(92.30, result.getMonto());
        assertNull(result.getNumeroOperacion());
        assertNull(result.getComprobanteRef());
        verify(storage, org.mockito.Mockito.never()).store(any());
    }
}
