package com.vitavet.backend.service;

import com.vitavet.backend.dto.IntervaloCita;
import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.VeterinarioRepository;
import com.vitavet.backend.repository.ServicioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CitaBookingServiceTest {
    private CitaRepository citaRepository;
    private ServicioRepository servicioRepository;
    private VeterinarioRepository veterinarioRepository;
    private CitaBookingService bookingService;

    @BeforeEach
    void setUp() {
        citaRepository = mock(CitaRepository.class);
        servicioRepository = mock(ServicioRepository.class);
        veterinarioRepository = mock(VeterinarioRepository.class);
        ClinicSchedule schedule = new ClinicSchedule(LocalTime.of(9, 0), LocalTime.of(18, 0),
                LocalTime.of(9, 0), LocalTime.of(13, 0), 30);
        bookingService = new CitaBookingService(citaRepository, servicioRepository, veterinarioRepository,
                schedule, new ServiceCompatibility());
    }

    @Test
    void locksVeterinarianBeforeReadingServiceAndAppointments() {
        Cita requested = request(LocalTime.of(10, 0));
        Veterinario vet = vet();
        Servicio service = service();
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service));
        when(citaRepository.findIntervalosProgramados(1, requested.getFecha(), null)).thenReturn(List.of());
        when(citaRepository.save(requested)).thenReturn(requested);

        assertSame(requested, bookingService.reservar(requested));
        assertEquals("Programada", requested.getEstado());

        InOrder order = inOrder(veterinarioRepository, servicioRepository, citaRepository);
        order.verify(veterinarioRepository).findByIdForUpdate(1);
        order.verify(servicioRepository).findById(1);
        order.verify(citaRepository).findIntervalosProgramados(1, requested.getFecha(), null);
        order.verify(citaRepository).save(requested);
    }

    @Test
    void rejectsOverlappingProgrammedIntervalWithConflict() {
        Cita requested = request(LocalTime.of(9, 30));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));
        when(citaRepository.findIntervalosProgramados(1, requested.getFecha(), null))
                .thenReturn(List.of(interval(LocalTime.of(9, 0), 50)));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> bookingService.reservar(requested));

        assertEquals(409, error.getStatusCode().value());
        verify(citaRepository, never()).save(any());
    }

    @Test
    void reprogramsAndExcludesTheAppointmentBeingEditedFromOverlapChecks() {
        Cita current = appointment(31, "pRoGrAmAdA", LocalTime.of(10, 0));
        Cita requested = request(LocalTime.of(11, 0));
        requested.setIdCita(31);
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(current));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));
        when(citaRepository.findIntervalosProgramados(1, requested.getFecha(), 31)).thenReturn(List.of());
        when(citaRepository.save(current)).thenReturn(current);

        Cita updated = bookingService.reprogramar(31, requested);

        assertSame(current, updated);
        assertEquals(LocalTime.of(11, 0), updated.getHora());
        assertEquals("Programada", updated.getEstado());
        verify(citaRepository).findIntervalosProgramados(1, requested.getFecha(), 31);
    }

    @Test
    void locksOldAndNewVeterinariansInStableIdOrderWhenChangingVeterinarian() {
        Cita current = appointment(31, "Programada", LocalTime.of(10, 0));
        current.setIdVeterinario(2);
        Cita requested = request(LocalTime.of(11, 0));
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(current));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet()));
        when(veterinarioRepository.findByIdForUpdate(2)).thenReturn(Optional.of(vet()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));
        when(citaRepository.findIntervalosProgramados(1, requested.getFecha(), 31)).thenReturn(List.of());
        when(citaRepository.save(current)).thenReturn(current);

        bookingService.reprogramar(31, requested);

        InOrder locks = inOrder(veterinarioRepository);
        locks.verify(veterinarioRepository).findByIdForUpdate(1);
        locks.verify(veterinarioRepository).findByIdForUpdate(2);
    }

    @Test
    void rejectsReprogrammingWhenThereIsAnOverlap() {
        Cita requested = request(LocalTime.of(11, 0));
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(appointment(31, "Programada", LocalTime.of(10, 0))));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));
        when(citaRepository.findIntervalosProgramados(1, requested.getFecha(), 31))
                .thenReturn(List.of(interval(LocalTime.of(10, 30), 50)));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> bookingService.reprogramar(31, requested));

        assertEquals(409, error.getStatusCode().value());
        verify(citaRepository, never()).save(any());
    }

    @Test
    void rejectsReprogrammingToAnIncompatibleVeterinarian() {
        Cita requested = request(LocalTime.of(11, 0));
        Veterinario surgeon = new Veterinario();
        surgeon.setEspecialidad("Cirugía veterinaria");
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(appointment(31, "Programada", LocalTime.of(10, 0))));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(surgeon));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> bookingService.reprogramar(31, requested));

        assertEquals(409, error.getStatusCode().value());
        verify(citaRepository, never()).findIntervalosProgramados(any(), any(), any());
        verify(citaRepository, never()).save(any());
    }

    @Test
    void rejectsReprogrammingOutsideBusinessHours() {
        Cita requested = request(LocalTime.of(17, 30));
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(appointment(31, "PROGRAMADA", LocalTime.of(10, 0))));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> bookingService.reprogramar(31, requested));

        assertEquals(400, error.getStatusCode().value());
        verify(citaRepository, never()).save(any());
    }

    @Test
    void cancellationChangesStateWithoutDeletingAndCancelledSlotsAreAvailable() {
        Cita appointment = appointment(31, "PROGRAMADA", LocalTime.of(10, 0));
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(appointment));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(vet()));
        when(citaRepository.save(appointment)).thenReturn(appointment);

        assertEquals("Cancelada", bookingService.cancelar(31).getEstado());
        verify(citaRepository).save(appointment);
        verify(citaRepository, never()).delete(any());

        when(veterinarioRepository.findById(1)).thenReturn(Optional.of(vet()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service()));
        when(citaRepository.findIntervalosProgramados(1, appointment.getFecha(), null)).thenReturn(List.of());
        var availability = bookingService.disponibilidad(1, appointment.getFecha(), 1);
        assertTrue(availability.stream().filter(slot -> slot.hora().equals(LocalTime.of(10, 0)))
                .anyMatch(com.vitavet.backend.dto.HorarioDisponible::disponible));
    }

    @Test
    void completedOrCancelledAppointmentsCannotBeReprogrammed() {
        for (String status : List.of("cOmPlEtAdA", "CANCELADA")) {
            when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(appointment(31, status, LocalTime.of(10, 0))));
            ResponseStatusException error = assertThrows(ResponseStatusException.class,
                    () -> bookingService.reprogramar(31, request(LocalTime.of(11, 0))));
            assertEquals(409, error.getStatusCode().value());
        }
        verify(veterinarioRepository, never()).findByIdForUpdate(any());
        verify(citaRepository, never()).save(any());
    }

    private static Cita request(LocalTime time) {
        Cita cita = new Cita();
        cita.setIdMascota(3);
        cita.setIdVeterinario(1);
        cita.setIdServicio(1);
        cita.setFecha(nextWeekday());
        cita.setHora(time);
        return cita;
    }

    private static Cita appointment(Integer id, String status, LocalTime time) {
        Cita cita = request(time);
        cita.setIdCita(id);
        cita.setEstado(status);
        return cita;
    }

    private static LocalDate nextWeekday() {
        LocalDate date = LocalDate.now().plusDays(1);
        while (date.getDayOfWeek().getValue() > 6) date = date.plusDays(1);
        return date;
    }

    private static Servicio service() {
        Servicio service = new Servicio();
        service.setNombre("Consulta general");
        service.setDuracionMinutos(50);
        return service;
    }

    private static Veterinario vet() {
        Veterinario vet = new Veterinario();
        vet.setEspecialidad("Medicina general");
        return vet;
    }

    private static IntervaloCita interval(LocalTime start, int duration) {
        return new IntervaloCita() {
            @Override public LocalTime getHoraInicio() { return start; }
            @Override public Integer getDuracionMinutos() { return duration; }
        };
    }
}
