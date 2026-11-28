package com.vitavet.backend.service;

import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.Mascota;
import com.vitavet.backend.model.Pago;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Usuario;
import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import com.vitavet.backend.repository.VeterinarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PagoPdfServiceTest {
    private final CitaRepository citas = mock(CitaRepository.class);
    private final MascotaRepository mascotas = mock(MascotaRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final ServicioRepository servicios = mock(ServicioRepository.class);
    private final VeterinarioRepository veterinarios = mock(VeterinarioRepository.class);
    private final PagoPdfService service = new PagoPdfService(citas, mascotas, usuarios, servicios, veterinarios);

    @BeforeEach
    void data() {
        Cita cita = new Cita();
        cita.setIdCita(31); cita.setIdMascota(21); cita.setIdServicio(51); cita.setIdVeterinario(61);
        cita.setFecha(LocalDate.of(2026, 12, 24)); cita.setHora(LocalTime.of(13, 0));
        cita.setEstado("Programada");
        Mascota pet = new Mascota(); pet.setIdMascota(21); pet.setIdUsuario(8); pet.setNombre("Luna");
        Usuario owner = new Usuario(); owner.setNombre("Sofia"); owner.setApellido("Perez");
        owner.setCorreo("sofia@example.test"); owner.setTelefono("999123456");
        Servicio consult = new Servicio(); consult.setNombre("Consulta general");
        Veterinario vet = new Veterinario(); vet.setNombre("Valeria"); vet.setApellido("Torres");
        vet.setEspecialidad("Medicina general");
        pet.setTipo("Perro"); pet.setRaza("Labrador");
        when(citas.findById(31)).thenReturn(Optional.of(cita));
        when(mascotas.findById(21)).thenReturn(Optional.of(pet));
        when(usuarios.findById(8)).thenReturn(Optional.of(owner));
        when(servicios.findById(51)).thenReturn(Optional.of(consult));
        when(veterinarios.findById(61)).thenReturn(Optional.of(vet));
    }

    @Test
    void generaConstanciaPendienteSinAfirmarPagoConfirmado() {
        Pago pago = payment("Pendiente");
        String pdf = new String(service.generar(pago), StandardCharsets.ISO_8859_1);
        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.contains("VV-PAG-000041"));
        assertTrue(pdf.contains("Sofia Perez"));
        assertTrue(pdf.contains("CONSTANCIA DE PAGO"));
        assertTrue(pdf.contains("PENDIENTE DE VERIFICACION. Esta constancia no acredita un pago bancario realizado."));
        assertTrue(pdf.contains("No es factura, boleta ni comprobante bancario."));
        assertTrue(pdf.contains("Correo: sofia@example.test"));
        assertTrue(pdf.contains("Telefono: 999123456"));
        assertTrue(pdf.contains("Especie: Perro"));
        assertTrue(pdf.contains("Raza: Labrador"));
        assertTrue(pdf.contains("Especialidad: Medicina general"));
        assertTrue(pdf.contains("Estado de la cita: Programada"));
    }

    @Test
    void generaConstanciaActualizadaCuandoElPagoEstaVerificado() {
        Pago pago = payment("VERIFICADO");
        pago.setFechaVerificacion(java.time.LocalDateTime.of(2026, 11, 27, 12, 0));
        String pdf = new String(service.generar(pago), StandardCharsets.ISO_8859_1);
        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.contains("Estado: PAGO VERIFICADO"));
        assertTrue(pdf.contains("Verificado: 27/11/2026 12:00"));
        assertTrue(!pdf.contains("PENDIENTE DE VERIFICACION"));
    }

    @Test
    void constanciaRechazadaNoLaMarcaComoVerificada() {
        Pago pago = payment("RECHAZADO");
        pago.setFechaVerificacion(java.time.LocalDateTime.of(2026, 11, 27, 12, 0));
        pago.setMotivoRechazo("Comprobante ilegible");
        String pdf = new String(service.generar(pago), StandardCharsets.ISO_8859_1);
        assertTrue(pdf.contains("Estado: PAGO RECHAZADO"));
        assertTrue(pdf.contains("Rechazado el: 27/11/2026 12:00"));
        assertTrue(pdf.contains("Motivo de rechazo: Comprobante ilegible"));
        assertTrue(!pdf.contains("Verificado:"));
    }

    @Test
    void solicitudDeTarjetaPendienteAclaraQueNoHuboCobro() {
        Pago pago = payment("Pendiente");
        pago.setMetodo("tarjeta");
        pago.setNumeroOperacion(null);
        String pdf = new String(service.generar(pago), StandardCharsets.ISO_8859_1);
        assertTrue(pdf.contains("Estado: SOLICITUD CON TARJETA PENDIENTE"));
        assertTrue(pdf.contains("No se proceso ningun cobro"));
        assertTrue(pdf.contains("no tiene pasarela"));
        assertTrue(!pdf.contains("4111111111111111"));
    }

    @Test
    void pagoPresencialPendienteGeneraConstanciaDeReservaConDatosRegistrados() {
        Pago pago = payment("Pendiente");
        pago.setModalidad("presencial");
        pago.setMetodo("efectivo");
        pago.setNumeroOperacion(null);
        String pdf = new String(service.generar(pago), StandardCharsets.ISO_8859_1);

        assertTrue(pdf.startsWith("%PDF-1.4"));
        assertTrue(pdf.contains("CONSTANCIA DE RESERVA"));
        assertTrue(pdf.contains("VV-RES-000031"));
        assertTrue(pdf.contains("Modalidad: Pago presencial"));
        assertTrue(pdf.contains("Estado: PAGO PRESENCIAL PENDIENTE"));
        assertTrue(pdf.contains("Estado de la cita: Programada"));
        assertTrue(pdf.contains("PAGO PRESENCIAL PENDIENTE. Esta constancia no acredita un pago realizado."));
        assertTrue(!pdf.contains("PAGO VERIFICADO"));
    }

    private Pago payment(String state) {
        Pago pago = new Pago();
        pago.setIdPago(41); pago.setIdCita(31); pago.setMonto(87.5); pago.setMetodo("yape");
        pago.setNumeroOperacion("OP-123456"); pago.setEstado(state);
        return pago;
    }
}
