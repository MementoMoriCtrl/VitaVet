package com.vitavet.backend.service;

import com.vitavet.backend.model.Mascota;
import com.vitavet.backend.model.RegistroClinico;
import com.vitavet.backend.model.Usuario;
import com.vitavet.backend.dto.HistorialClinicoUpdateRequest;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.repository.RegistroClinicoRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.argThat;

class HistorialClinicoServiceTest {
    private MascotaRepository mascotas;
    private RegistroClinicoRepository registros;
    private UsuarioRepository usuarios;
    private HistorialClinicoPdfService pdf;
    private HistorialClinicoService service;

    @BeforeEach
    void setup() {
        mascotas = mock(MascotaRepository.class);
        registros = mock(RegistroClinicoRepository.class);
        usuarios = mock(UsuarioRepository.class);
        pdf = mock(HistorialClinicoPdfService.class);
        service = new HistorialClinicoService(mascotas, registros, usuarios, pdf);
    }

    @Test
    void clienteSoloConsultaSuMascotaYRegistrosAsociadosOrdenados() {
        Mascota pet = mascota(10, 7);
        when(mascotas.findByIdMascotaAndIdUsuario(10, 7)).thenReturn(Optional.of(pet));
        when(usuarios.findById(7)).thenReturn(Optional.of(usuario(7)));
        RegistroClinico recent = registro(101, 10, "2026-02-01");
        when(registros.findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(10)).thenReturn(List.of(recent));

        var response = service.consultar(10, jwt("7", "CLIENTE"));

        assertEquals("Luna", response.nombreMascota());
        assertEquals("Cliente Ejemplo", response.propietario());
        assertEquals(101, response.registros().getFirst().id());
        assertEquals(LocalDate.parse("2026-02-01"), response.registros().getFirst().fechaAtencion());
        verify(mascotas).findByIdMascotaAndIdUsuario(10, 7);
        verify(registros).findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(10);
        verify(mascotas, never()).findById(10);
    }

    @Test
    void clienteNoPuedeConsultarMascotaAjena() {
        when(mascotas.findByIdMascotaAndIdUsuario(10, 7)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> service.consultar(10, jwt("7", "CLIENTE")));
        verifyNoInteractions(registros, usuarios);
    }

    @Test
    void administradorConsultaCualquierMascotaYPuedeDescargarPdf() {
        when(mascotas.findById(10)).thenReturn(Optional.of(mascota(10, 22)));
        when(usuarios.findById(22)).thenReturn(Optional.of(usuario(22)));
        when(registros.findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(10)).thenReturn(List.of());
        when(pdf.generar(any())).thenReturn("%PDF-test".getBytes());

        assertArrayEquals("%PDF-test".getBytes(), service.descargarPdf(10, jwt("1", "ADMIN")));
        verify(mascotas).findById(10);
        verify(pdf).generar(any());
    }

    @Test
    void soloAdminActualizaRegistroLigadoALaMascotaSinCambiarSuPropietario() {
        Mascota pet = mascota(10, 22);
        RegistroClinico row = registro(101, 10, "2026-02-01");
        when(mascotas.findById(10)).thenReturn(Optional.of(pet));
        when(registros.findByIdRegistroAndIdMascota(101, 10)).thenReturn(Optional.of(row));
        when(registros.save(row)).thenReturn(row);

        var updated = service.actualizar(10, 101, updateRequest("Vacunación anual"), jwt("1", "ADMIN"));

        assertEquals("Vacunación anual", updated.motivoConsulta());
        assertEquals(22, pet.getIdUsuario());
        verify(registros).findByIdRegistroAndIdMascota(101, 10);
        verify(registros).save(row);
        verify(mascotas, never()).save(any());
    }

    @Test
    void clienteNoPuedeEditarNiConsultarRegistrosParaModificacion() {
        assertThrows(ResponseStatusException.class,
                () -> service.actualizar(10, 101, updateRequest("Cambio"), jwt("7", "CLIENTE")));
        verifyNoInteractions(mascotas, registros);
    }

