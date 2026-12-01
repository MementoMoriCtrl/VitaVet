package com.vitavet.backend.service;

import com.vitavet.backend.model.Auditoria;
import com.vitavet.backend.model.ResultadoAuditoria;
import com.vitavet.backend.repository.AuditoriaRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuditoriaServiceTest {
    @Mock AuditoriaRepository repository;
    @Mock EntityManager entityManager;
    @Mock UsuarioRepository usuarios;
    @Mock AuditoriaWriter writer;

    @Test
    void registraResultadoYFechaGeneradaEnServidorSinGuardarDetallesExternos() {
        AuditoriaService service = new AuditoriaService(repository, entityManager, usuarios, writer);
        LocalDateTime antes = LocalDateTime.now().minusSeconds(1);

        service.registrarUsuario(17, "Ana Ejemplo", "CITAS", "CANCELAR", "Se canceló una cita.",
                "Cita", 38, ResultadoAuditoria.EXITOSA, null);

        ArgumentCaptor<Auditoria> captor = ArgumentCaptor.forClass(Auditoria.class);
        verify(writer).guardar(captor.capture());
        Auditoria event = captor.getValue();
        assertEquals(17, event.getIdUsuario());
        assertEquals("Ana Ejemplo", event.getUsuarioResponsable());
        assertEquals("CITAS", event.getModulo());
        assertEquals("38", event.getIdEntidad());
        assertEquals(ResultadoAuditoria.EXITOSA, event.getResultado());
        assertNotNull(event.getFechaHora());
        assertTrue(event.getFechaHora().isAfter(antes));
    }

    @Test
    void registraFalloDeLoginSinAsociarloAUnaCuentaNiRecibirCredenciales() {
        AuditoriaService service = new AuditoriaService(repository, entityManager, usuarios, writer);

        service.registrarUsuario(null, "Anónimo", "USUARIOS", "LOGIN_FALLIDO",
                "Intento de inicio de sesión no válido.", null, null, ResultadoAuditoria.FALLIDA, null);

        ArgumentCaptor<Auditoria> captor = ArgumentCaptor.forClass(Auditoria.class);
        verify(writer).guardar(captor.capture());
        assertNull(captor.getValue().getIdUsuario());
        assertEquals(ResultadoAuditoria.FALLIDA, captor.getValue().getResultado());
        assertNull(captor.getValue().getDetalles());
    }
}
