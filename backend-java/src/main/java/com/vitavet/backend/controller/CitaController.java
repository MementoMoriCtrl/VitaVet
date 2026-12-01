package com.vitavet.backend.controller;

import com.vitavet.backend.dto.HorarioDisponible;
import com.vitavet.backend.model.Cita;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.security.JwtIdentity;
import com.vitavet.backend.service.CitaBookingService;
import com.vitavet.backend.service.PagoRegistroService;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@RestController
@RequestMapping("/api/citas")
@CrossOrigin
public class CitaController {
    private final CitaRepository citaRepository;
    private final MascotaRepository mascotaRepository;
    private final CitaBookingService citaBookingService;
    private final PagoRegistroService pagoRegistroService;
    private final AuditoriaService auditoria;

    public CitaController(CitaRepository citaRepository, MascotaRepository mascotaRepository,
                          CitaBookingService citaBookingService, PagoRegistroService pagoRegistroService, AuditoriaService auditoria) {
        this.citaRepository = citaRepository;
        this.mascotaRepository = mascotaRepository;
        this.citaBookingService = citaBookingService;
        this.pagoRegistroService = pagoRegistroService;
        this.auditoria = auditoria;
    }

    @GetMapping
    public List<Cita> listarCitas(@AuthenticationPrincipal Jwt jwt) {
        return JwtIdentity.isAdmin(jwt)
                ? citaRepository.findAll()
                : citaRepository.findAllByUsuarioId(JwtIdentity.userId(jwt));
    }

    @GetMapping("/disponibilidad")
    public List<HorarioDisponible> disponibilidad(
            @RequestParam Integer idVeterinario,
            @RequestParam LocalDate fecha,
            @RequestParam Integer idServicio,
            @RequestParam(required = false) Integer idCita) {
        return citaBookingService.disponibilidad(idVeterinario, fecha, idServicio, idCita);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Cita> obtenerCita(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        return buscarPorIdentidad(id, jwt)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @Transactional
    public ResponseEntity<Cita> crearCita(@RequestBody Cita cita, @AuthenticationPrincipal Jwt jwt) {
        validarMascotaParaUsuario(cita.getIdMascota(), jwt);
        Cita creada = citaBookingService.reservar(cita);
        if (JwtIdentity.isAdmin(jwt)) pagoRegistroService.registrarPendienteAdministrativo(creada.getIdCita(), jwt);
        auditoria.registrar(jwt, "CITAS", "CREAR", "Se creó una cita.", "Cita", creada.getIdCita(), ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.ok(creada);
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<Cita> actualizarCita(
            @PathVariable Integer id,
            @RequestBody Cita datosCita,
            @AuthenticationPrincipal Jwt jwt) {
        Optional<Cita> existing = buscarPorIdentidad(id, jwt);
        if (existing.isEmpty()) return ResponseEntity.notFound().build();
        Cita current = existing.get();
        String requestedStatus = normalizeStatus(datosCita.getEstado());

        if (!JwtIdentity.isAdmin(jwt)) {
            if (!"PROGRAMADA".equals(normalizeStatus(current.getEstado()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo puedes cancelar una cita programada.");
            }
            if (!"CANCELADA".equals(requestedStatus)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            if (datosCita.getIdMascota() != null && !datosCita.getIdMascota().equals(current.getIdMascota())) {
                return ResponseEntity.notFound().build();
            }
            Cita cancelada = citaBookingService.cancelar(id);
            auditoria.registrar(jwt, "CITAS", "CANCELAR", "Se canceló una cita.", "Cita", id, ResultadoAuditoria.EXITOSA, null, null);
            return ResponseEntity.ok(cancelada);
        }

        return switch (requestedStatus) {
            case "PROGRAMADA" -> {
                validarMascotaParaUsuario(datosCita.getIdMascota(), jwt);
                Cita actualizada = citaBookingService.reprogramar(id, datosCita);
                if (JwtIdentity.isAdmin(jwt)) pagoRegistroService.actualizarImportePendiente(id, jwt);
                auditoria.registrar(jwt, "CITAS", "REPROGRAMAR", "Se reprogramó una cita.", "Cita", id, ResultadoAuditoria.EXITOSA, null, null);
                yield ResponseEntity.ok(actualizada);
            }
            case "CANCELADA" -> {
                Cita cancelada = citaBookingService.cancelar(id);
                auditoria.registrar(jwt, "CITAS", "CANCELAR", "Se canceló una cita.", "Cita", id, ResultadoAuditoria.EXITOSA, null, null);
                yield ResponseEntity.ok(cancelada);
            }
            case "COMPLETADA" -> {
                if (!sameBookingDetails(current, datosCita)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "No se puede completar una cita y cambiar sus datos en la misma operación.");
                }
                Cita completada = citaBookingService.completar(id);
                auditoria.registrar(jwt, "CITAS", "FINALIZAR", "Se completó una cita.", "Cita", id, ResultadoAuditoria.EXITOSA, null, null);
                yield ResponseEntity.ok(completada);
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El estado debe ser Programada, Completada o Cancelada.");
        };
    }

    /** DELETE is retained for API compatibility, but now performs a logical cancellation. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancelarCita(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        citaBookingService.cancelar(id);
        auditoria.registrar(jwt, "CITAS", "CANCELAR", "Se canceló una cita.", "Cita", id, ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.noContent().build();
    }

    private void validarMascotaParaUsuario(Integer idMascota, Jwt jwt) {
        if (idMascota == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona una mascota existente.");
        }
        boolean exists = JwtIdentity.isAdmin(jwt)
                ? mascotaRepository.existsById(idMascota)
                : mascotaRepository.existsByIdMascotaAndIdUsuario(idMascota, JwtIdentity.userId(jwt));
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "No se encontró la mascota o no tienes permiso para usarla.");
        }
    }

    private static boolean sameBookingDetails(Cita current, Cita requested) {
        return current.getIdMascota() != null && current.getIdMascota().equals(requested.getIdMascota())
                && current.getIdVeterinario() != null && current.getIdVeterinario().equals(requested.getIdVeterinario())
                && current.getIdServicio() != null && current.getIdServicio().equals(requested.getIdServicio())
                && current.getFecha() != null && current.getFecha().equals(requested.getFecha())
                && current.getHora() != null && current.getHora().equals(requested.getHora());
    }

    private Optional<Cita> buscarPorIdentidad(Integer id, Jwt jwt) {
        return JwtIdentity.isAdmin(jwt)
                ? citaRepository.findById(id)
                : citaRepository.findByIdCitaAndUsuarioId(id, JwtIdentity.userId(jwt));
    }

    private static String normalizeStatus(String status) {
        return status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
    }
}
