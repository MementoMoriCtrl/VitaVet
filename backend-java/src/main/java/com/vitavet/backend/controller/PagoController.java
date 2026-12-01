package com.vitavet.backend.controller;

import com.vitavet.backend.model.Pago;
import com.vitavet.backend.dto.IngresosMensualesResponse;
import com.vitavet.backend.dto.VerificacionPagoRequest;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.PagoRepository;
import com.vitavet.backend.security.JwtIdentity;
import com.vitavet.backend.service.PagoComprobanteStorage;
import com.vitavet.backend.service.PagoPdfService;
import com.vitavet.backend.service.PagoRegistroService;
import com.vitavet.backend.service.IngresosMensualesService;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@RestController
@RequestMapping("/api/pagos")
public class PagoController {

    private final PagoRepository pagoRepository;
    private final CitaRepository citaRepository;
    private final PagoRegistroService registroService;
    private final PagoComprobanteStorage comprobantes;
    private final PagoPdfService pdfService;
    private final IngresosMensualesService ingresosMensualesService;
    private final AuditoriaService auditoria;

    public PagoController(PagoRepository pagoRepository, CitaRepository citaRepository,
                          PagoRegistroService registroService, PagoComprobanteStorage comprobantes,
                          PagoPdfService pdfService, IngresosMensualesService ingresosMensualesService, AuditoriaService auditoria) {
        this.pagoRepository = pagoRepository;
        this.citaRepository = citaRepository;
        this.registroService = registroService;
        this.comprobantes = comprobantes;
        this.pdfService = pdfService;
        this.ingresosMensualesService = ingresosMensualesService;
        this.auditoria = auditoria;
    }

    @GetMapping
    public List<Pago> listar(@AuthenticationPrincipal Jwt jwt) {
        return JwtIdentity.isAdmin(jwt)
                ? pagoRepository.findAll()
                : pagoRepository.findAllByUsuarioId(JwtIdentity.userId(jwt));
    }