    @Test
    void actualizacionRechazaCamposObligatoriosYLongitudesInvalidas() {
        var missing = new HistorialClinicoUpdateRequest(LocalDate.now(), " ", "Vet", "Evaluación",
                "Observaciones", "Tratamiento", "Seguimiento");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.actualizar(10, 101, missing, jwt("1", "ADMIN"))).getStatusCode().value());
        var tooLong = new HistorialClinicoUpdateRequest(LocalDate.now(), "x".repeat(161), "Vet", "Evaluación",
                "Observaciones", "Tratamiento", "Seguimiento");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.actualizar(10, 101, tooLong, jwt("1", "ADMIN"))).getStatusCode().value());
        verifyNoInteractions(registros);
    }

    @Test
    void noPermiteActualizarUnRegistroDeOtraMascotaYElPdfUsaLosDatosActualizados() {
        when(mascotas.findById(10)).thenReturn(Optional.of(mascota(10, 22)));
        when(registros.findByIdRegistroAndIdMascota(101, 10)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.actualizar(10, 101, updateRequest("Cambio"), jwt("1", "ADMIN"))).getStatusCode().value());
        verify(registros, never()).save(any());

        RegistroClinico saved = registro(101, 10, "2026-02-01");
        saved.setMotivoConsulta("Control actualizado");
        when(usuarios.findById(22)).thenReturn(Optional.of(usuario(22)));
        when(registros.findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(10)).thenReturn(List.of(saved));
        when(pdf.generar(any())).thenReturn("%PDF-updated".getBytes());
        assertTrue(new String(service.descargarPdf(10, jwt("1", "ADMIN"))).contains("PDF-updated"));
        verify(pdf).generar(argThat(history -> history.registros().getFirst().motivoConsulta().equals("Control actualizado")));
    }

    @Test
    void adminAgregaNuevoRegistroAsociadoYClienteNoPuedeCrear() {
        when(mascotas.findById(10)).thenReturn(Optional.of(mascota(10, 22)));
        when(registros.save(any(RegistroClinico.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var created = service.registrar(10, updateRequest("Consulta preventiva nueva"), jwt("1", "ADMIN"));

        assertEquals("Consulta preventiva nueva", created.motivoConsulta());
        var captor = org.mockito.ArgumentCaptor.forClass(RegistroClinico.class);
        verify(registros).save(captor.capture());
        assertEquals(10, captor.getValue().getIdMascota());
        assertFalse(captor.getValue().isDemostracion());
        verify(registros, never()).findByIdRegistroAndIdMascota(any(), any());
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> service.registrar(10, updateRequest("No autorizado"), jwt("7", "CLIENTE")))
                .getStatusCode().value());
        verify(registros, times(1)).save(any(RegistroClinico.class));
    }

    @Test
    void registroNuevoValidaLaMascotaYCreaPdfConAtencionesPreviasYNueva() {
        when(mascotas.findById(10)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.registrar(10, updateRequest("Consulta"), jwt("1", "ADMIN"))).getStatusCode().value());
        verify(registros, never()).save(any());

        Mascota existingPet = mascota(10, 22);
        when(mascotas.findById(10)).thenReturn(Optional.of(existingPet));
        RegistroClinico oldVisit = registro(1, 10, "2026-01-01");
        RegistroClinico newVisit = registro(2, 10, "2026-03-01");
        newVisit.setMotivoConsulta("Consulta preventiva nueva");
        when(registros.save(any(RegistroClinico.class))).thenAnswer(invocation -> {
            RegistroClinico item = invocation.getArgument(0);
            item.setIdRegistro(2);
            return item;
        });
        service.registrar(10, updateRequest("Consulta preventiva nueva"), jwt("1", "ADMIN"));
        when(usuarios.findById(22)).thenReturn(Optional.of(usuario(22)));
        when(registros.findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(10))
                .thenReturn(List.of(newVisit, oldVisit));
        when(pdf.generar(any())).thenAnswer(invocation -> new HistorialClinicoPdfService()
                .generar(invocation.getArgument(0)));

        String generatedPdf = new String(service.descargarPdf(10, jwt("1", "ADMIN")), java.nio.charset.StandardCharsets.ISO_8859_1);

        assertTrue(generatedPdf.contains("Consulta preventiva nueva"));
        assertTrue(generatedPdf.contains("Control preventivo"));
        verify(registros).findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(10);
    }

    private static HistorialClinicoUpdateRequest updateRequest(String reason) {
        return new HistorialClinicoUpdateRequest(LocalDate.parse("2026-03-01"), reason, "Dra. Ejemplo",
                "Buen estado general", "Sin hallazgos relevantes", "Examen preventivo", "Control anual");
    }

    private static Jwt jwt(String subject, String role) {
        return Jwt.withTokenValue("test-token").header("alg", "none").subject(subject).claim("rol", role).build();
    }
    private static Mascota mascota(int id, int owner) {
        Mascota pet = new Mascota(); pet.setIdMascota(id); pet.setIdUsuario(owner); pet.setNombre("Luna");
        pet.setTipo("Perro"); pet.setRaza("Mestiza"); pet.setEdad(3); return pet;
    }
    private static Usuario usuario(int id) {
        Usuario owner = new Usuario(); owner.setIdUsuario(id); owner.setNombre("Cliente"); owner.setApellido("Ejemplo"); return owner;
    }
    private static RegistroClinico registro(int id, int petId, String date) {
        RegistroClinico row = new RegistroClinico(); row.setIdRegistro(id); row.setIdMascota(petId);
        row.setFechaAtencion(LocalDate.parse(date)); row.setMotivoConsulta("Control preventivo");
        row.setVeterinario("Dra. Ejemplo"); row.setEvaluacionGeneral("Buen estado general");
        row.setObservacionesClinicas("Sin signos de alarma"); row.setTratamientoProcedimiento("Evaluación general");
        row.setRecomendacionesSeguimiento("Control anual"); return row;
    }
}
