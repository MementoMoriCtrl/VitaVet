package com.vitavet.backend.service;

import com.vitavet.backend.dto.HorarioDisponible;
import com.vitavet.backend.dto.IntervaloCita;
import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.repository.VeterinarioRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

@Service
public class CitaBookingService {
    private final CitaRepository citaRepository;
    private final ServicioRepository servicioRepository;
    private final VeterinarioRepository veterinarioRepository;
    private final ClinicSchedule clinicSchedule;
    private final ServiceCompatibility compatibility;

    public CitaBookingService(CitaRepository citaRepository, ServicioRepository servicioRepository,
                              VeterinarioRepository veterinarioRepository,
                              ClinicSchedule clinicSchedule, ServiceCompatibility compatibility) {
        this.citaRepository = citaRepository;
        this.servicioRepository = servicioRepository;
        this.veterinarioRepository = veterinarioRepository;
        this.clinicSchedule = clinicSchedule;
        this.compatibility = compatibility;
    }

    @Transactional(readOnly = true)
    public List<HorarioDisponible> disponibilidad(Integer idVeterinario, LocalDate fecha, Integer idServicio) {
        return disponibilidad(idVeterinario, fecha, idServicio, null);
    }

    @Transactional(readOnly = true)
    public List<HorarioDisponible> disponibilidad(Integer idVeterinario, LocalDate fecha, Integer idServicio,
                                                 Integer idCitaExcluir) {
        if (fecha == null || idVeterinario == null || idServicio == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica veterinario, servicio y fecha.");
        }
        Veterinario veterinarian = veterinarioRepository.findById(idVeterinario)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el veterinario."));
        Servicio service = servicioRepository.findById(idServicio)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el servicio."));
        validateServiceDuration(service);
        if (!compatibility.isCompatible(service, veterinarian)) return List.of();
        List<IntervaloCita> occupied = citaRepository.findIntervalosProgramados(idVeterinario, fecha, idCitaExcluir);
        return clinicSchedule.candidateStarts(fecha, service.getDuracionMinutos()).stream()
                .map(start -> new HorarioDisponible(start, !overlaps(start, service.getDuracionMinutos(), occupied)))
                .toList();
    }

    /** Locks the veterinarian before consistent reads so simultaneous reservations serialize per veterinarian. */
    @Transactional
    public Cita reservar(Cita cita) {
        validateRequest(cita);
        if (cita.getIdCita() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No indiques el ID al registrar una cita nueva.");
        }
        Veterinario veterinarian = veterinarioRepository.findByIdForUpdate(cita.getIdVeterinario())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el veterinario."));
        Servicio service = findService(cita.getIdServicio());
        validateSlot(cita, veterinarian, service, null);
        cita.setEstado("Programada");
        return citaRepository.save(cita);
    }

    /** Reprograms only an active appointment and excludes its current row from occupied intervals. */
    @Transactional
    public Cita reprogramar(Integer idCita, Cita datos) {
        validateRequest(datos);
        Cita cita = lockAppointment(idCita);
        requireProgrammed(cita, "Solo se pueden reprogramar citas programadas.");

        Map<Integer, Veterinario> lockedVeterinarians = lockVeterinarians(
                cita.getIdVeterinario(), datos.getIdVeterinario());
        Veterinario veterinarian = lockedVeterinarians.get(datos.getIdVeterinario());
        Servicio service = findService(datos.getIdServicio());
        validateSlot(datos, veterinarian, service, idCita);

        cita.setIdMascota(datos.getIdMascota());
        cita.setIdVeterinario(datos.getIdVeterinario());
        cita.setIdServicio(datos.getIdServicio());
        cita.setFecha(datos.getFecha());
        cita.setHora(datos.getHora());
        cita.setEstado("Programada");
        return citaRepository.save(cita);
    }

    @Transactional
    public Cita cancelar(Integer idCita) {
        Cita cita = lockAppointment(idCita);
        String status = normalizeStatus(cita.getEstado());
        if ("CANCELADA".equals(status)) return cita;
        if (!"PROGRAMADA".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se pueden cancelar citas programadas.");
        }
        lockVeterinarians(cita.getIdVeterinario(), cita.getIdVeterinario());
        cita.setEstado("Cancelada");
        return citaRepository.save(cita);
    }

    @Transactional
    public Cita completar(Integer idCita) {
        Cita cita = lockAppointment(idCita);
        requireProgrammed(cita, "Solo se pueden completar citas programadas.");
        lockVeterinarians(cita.getIdVeterinario(), cita.getIdVeterinario());
        cita.setEstado("Completada");
        return citaRepository.save(cita);
    }

    private Cita lockAppointment(Integer idCita) {
        if (idCita == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica la cita que deseas modificar.");
        return citaRepository.findByIdForUpdate(idCita)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la cita."));
    }

    private Map<Integer, Veterinario> lockVeterinarians(Integer firstId, Integer secondId) {
        TreeSet<Integer> ids = new TreeSet<>();
        if (firstId != null) ids.add(firstId);
        if (secondId != null) ids.add(secondId);
        java.util.HashMap<Integer, Veterinario> locked = new java.util.HashMap<>();
        for (Integer id : ids) {
            Veterinario veterinarian = veterinarioRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el veterinario."));
            locked.put(id, veterinarian);
        }
        if (secondId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica un veterinario.");
        return locked;
    }

    private Servicio findService(Integer idServicio) {
        return servicioRepository.findById(idServicio)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el servicio."));
    }

    private void validateSlot(Cita cita, Veterinario veterinarian, Servicio service, Integer excludedAppointmentId) {
        validateServiceDuration(service);
        if (!compatibility.isCompatible(service, veterinarian)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El veterinario seleccionado no está habilitado para este servicio.");
        }
        if (cita.getFecha().isBefore(LocalDate.now()) ||
                !clinicSchedule.candidateStarts(cita.getFecha(), service.getDuracionMinutos()).contains(cita.getHora())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La fecha y hora deben estar dentro del horario de atención y permitir completar el servicio antes del cierre.");
        }
        List<IntervaloCita> occupied = citaRepository.findIntervalosProgramados(
                cita.getIdVeterinario(), cita.getFecha(), excludedAppointmentId);
        if (overlaps(cita.getHora(), service.getDuracionMinutos(), occupied)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ese horario acaba de ocuparse. Actualiza la disponibilidad y elige otra hora.");
        }
    }

    private static boolean overlaps(LocalTime requestedStart, int requestedDuration, List<IntervaloCita> occupied) {
        LocalTime requestedEnd = requestedStart.plusMinutes(requestedDuration);
        return occupied.stream().anyMatch(interval -> {
            LocalTime start = interval.getHoraInicio();
            Integer duration = interval.getDuracionMinutos();
            if (start == null || duration == null || duration <= 0) return false;
            LocalTime end = start.plusMinutes(duration);
            return requestedStart.isBefore(end) && requestedEnd.isAfter(start);
        });
    }

    private static void validateRequest(Cita cita) {
        if (cita == null || cita.getIdMascota() == null || cita.getIdVeterinario() == null
                || cita.getIdServicio() == null || cita.getFecha() == null || cita.getHora() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Completa los datos de la cita.");
        }
    }

    private static void requireProgrammed(Cita cita, String message) {
        if (!"PROGRAMADA".equals(normalizeStatus(cita.getEstado()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }

    private static String normalizeStatus(String status) {
        return status == null ? "" : status.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static void validateServiceDuration(Servicio service) {
        if (service.getDuracionMinutos() == null || service.getDuracionMinutos() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El servicio no tiene una duración válida.");
        }
    }
}