    @GetMapping("/ingresos-mensuales")
    public ResponseEntity<IngresosMensualesResponse> ingresosMensuales(
            @RequestParam(required = false) Integer anio, @AuthenticationPrincipal Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        int selectedYear = anio == null
                ? java.time.Year.now(java.time.ZoneId.of("America/Lima")).getValue() : anio;
        try {
            return ResponseEntity.ok(ingresosMensualesService.consultar(selectedYear));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<Pago> buscar(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        return buscarPorIdentidad(id, jwt)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<Pago> crear(@RequestBody Pago pago, @AuthenticationPrincipal Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)
                && !citaRepository.existsByIdCitaAndUsuarioId(pago.getIdCita(), JwtIdentity.userId(jwt))) {
            return ResponseEntity.notFound().build();
        }
        if (pago.getIdCita() == null || citaRepository.findByIdForUpdate(pago.getIdCita()).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (!JwtIdentity.isAdmin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Registra pagos de Yape o Plin con número de operación y comprobante.");
        }
        if (pagoRepository.findByIdCita(pago.getIdCita()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cita ya tiene un pago registrado.");
        }
        Pago creado = pagoRepository.save(pago);
        auditoria.registrar(jwt, "PAGOS", "CREAR", "Se creó un pago pendiente.", "Pago", creado.getIdPago(), ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.ok(creado);
    }

    @PostMapping(path = "/registrar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Pago> registrar(
            @RequestParam Integer idCita,
            @RequestParam String modalidad,
            @RequestParam String metodo,
            @RequestParam String numeroOperacion,
            @RequestPart(value = "comprobante", required = false) MultipartFile comprobante,
            @AuthenticationPrincipal Jwt jwt) {
        Pago creado = registroService.registrar(idCita, modalidad, metodo, numeroOperacion, comprobante, jwt);
        auditoria.registrar(jwt, "PAGOS", "REGISTRAR_COMPROBANTE", "Se registró un comprobante de pago.", "Pago", creado.getIdPago(), ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    @GetMapping("/{id}/comprobante")
    public ResponseEntity<byte[]> comprobante(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        Pago pago = buscarPorIdentidad(id, jwt)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el pago."));
        PagoComprobanteStorage.StoredImage image = comprobantes.read(pago.getComprobanteRef());
        if (image == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No hay comprobante disponible.");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(image.bytes());
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        Pago pago = buscarPorIdentidad(id, jwt)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el pago."));
        byte[] content = pdfService.generar(pago);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=vitavet-pago-" + id + ".pdf")
                .cacheControl(CacheControl.noStore()).body(content);
    }

    @GetMapping("/qr/{metodo}")
    public ResponseEntity<byte[]> qr(@PathVariable String metodo) {
        PagoComprobanteStorage.StoredImage image = comprobantes.readQr(metodo);
        if (image == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noCache()).header("X-Content-Type-Options", "nosniff").body(image.bytes());
    }

    @PostMapping("/{id}/verificacion")
    @Transactional
    public ResponseEntity<Pago> verificar(@PathVariable Integer id,
            @RequestBody VerificacionPagoRequest request, @AuthenticationPrincipal Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        Pago pago = pagoRepository.findByIdForUpdate(id).orElse(null);
        if (pago == null) return ResponseEntity.notFound().build();
        String current = pago.getEstado() == null ? "" : pago.getEstado().trim().toUpperCase(java.util.Locale.ROOT);
        if (!current.equals("PENDIENTE_VERIFICACION") && !current.equals("PENDIENTE")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El pago ya fue verificado o rechazado.");
        }
        String target = request == null || request.estado() == null ? ""
                : request.estado().trim().toUpperCase(java.util.Locale.ROOT);
        if (!target.equals("VERIFICADO") && !target.equals("RECHAZADO")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El estado debe ser VERIFICADO o RECHAZADO.");
        }
        if (target.equals("VERIFICADO") && "tarjeta".equalsIgnoreCase(pago.getMetodo())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede verificar un cobro con tarjeta hasta integrar una pasarela de pago.");
        }
        if (target.equals("VERIFICADO") && (pago.getModalidad() == null || pago.getMetodo() == null
                || pago.getModalidad().isBlank() || pago.getMetodo().isBlank())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Selecciona un método de pago antes de verificar el registro.");
        }
        if (target.equals("VERIFICADO") && "online".equalsIgnoreCase(pago.getModalidad())
                && ("yape".equalsIgnoreCase(pago.getMetodo()) || "plin".equalsIgnoreCase(pago.getMetodo()))
                && (pago.getNumeroOperacion() == null || pago.getNumeroOperacion().isBlank()
                || pago.getComprobanteRef() == null || pago.getComprobanteRef().isBlank())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede verificar sin número de operación y comprobante.");
        }
        if (target.equals("RECHAZADO") && (request.motivo() == null || request.motivo().isBlank()
                || request.motivo().trim().length() > 500)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica un motivo de rechazo de hasta 500 caracteres.");
        }
        pago.setEstado(target);
        pago.setMotivoRechazo(target.equals("RECHAZADO") ? request.motivo().trim() : null);
        pago.setFechaVerificacion(java.time.LocalDateTime.now());
        Pago actualizado = pagoRepository.save(pago);
        auditoria.registrar(jwt, "PAGOS", target, target.equals("VERIFICADO") ? "Se verificó un pago." : "Se rechazó un pago.", "Pago", id, ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.ok(actualizado);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Pago> actualizar(
            @PathVariable Integer id,
            @RequestBody Pago datos,
            @AuthenticationPrincipal Jwt jwt) {

        return buscarPorIdentidad(id, jwt)
                .map(pago -> {
                    if (JwtIdentity.isAdmin(jwt) && pago.getComprobanteRef() != null) {
                        return ResponseEntity.status(403).<Pago>build();
                    }
                    if (!JwtIdentity.isAdmin(jwt)) {
                        if (!citaRepository.existsByIdCitaAndUsuarioId(
                                datos.getIdCita(), JwtIdentity.userId(jwt))) {
                            return ResponseEntity.notFound().<Pago>build();
                        }
                        if (datos.getIdCita() == null || !datos.getIdCita().equals(pago.getIdCita())) {
                            return ResponseEntity.status(403).<Pago>build();
                        }
                        if (!java.util.Objects.equals(datos.getMonto(), pago.getMonto())
                                || !java.util.Objects.equals(datos.getEstado(), pago.getEstado())) {
                            return ResponseEntity.status(403).<Pago>build();
                        }
                        if (pago.getComprobanteRef() != null &&
                                (!java.util.Objects.equals(datos.getModalidad(), pago.getModalidad())
                                        || !java.util.Objects.equals(datos.getMetodo(), pago.getMetodo()))) {
                            return ResponseEntity.status(403).<Pago>build();
                        }
                        pago.setModalidad(datos.getModalidad());
                        pago.setMetodo(datos.getMetodo());
                        Pago actualizado = pagoRepository.save(pago);
                        auditoria.registrar(jwt, "PAGOS", "MODIFICAR", "Se modificó un pago.", "Pago", id, ResultadoAuditoria.EXITOSA, null, null);
                        return ResponseEntity.ok(actualizado);
                    }
                    pago.setIdCita(datos.getIdCita());
                    pago.setModalidad(datos.getModalidad());
                    pago.setMetodo(datos.getMetodo());
                    pago.setMonto(datos.getMonto());
                    if (pago.getComprobanteRef() != null && !java.util.Objects.equals(datos.getEstado(), pago.getEstado())) {
                        return ResponseEntity.status(403).<Pago>build();
                    }
                    pago.setEstado(datos.getEstado());

                    Pago actualizado = pagoRepository.save(pago);
                    auditoria.registrar(jwt, "PAGOS", "MODIFICAR", "Se modificó un pago.", "Pago", id, ResultadoAuditoria.EXITOSA, null, null);
                    return ResponseEntity.ok(actualizado);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) {
            return ResponseEntity.status(403).build();
        }
        return buscarPorIdentidad(id, jwt)
                .map(pago -> {
                    if (pago.getComprobanteRef() != null) return ResponseEntity.status(403).<Void>build();
                    pagoRepository.delete(pago);
                    auditoria.registrar(jwt, "PAGOS", "ELIMINAR", "Se eliminó un pago.", "Pago", id, ResultadoAuditoria.EXITOSA, null, null);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private java.util.Optional<Pago> buscarPorIdentidad(Integer id, Jwt jwt) {
        return JwtIdentity.isAdmin(jwt)
                ? pagoRepository.findById(id)
                : pagoRepository.findByIdPagoAndUsuarioId(id, JwtIdentity.userId(jwt));
    }
}
