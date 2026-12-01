package com.vitavet.backend.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.EstadoUsuario;
import com.vitavet.backend.model.Mascota;
import com.vitavet.backend.model.Pago;
import com.vitavet.backend.model.Rol;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Usuario;
import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.repository.RegistroClinicoRepository;
import com.vitavet.backend.repository.PagoRepository;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import com.vitavet.backend.repository.VeterinarioRepository;
import com.vitavet.backend.service.AuditoriaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.dao.DataIntegrityViolationException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.data.domain.Page;
import org.mockito.ArgumentCaptor;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
        "vitavet.veterinarios.image-directory=${java.io.tmpdir}/vitavet-test-veterinarios",
        "vitavet.mascotas.image-directory=${java.io.tmpdir}/vitavet-test-private-pets",
        "vitavet.pagos.image-directory=${java.io.tmpdir}/vitavet-test-private-payments"
})
@AutoConfigureMockMvc
class AuthorizationIntegrationTest {

    // This suite intentionally excludes JPA infrastructure; keep audit side effects mocked.
    @MockitoBean
    private AuditoriaService auditoria;

    @MockitoBean
    private com.vitavet.backend.repository.OpcionCatalogoRepository opcionesCatalogo;

    @org.junit.jupiter.api.BeforeEach
    void catalogosExistentes() {
        when(opcionesCatalogo.existsByCategoriaAndEtiqueta("tipo_animal", "Perro")).thenReturn(true);
        when(opcionesCatalogo.existsByCategoriaAndEtiqueta("sexo", "Hembra")).thenReturn(true);
    }

    @Test
    void informesAuditoriaSoloEstanDisponiblesParaAdmin() throws Exception {
        mockMvc.perform(get("/api/auditoria")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auditoria").header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isForbidden());
        when(auditoria.listar(any(), any(), any(), any(), any(), any(), eq(0), eq(25))).thenReturn(Page.empty());
        mockMvc.perform(get("/api/auditoria").header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void catalogosDeMascotasDevuelvenOpcionesAClienteYAdminConAutenticacion() throws Exception {
        String[][] rutas = {{"tipos-animal", "tipo_animal", "Perro"},
                {"sexos", "sexo", "Hembra"}};
        for (String[] ruta : rutas) {
            when(opcionesCatalogo.findByCategoriaOrderByIdAsc(ruta[1])).thenReturn(List.of(
                    new com.vitavet.backend.model.OpcionCatalogo(1, ruta[1], ruta[2])));
            String url = "/api/catalogos/" + ruta[0];
            mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(url).header("Authorization", bearer(token(8, Rol.CLIENTE))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(1))
                    .andExpect(jsonPath("$[0].etiqueta").value(ruta[2]));
            mockMvc.perform(get(url).header("Authorization", bearer(token(6, Rol.ADMIN))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(1))
                    .andExpect(jsonPath("$[0].etiqueta").value(ruta[2]));
        }
        mockMvc.perform(post("/api/catalogos/sexos").header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void mascotasRechazanOpcionesAjenasAlCatalogoEnAltaYEdicion() throws Exception {
        when(mascotaRepository.findById(21)).thenReturn(Optional.of(mascota(21, 8)));
        String valido = "{\"idUsuario\":8,\"nombre\":\"Luna\",\"tipo\":\"Perro\",\"raza\":\"Mestiza\",\"sexo\":\"Hembra\",\"edad\":4}";
        for (String json : List.of(valido.replace("Perro", "Inexistente"), valido.replace("Hembra", "Inexistente"))) {
            mockMvc.perform(post("/api/mascotas").header("Authorization", bearer(token(6, Rol.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(put("/api/mascotas/21").header("Authorization", bearer(token(6, Rol.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest());
        }
        verify(mascotaRepository, never()).save(any());
    }

    @Test
    void clienteSoloActualizaLaFotografiaDeSuMascota() throws Exception {
        when(mascotaRepository.findByIdMascotaAndIdUsuario(21, 8))
                .thenReturn(Optional.of(mascota(21, 8)));
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2,
                java.awt.image.BufferedImage.TYPE_INT_RGB), "png", output);
        org.springframework.mock.web.MockMultipartFile photo = new org.springframework.mock.web.MockMultipartFile(
                "foto", "luna.png", "image/png", output.toByteArray());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/mascotas/21/foto").file(photo)
                        .with(request -> { request.setMethod("PUT"); return request; })
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idMascota").value(21))
                .andExpect(jsonPath("$.fotoUrl").value("/api/mascotas/21/foto"));

        mockMvc.perform(get("/api/mascotas/21/foto")
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType(MediaType.IMAGE_PNG))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes(output.toByteArray()));

        mockMvc.perform(get("/api/mascotas/21/foto")
                        .header("Authorization", bearer(token(9, Rol.CLIENTE))))
                .andExpect(status().isNotFound());

        when(mascotaRepository.findById(21)).thenReturn(Optional.of(mascota(21, 8)));
        mockMvc.perform(get("/api/mascotas/21/foto")
                        .header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes(output.toByteArray()));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/mascotas/21/foto").file(photo)
                        .with(request -> { request.setMethod("PUT"); return request; })
                        .header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idMascota").value(21));

        org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.exists(java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"), "vitavet-test-veterinarios", "mascota-21.png")));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/mascotas/21/foto").file(photo)
                        .with(request -> { request.setMethod("PUT"); return request; })
                        .header("Authorization", bearer(token(9, Rol.CLIENTE))))
                .andExpect(status().isNotFound());
        verify(mascotaRepository, never()).save(any());
    }

    @Test
    void clienteRegistraYapePlinConMontoDelServicioYComprobantePrivado() throws Exception {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2,
                java.awt.image.BufferedImage.TYPE_INT_RGB), "png", output);
        Servicio service = servicioParaReserva();
        service.setPrecio(87.50);
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service));
        java.util.concurrent.atomic.AtomicInteger paymentIds = new java.util.concurrent.atomic.AtomicInteger(150);
        java.util.List<Pago> savedPayments = new java.util.ArrayList<>();
        when(pagoRepository.saveAndFlush(any(Pago.class))).thenAnswer(invocation -> {
            Pago pago = invocation.getArgument(0);
            pago.setIdPago(paymentIds.incrementAndGet());
            return pago;
        });
        when(pagoRepository.save(any(Pago.class))).thenAnswer(invocation -> {
            Pago pago = invocation.getArgument(0);
            savedPayments.add(pago);
            return pago;
        });

        for (String method : List.of("yape", "plin")) {
            int appointmentId = method.equals("yape") ? 31 : 32;
            Cita appointment = cita(appointmentId, 21, "Programada");
            when(citaRepository.findByIdForUpdate(appointmentId)).thenReturn(Optional.of(appointment));
            when(citaRepository.existsByIdCitaAndUsuarioId(appointmentId, 8)).thenReturn(true);
            when(pagoRepository.findByIdCita(appointmentId)).thenReturn(Optional.empty());
            org.springframework.mock.web.MockMultipartFile proof = new org.springframework.mock.web.MockMultipartFile(
                    "comprobante", "transferencia.png", "image/png", output.toByteArray());

            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .multipart("/api/pagos/registrar").file(proof)
                            .param("idCita", String.valueOf(appointmentId))
                            .param("modalidad", "online").param("metodo", method)
                            .param("numeroOperacion", "OP-" + method)
                            .param("monto", "0.01")
                            .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.idCita").value(appointmentId))
                    .andExpect(jsonPath("$.metodo").value(method))
                    .andExpect(jsonPath("$.monto").value(87.5))
                    .andExpect(jsonPath("$.estado").value("Pendiente"))
                    .andExpect(jsonPath("$.comprobanteRef").value(org.hamcrest.Matchers.matchesPattern("^[a-f0-9-]{36}\\.png$")));
        }
        when(pagoRepository.findByIdPagoAndUsuarioId(151, 8)).thenReturn(Optional.of(savedPayments.get(0)));
        when(citaRepository.findById(31)).thenReturn(Optional.of(cita(31, 21, "Programada")));
        when(pagoRepository.findByIdPagoAndUsuarioId(152, 8)).thenReturn(Optional.of(savedPayments.get(1)));
        when(pagoRepository.findById(152)).thenReturn(Optional.of(savedPayments.get(1)));
        mockMvc.perform(get("/api/pagos/151/comprobante")
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().contentType(MediaType.IMAGE_PNG));
        mockMvc.perform(get("/api/pagos/151/comprobante")
                        .header("Authorization", bearer(token(9, Rol.CLIENTE))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/pagos/152/comprobante")
                        .header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/pagos/151/comprobante")).andExpect(status().isUnauthorized());

        Mascota pet = mascota(21, 8);
        Usuario owner = usuario(8, Rol.CLIENTE);
        Veterinario vet = veterinarioParaReserva();
        vet.setNombre("Valeria"); vet.setApellido("Torres");
        when(mascotaRepository.findById(21)).thenReturn(Optional.of(pet));
        when(usuarioRepository.findById(8)).thenReturn(Optional.of(owner));
        when(veterinarioRepository.findById(1)).thenReturn(Optional.of(vet));
        when(pagoRepository.findByIdPagoAndUsuarioId(151, 8)).thenReturn(Optional.of(savedPayments.get(0)));
        mockMvc.perform(get("/api/pagos/151/pdf")
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType(MediaType.APPLICATION_PDF));
        mockMvc.perform(get("/api/pagos/151/pdf")
                        .header("Authorization", bearer(token(9, Rol.CLIENTE))))
                .andExpect(status().isNotFound());
    }

    @Test
    void reintentoIdenticoDePagoNoCreaUnSegundoRegistro() throws Exception {
        Cita appointment = cita(34, 21, "Programada");
        Pago existing = pago(153, 34, 87.50, "PENDIENTE_VERIFICACION");
        existing.setMetodo("plin");
        existing.setNumeroOperacion("OP-PLIN-34");
        existing.setComprobanteRef("ef18b7e4-f012-4df9-95bc-f350243552b1.png");
        when(citaRepository.findByIdForUpdate(34)).thenReturn(Optional.of(appointment));
        when(citaRepository.existsByIdCitaAndUsuarioId(34, 8)).thenReturn(true);
        when(pagoRepository.findByIdCita(34)).thenReturn(Optional.of(existing));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/pagos/registrar")
                        .param("idCita", "34").param("modalidad", "online")
                        .param("metodo", "plin").param("numeroOperacion", "OP-PLIN-34")
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.idPago").value(153));
        verify(pagoRepository, never()).saveAndFlush(any(Pago.class));
    }

    @Test
    void pagoNoPermiteTarjetaClienteNiAccesoAComprobanteDeOtroCliente() throws Exception {
        Cita appointment = cita(33, 21, "Programada");
        when(citaRepository.findByIdForUpdate(33)).thenReturn(Optional.of(appointment));
        when(citaRepository.existsByIdCitaAndUsuarioId(33, 8)).thenReturn(true);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/pagos/registrar")
                        .param("idCita", "33").param("modalidad", "online")
                        .param("metodo", "tarjeta").param("numeroOperacion", "OP-33")
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/pagos/151/comprobante")
                        .header("Authorization", bearer(token(9, Rol.CLIENTE))))
                .andExpect(status().isNotFound());
        verify(pagoRepository, never()).saveAndFlush(any(Pago.class));
    }

    @Test
    void soloAdminApruebaORechazaPagoYMotivoEsObligatorio() throws Exception {
        Pago payment = pago(152, 31, 87.50, "PENDIENTE_VERIFICACION");
        payment.setComprobanteRef("ef18b7e4-f012-4df9-95bc-f350243552b1.png");
        when(pagoRepository.findByIdForUpdate(152)).thenReturn(Optional.of(payment));
        when(pagoRepository.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/pagos/152/verificacion")
                        .header("Authorization", bearer(token(8, Rol.CLIENTE)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"VERIFICADO\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/pagos/152/verificacion")
                        .header("Authorization", bearer(token(6, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"RECHAZADO\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/pagos/152/verificacion")
                        .header("Authorization", bearer(token(6, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"RECHAZADO\",\"motivo\":\"Comprobante ilegible\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADO"))
                .andExpect(jsonPath("$.motivoRechazo").value("Comprobante ilegible"));
    }

    @Test
    void tarjetaSinPasarelaNoPuedeMarcarseComoPagoVerificado() throws Exception {
        Pago payment = pago(154, 31, 87.50, "Pendiente");
        payment.setMetodo("tarjeta");
        when(pagoRepository.findByIdForUpdate(154)).thenReturn(Optional.of(payment));

        mockMvc.perform(post("/api/pagos/154/verificacion")
                        .header("Authorization", bearer(token(6, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"VERIFICADO\"}"))
                .andExpect(status().isConflict());

        org.junit.jupiter.api.Assertions.assertEquals("Pendiente", payment.getEstado());
        verify(pagoRepository, never()).save(any(Pago.class));
    }

    @Test
    void catalogoEspecialidadesRetiradoNoExponeDatos() throws Exception {
        String url = "/api/catalogos/especialidades";
        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(url).header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(url).header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isNotFound());
        org.mockito.Mockito.verifyNoInteractions(opcionesCatalogo);
    }

    @Test
    void veterinariosAceptanEspecialidadLibreSinConsultarCatalogos() throws Exception {
        String json = "{\"nombre\":\"Ana\",\"apellido\":\"Vega\",\"especialidad\":\"Medicina interna\",\"correo\":\"ana@vitavet.test\",\"telefono\":\"999999999\",\"fotoUrl\":\"../assets/images/veterinarios/ana-vega.png\"}";
        when(veterinarioRepository.findById(1)).thenReturn(Optional.of(new Veterinario()));
        String auth = bearer(token(6, Rol.ADMIN));
        when(veterinarioRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        mockMvc.perform(post("/api/veterinarios").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk())
                .andExpect(jsonPath("$.especialidad").value("Medicina interna"));
        mockMvc.perform(put("/api/veterinarios/1").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk())
                .andExpect(jsonPath("$.especialidad").value("Medicina interna"));
        org.mockito.Mockito.verifyNoInteractions(opcionesCatalogo);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private UsuarioRepository usuarioRepository;

    @MockitoBean
    private MascotaRepository mascotaRepository;

    @MockitoBean
    private RegistroClinicoRepository registroClinicoRepository;

    @MockitoBean
    private CitaRepository citaRepository;

    @MockitoBean
    private PagoRepository pagoRepository;

    @MockitoBean
    private VeterinarioRepository veterinarioRepository;

    @MockitoBean
    private ServicioRepository servicioRepository;

    private static final String REGISTRO = "{\"nombre\":\" Sofia \",\"apellido\":\" Perez \","
            + "\"dni\":\"12345678\",\"correo\":\"sofia@example.com\","
            + "\"telefono\":\"999999999\",\"password\":\"clave-segura\"}";

    @Test
    void loginDeniegaEstadosNoActivosSinTokenNiSesion() throws Exception {
        for (EstadoUsuario estado : List.of(EstadoUsuario.PENDIENTE, EstadoUsuario.ANULADO)) {
            Usuario usuario = usuario(8, Rol.CLIENTE);
            usuario.setEstado(estado);
            usuario.setPassword(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                    .encode("clave-segura"));
            when(usuarioRepository.findByCorreo(usuario.getCorreo())).thenReturn(Optional.of(usuario));
            var resultado = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"correo\":\"usuario8@vitavet.test\",\"password\":\"clave-segura\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").isString())
                    .andExpect(jsonPath("$.token").doesNotExist())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                            .doesNotExist("Set-Cookie"))
                    .andReturn();
            org.junit.jupiter.api.Assertions.assertNull(resultado.getRequest().getSession(false));
        }
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void loginIncorrectoNoRevelaEstadoNiExistencia() throws Exception {
        Usuario usuario = usuario(8, Rol.CLIENTE);
        usuario.setEstado(EstadoUsuario.PENDIENTE);
        usuario.setPassword("clave-segura");
        when(usuarioRepository.findByCorreo(usuario.getCorreo())).thenReturn(Optional.of(usuario));
        for (String correo : List.of(usuario.getCorreo(), "inexistente@vitavet.test")) {
            mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"correo\":\"" + correo + "\",\"password\":\"incorrecta\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Correo o contraseña incorrectos"))
                    .andExpect(jsonPath("$.token").doesNotExist());
        }
    }

    @Test
    void loginAdminActivoConservaAccesoAdministrativo() throws Exception {
        Usuario admin = usuario(6, Rol.ADMIN);
        admin.setEstado(EstadoUsuario.ACTIVO);
        admin.setPassword(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                .encode("clave-segura"));
        when(usuarioRepository.findByCorreo(admin.getCorreo())).thenReturn(Optional.of(admin));
        when(usuarioRepository.findAll()).thenReturn(List.of(admin));
        var resultado = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correo\":\"usuario6@vitavet.test\",\"password\":\"clave-segura\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("ADMIN")).andReturn();
        String jwt = new tools.jackson.databind.ObjectMapper()
                .readTree(resultado.getResponse().getContentAsString()).get("token").asString();
        mockMvc.perform(get("/api/usuarios").header("Authorization", bearer(jwt)))
                .andExpect(status().isOk());
    }

    @Test
    void registroPublicoCodificaPasswordYFijaPrivilegiosSinExponerPassword() throws Exception {
        mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON)
                        .content(REGISTRO.replace("}", ",\"rol\":\"ADMIN\",\"estado\":\"ACTIVO\",\"nombreUsuario\":\"impuesto\"}")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.password").doesNotExist());
        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).saveAndFlush(captor.capture());
        Usuario creado = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("Sofia", creado.getNombre());
        org.junit.jupiter.api.Assertions.assertEquals("Perez", creado.getApellido());
        org.junit.jupiter.api.Assertions.assertTrue(creado.getNombreUsuario().matches("u_[0-9a-f]{32}"));
        org.junit.jupiter.api.Assertions.assertEquals(Rol.CLIENTE, creado.getRol());
        org.junit.jupiter.api.Assertions.assertEquals(EstadoUsuario.PENDIENTE, creado.getEstado());
        org.junit.jupiter.api.Assertions.assertTrue(
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                        .matches("clave-segura", creado.getPassword()));
    }

    @Test
    void registroIgnoraPrivilegiosEIdentidadEnTodasLasCombinaciones() throws Exception {
        int solicitudes = 0;
        for (String rol : List.of("CLIENTE", "ADMIN")) {
            for (String estado : List.of("PENDIENTE", "ACTIVO")) {
                String extras = ",\"rol\":\"" + rol + "\",\"perfil\":\"" + rol
                        + "\",\"estado\":\"" + estado + "\",\"idUsuario\":6,\"nombreUsuario\":\"impuesto\"}";
                mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON)
                                .content(REGISTRO.replace("}", extras)))
                        .andExpect(status().isCreated());
                solicitudes++;
            }
        }
        var captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository, org.mockito.Mockito.times(solicitudes)).saveAndFlush(captor.capture());
        for (Usuario creado : captor.getAllValues()) {
            org.junit.jupiter.api.Assertions.assertNull(creado.getIdUsuario());
            org.junit.jupiter.api.Assertions.assertEquals(Rol.CLIENTE, creado.getRol());
            org.junit.jupiter.api.Assertions.assertEquals(EstadoUsuario.PENDIENTE, creado.getEstado());
            org.junit.jupiter.api.Assertions.assertTrue(creado.getNombreUsuario().matches("u_[0-9a-f]{32}"));
            org.junit.jupiter.api.Assertions.assertTrue(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                    .matches("clave-segura", creado.getPassword()));
        }
        verify(usuarioRepository, never()).save(any());
        verify(usuarioRepository, never()).findById(any());
    }

    @Test
    void registroRechazaCamposInvalidosSinGuardar() throws Exception {
        var mapper = new tools.jackson.databind.ObjectMapper();
        for (String campo : List.of("nombre", "apellido", "dni", "correo", "telefono", "password")) {
            for (String valor : List.of("", " ", "x".repeat(256))) {
                var json = mapper.readTree(REGISTRO).deepCopy();
                ((tools.jackson.databind.node.ObjectNode) json).put(campo, valor);
                mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(json)))
                        .andExpect(status().isBadRequest());
            }
            var json = mapper.readTree(REGISTRO).deepCopy();
            ((tools.jackson.databind.node.ObjectNode) json).remove(campo);
            mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(json)))
                    .andExpect(status().isBadRequest());
        }
        for (String invalido : List.of(REGISTRO.replace("sofia@example.com", "correo-invalido"),
                REGISTRO.replace("clave-segura", "corta"),
                REGISTRO.replace("clave-segura", "\u00e1".repeat(37)))) {
            mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON).content(invalido))
                    .andExpect(status().isBadRequest());
        }
        verify(usuarioRepository, never()).saveAndFlush(any());
    }

    @Test
    void registroRechazaCadaIdentidadDuplicada() throws Exception {
        when(usuarioRepository.existsByDni("12345678")).thenReturn(true);
        comprobarConflictoRegistro();
        when(usuarioRepository.existsByDni("12345678")).thenReturn(false);
        when(usuarioRepository.existsByCorreo("sofia@example.com")).thenReturn(true);
        comprobarConflictoRegistro();
        verify(usuarioRepository, never()).saveAndFlush(any());
    }

    private void comprobarConflictoRegistro() throws Exception {
        mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON).content(REGISTRO))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").isString());
    }

    @Test
    void registroCapturaConflictoConcurrenteSinExponerSql() throws Exception {
        when(usuarioRepository.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("SQL detalle interno secreto"));
        mockMvc.perform(post("/api/auth/registro").contentType(MediaType.APPLICATION_JSON).content(REGISTRO))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SQL"))));
    }

    @Test
    void registroSoloAbrePostEnRutaExacta() throws Exception {
        mockMvc.perform(get("/api/auth/registro")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/auth/registro")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/otra")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/registro/extra")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content(REGISTRO))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/usuarios").header("Authorization", bearer(token(8, Rol.CLIENTE)))
                        .contentType(MediaType.APPLICATION_JSON).content(REGISTRO))
                .andExpect(status().isForbidden());
        verify(usuarioRepository, never()).saveAndFlush(any());
    }

    @Test
    void endpointsPrivadosRechazanSolicitudesSinJwtYConJwtInvalido() throws Exception {
        mockMvc.perform(get("/api/mascotas"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/mascotas").header("Authorization", "Bearer token-invalido"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clienteNoPuedeAdministrarUsuariosServiciosNiVeterinarios() throws Exception {
        String token = token(8, Rol.CLIENTE);

        mockMvc.perform(get("/api/usuarios").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/usuarios/8").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rol\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/servicios").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/veterinarios/1").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());

        verify(usuarioRepository, never()).findAll();
        verify(servicioRepository, never()).save(any());
        verify(veterinarioRepository, never()).deleteById(any());
    }

    @Test
    void clientePuedeConsultarDatosCompartidosYPerfilPropio() throws Exception {
        String token = token(8, Rol.CLIENTE);
        when(veterinarioRepository.findAll()).thenReturn(List.of(new Veterinario()));
        when(servicioRepository.findAll()).thenReturn(List.of(new Servicio()));
        when(usuarioRepository.findById(8)).thenReturn(Optional.of(usuario(8, Rol.CLIENTE)));

        mockMvc.perform(get("/api/veterinarios").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/servicios").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/usuarios/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idUsuario").value(8))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void clienteSoloListaMascotasPropiasYNoPuedeConsultarUnaAjena() throws Exception {
        String token = token(8, Rol.CLIENTE);
        Mascota mascotaPropia = new Mascota();
        mascotaPropia.setIdMascota(21);
        mascotaPropia.setIdUsuario(8);
        mascotaPropia.setNombre("Luna");
        when(mascotaRepository.findByIdUsuario(8)).thenReturn(List.of(mascotaPropia));
        when(mascotaRepository.findByIdMascotaAndIdUsuario(99, 8)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/mascotas").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idUsuario").value(8));
        mockMvc.perform(get("/api/mascotas/99").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());

        verify(mascotaRepository, never()).findAll();
        verify(mascotaRepository).findByIdMascotaAndIdUsuario(99, 8);
    }

    @Test
    void clienteNoPuedeAsignarMascotaAOtroUsuarioNiCambiarPropietarioAlEditar() throws Exception {
        String token = token(8, Rol.CLIENTE);
        when(mascotaRepository.save(any(Mascota.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mascotaRepository.findByIdMascotaAndIdUsuario(21, 8))
                .thenAnswer(invocation -> Optional.of(mascota(21, 8)));

        mockMvc.perform(post("/api/mascotas").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idUsuario\":999,\"nombre\":\"Luna\",\"tipo\":\"Perro\",\"raza\":\"Mestiza\",\"sexo\":\"Hembra\",\"edad\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idUsuario").value(8));

        mockMvc.perform(put("/api/mascotas/21").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idUsuario\":999,\"nombre\":\"Luna actualizada\",\"tipo\":\"Perro\",\"raza\":\"Mestiza\",\"sexo\":\"Hembra\",\"edad\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idUsuario").value(8));
    }

    @Test
    void ingresosMensualesSoloSonAccesiblesParaAdmin() throws Exception {
        int year = java.time.Year.now(java.time.ZoneId.of("America/Lima")).getValue();
        when(pagoRepository.findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
                org.mockito.ArgumentMatchers.eq("VERIFICADO"), any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/api/pagos/ingresos-mensuales").param("anio", String.valueOf(year))
                        .header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isForbidden());
        verify(pagoRepository, never()).findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
                org.mockito.ArgumentMatchers.anyString(), any(), any());

        mockMvc.perform(get("/api/pagos/ingresos-mensuales").param("anio", String.valueOf(year))
                        .header("Authorization", bearer(token(6, Rol.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anio").value(year))
                .andExpect(jsonPath("$.meses.length()").value(12))
                .andExpect(jsonPath("$.totalAnual").value(0.0));
        verify(pagoRepository).findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
                org.mockito.ArgumentMatchers.eq("VERIFICADO"), any(), any());
    }

    @Test
    void clienteFiltraCitasYPagosYNoPuedeCrearConRelacionesAjena() throws Exception {
        String token = token(8, Rol.CLIENTE);
        Cita cita = new Cita();
        cita.setIdCita(31);
        cita.setIdMascota(21);
        Pago pago = new Pago();
        pago.setIdPago(41);
        pago.setIdCita(31);
        when(citaRepository.findAllByUsuarioId(8)).thenReturn(List.of(cita));
        when(pagoRepository.findAllByUsuarioId(8)).thenReturn(List.of(pago));
        when(citaRepository.findByIdCitaAndUsuarioId(99, 8)).thenReturn(Optional.empty());
        when(pagoRepository.findByIdPagoAndUsuarioId(99, 8)).thenReturn(Optional.empty());
        when(mascotaRepository.existsByIdMascotaAndIdUsuario(99, 8)).thenReturn(false);
        when(citaRepository.existsByIdCitaAndUsuarioId(99, 8)).thenReturn(false);

        mockMvc.perform(get("/api/citas").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idCita").value(31));
        mockMvc.perform(get("/api/pagos").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idPago").value(41));
        mockMvc.perform(get("/api/citas/99").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/pagos/99").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/citas").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idMascota\":99,\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2026-10-01\",\"hora\":\"10:00:00\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/pagos").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idCita\":99,\"modalidad\":\"online\",\"metodo\":\"tarjeta\",\"monto\":80,\"estado\":\"pendiente\"}"))
                .andExpect(status().isNotFound());

        verify(citaRepository, never()).findAll();
        verify(citaRepository).findAllByUsuarioId(8);
        verify(pagoRepository, never()).findAll();
        verify(citaRepository, never()).save(any(Cita.class));
        verify(pagoRepository, never()).save(any(Pago.class));
    }

    @Test
    void clientePuedeCancelarCitaPropiaSinEliminarla() throws Exception {
        String token = token(8, Rol.CLIENTE);
        Cita cita = cita(31, 21, "Programada");
        when(citaRepository.findByIdCitaAndUsuarioId(31, 8)).thenReturn(Optional.of(cita));
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(cita));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        when(mascotaRepository.existsByIdMascotaAndIdUsuario(21, 8)).thenReturn(true);
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/citas/31").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(citaJson(21, "Cancelada")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("Cancelada"));

        ArgumentCaptor<Cita> captor = ArgumentCaptor.forClass(Cita.class);
        verify(citaRepository).save(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals("Cancelada", captor.getValue().getEstado());
        verify(citaRepository, never()).delete(any(Cita.class));
    }

    @Test
    void clienteCreaCitaPropiaSinEnviarEstadoYBackendLaMarcaProgramada() throws Exception {
        String token = token(8, Rol.CLIENTE);
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(servicioParaReserva()));
        when(citaRepository.findIntervalosProgramados(1, LocalDate.parse("2027-01-15"), null)).thenReturn(List.of());
        when(mascotaRepository.existsByIdMascotaAndIdUsuario(21, 8)).thenReturn(true);
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/citas").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idMascota\":21,\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2027-01-15\",\"hora\":\"12:00:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("Programada"));

        verify(mascotaRepository).existsByIdMascotaAndIdUsuario(21, 8);
    }

    @Test
    void adminCreaCitaParaMascotaAjenaSinEnviarEstadoYBackendLaMarcaProgramada() throws Exception {
        String token = token(6, Rol.ADMIN);
        when(mascotaRepository.existsById(99)).thenReturn(true);
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        Servicio service = servicioParaReserva();
        service.setPrecio(87.50);
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service));
        when(citaRepository.findIntervalosProgramados(1, LocalDate.parse("2027-01-15"), null)).thenReturn(List.of());
        Cita savedAppointment = cita(71, 99, "Programada");
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> {
            Cita saved = invocation.getArgument(0);
            saved.setIdCita(71);
            return saved;
        });
        when(citaRepository.findByIdForUpdate(71)).thenReturn(Optional.of(savedAppointment));
        when(pagoRepository.findByIdCita(71)).thenReturn(Optional.empty());
        when(pagoRepository.save(any(Pago.class))).thenAnswer(invocation -> {
            Pago payment = invocation.getArgument(0);
            payment.setIdPago(91);
            return payment;
        });

        mockMvc.perform(post("/api/citas").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idMascota\":99,\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2027-01-15\",\"hora\":\"12:00:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idMascota").value(99))
                .andExpect(jsonPath("$.estado").value("Programada"));

        verify(mascotaRepository, never()).existsByIdMascotaAndIdUsuario(any(), any());
        ArgumentCaptor<Pago> paymentCaptor = ArgumentCaptor.forClass(Pago.class);
        verify(pagoRepository).save(paymentCaptor.capture());
        Pago payment = paymentCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals(71, payment.getIdCita());
        org.junit.jupiter.api.Assertions.assertEquals(87.50, payment.getMonto());
        org.junit.jupiter.api.Assertions.assertEquals("Pendiente", payment.getEstado());
        org.junit.jupiter.api.Assertions.assertEquals("online", payment.getModalidad());
        org.junit.jupiter.api.Assertions.assertNull(payment.getMetodo());
        org.junit.jupiter.api.Assertions.assertNull(payment.getNumeroOperacion());
        org.junit.jupiter.api.Assertions.assertNull(payment.getComprobanteRef());
    }

    @Test
    void pagosDeCitasCreadasPorAdminSoloAparecenAlClienteDeCadaMascota() throws Exception {
        java.util.Map<Integer, Cita> appointments = new java.util.HashMap<>();
        java.util.Map<Integer, Pago> payments = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> ownerByPet = java.util.Map.of(21, 8, 22, 9);
        java.util.concurrent.atomic.AtomicInteger nextAppointmentId = new java.util.concurrent.atomic.AtomicInteger(500);
        java.util.concurrent.atomic.AtomicInteger nextPaymentId = new java.util.concurrent.atomic.AtomicInteger(600);
        when(mascotaRepository.existsById(21)).thenReturn(true);
        when(mascotaRepository.existsById(22)).thenReturn(true);
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        Servicio service = servicioParaReserva();
        service.setPrecio(72.40);
        when(servicioRepository.findById(1)).thenReturn(Optional.of(service));
        when(citaRepository.findIntervalosProgramados(1, LocalDate.parse("2027-01-16"), null)).thenReturn(List.of());
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> {
            Cita appointment = invocation.getArgument(0);
            appointment.setIdCita(nextAppointmentId.incrementAndGet());
            appointments.put(appointment.getIdCita(), appointment);
            return appointment;
        });
        when(citaRepository.findByIdForUpdate(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(invocation ->
                Optional.ofNullable(appointments.get(invocation.getArgument(0))));
        when(pagoRepository.findByIdCita(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(invocation ->
                payments.values().stream().filter(payment -> payment.getIdCita().equals(invocation.getArgument(0)))
                        .findFirst());
        when(pagoRepository.save(any(Pago.class))).thenAnswer(invocation -> {
            Pago payment = invocation.getArgument(0);
            payment.setIdPago(nextPaymentId.incrementAndGet());
            payments.put(payment.getIdCita(), payment);
            return payment;
        });
        when(pagoRepository.findAllByUsuarioId(8)).thenAnswer(invocation -> payments.values().stream()
                .filter(payment -> ownerByPet.get(appointments.get(payment.getIdCita()).getIdMascota()) == 8).toList());
        when(pagoRepository.findAllByUsuarioId(9)).thenAnswer(invocation -> payments.values().stream()
                .filter(payment -> ownerByPet.get(appointments.get(payment.getIdCita()).getIdMascota()) == 9).toList());

        for (int petId : List.of(21, 22)) {
            mockMvc.perform(post("/api/citas").header("Authorization", bearer(token(6, Rol.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"idMascota\":" + petId + ",\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2027-01-16\",\"hora\":\"12:00:00\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/pagos").header("Authorization", bearer(token(8, Rol.CLIENTE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idCita").value(501))
                .andExpect(jsonPath("$[0].monto").value(72.40))
                .andExpect(jsonPath("$[0].estado").value("Pendiente"));
        mockMvc.perform(get("/api/pagos").header("Authorization", bearer(token(9, Rol.CLIENTE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].idCita").value(502));
        org.junit.jupiter.api.Assertions.assertEquals(2, payments.size());
        org.junit.jupiter.api.Assertions.assertEquals(2, payments.values().stream()
                .map(Pago::getIdCita).distinct().count());
    }

    @Test
    void adminNoPuedeCrearCitaParaUnaMascotaInexistente() throws Exception {
        String token = token(6, Rol.ADMIN);
        when(mascotaRepository.existsById(999)).thenReturn(false);

        mockMvc.perform(post("/api/citas").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idMascota\":999,\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2027-01-15\",\"hora\":\"12:00:00\"}"))
                .andExpect(status().isNotFound());

        verify(veterinarioRepository, never()).findByIdForUpdate(any());
        verify(citaRepository, never()).save(any(Cita.class));
    }

    @Test
    void adminPuedeCompletarCitaProgramadaPeroNoPuedeReabrirla() throws Exception {
        String token = token(6, Rol.ADMIN);
        Cita cita = cita(51, 21, "Programada");
        when(citaRepository.findById(51)).thenReturn(Optional.of(cita));
        when(citaRepository.findByIdForUpdate(51)).thenReturn(Optional.of(cita));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        when(mascotaRepository.existsById(21)).thenReturn(true);
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/citas/51").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "cOmPlEtAdA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("Completada"));
        mockMvc.perform(put("/api/citas/51").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "Programada")))
                .andExpect(status().isConflict());

        org.junit.jupiter.api.Assertions.assertEquals("Completada", cita.getEstado());
        verify(citaRepository).save(cita);
    }

    @Test
    void adminPuedeCancelarCitaProgramada() throws Exception {
        String token = token(6, Rol.ADMIN);
        Cita cita = cita(53, 21, "Programada");
        when(citaRepository.findById(53)).thenReturn(Optional.of(cita));
        when(citaRepository.findByIdForUpdate(53)).thenReturn(Optional.of(cita));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/citas/53").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "Cancelada")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("Cancelada"));
    }

    @Test
    void adminNoPuedeCompletarCitaCanceladaNiUsarEstadosNoPermitidos() throws Exception {
        String token = token(6, Rol.ADMIN);
        Cita cita = cita(52, 21, "Cancelada");
        when(citaRepository.findById(52)).thenReturn(Optional.of(cita));
        when(citaRepository.findByIdForUpdate(52)).thenReturn(Optional.of(cita));

        mockMvc.perform(put("/api/citas/52").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "Completada")))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/api/citas/52").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "Atendida")))
                .andExpect(status().isBadRequest());

        org.junit.jupiter.api.Assertions.assertEquals("Cancelada", cita.getEstado());
        verify(citaRepository, never()).save(any(Cita.class));
    }

    @Test
    void clienteNoPuedeCancelarCitaAjenaNiCambiarSuMascota() throws Exception {
        String token = token(8, Rol.CLIENTE);
        when(citaRepository.findByIdCitaAndUsuarioId(32, 8)).thenReturn(Optional.empty());
        Cita propia = cita(31, 21, "Programada");
        when(citaRepository.findByIdCitaAndUsuarioId(31, 8)).thenReturn(Optional.of(propia));
        when(mascotaRepository.existsByIdMascotaAndIdUsuario(99, 8)).thenReturn(false);

        mockMvc.perform(put("/api/citas/32").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "Cancelada")))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/citas/31").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(99, "Cancelada")))
                .andExpect(status().isNotFound());

        org.junit.jupiter.api.Assertions.assertEquals(21, propia.getIdMascota());
        org.junit.jupiter.api.Assertions.assertEquals("Programada", propia.getEstado());
        verify(citaRepository, never()).save(any(Cita.class));
        verify(citaRepository, never()).delete(any(Cita.class));
    }

    @Test
    void clienteSoloPuedeTransicionarCitaProgramadaACancelada() throws Exception {
        String token = token(8, Rol.CLIENTE);
        when(mascotaRepository.existsByIdMascotaAndIdUsuario(21, 8)).thenReturn(true);
        for (String estadoSolicitado : List.of("Atendida", "Completada")) {
            when(citaRepository.findByIdCitaAndUsuarioId(31, 8))
                    .thenReturn(Optional.of(cita(31, 21, "Programada")));
            mockMvc.perform(put("/api/citas/31").header("Authorization", bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(citaJson(21, estadoSolicitado)))
                    .andExpect(status().isForbidden());
        }
        when(citaRepository.findByIdCitaAndUsuarioId(31, 8))
                .thenReturn(Optional.of(cita(31, 21, "Cancelada")));
        mockMvc.perform(put("/api/citas/31").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, "Cancelada")))
                .andExpect(status().isConflict());
        when(citaRepository.findByIdCitaAndUsuarioId(31, 8))
                .thenReturn(Optional.of(cita(31, 21, "Completada")));
        for (String estadoSolicitado : List.of("Cancelada", "Programada", "Completada")) {
            mockMvc.perform(put("/api/citas/31").header("Authorization", bearer(token))
                            .contentType(MediaType.APPLICATION_JSON).content(citaJson(21, estadoSolicitado)))
                    .andExpect(status().isConflict());
        }
        verify(citaRepository, never()).save(any(Cita.class));
    }

    @Test
    void clienteNoPuedeEliminarFisicamenteCitaPropia() throws Exception {
        String token = token(8, Rol.CLIENTE);
        mockMvc.perform(delete("/api/citas/31").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
        verify(citaRepository, never()).delete(any(Cita.class));
    }

    @Test
    void adminCancelsLogicallyWithoutDeletingTheAppointment() throws Exception {
        String token = token(6, Rol.ADMIN);
        Cita cita = cita(54, 21, "pRoGrAmAdA");
        when(citaRepository.findByIdForUpdate(54)).thenReturn(Optional.of(cita));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        when(citaRepository.save(cita)).thenReturn(cita);

        mockMvc.perform(delete("/api/citas/54").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        org.junit.jupiter.api.Assertions.assertEquals("Cancelada", cita.getEstado());
        verify(citaRepository).save(cita);
        verify(citaRepository, never()).delete(any(Cita.class));
    }

    @Test
    void clienteNoPuedeModificarPagoAjenoNiMontoOEstadoPropios() throws Exception {
        String token = token(8, Rol.CLIENTE);
        when(pagoRepository.findByIdPagoAndUsuarioId(41, 8)).thenReturn(Optional.empty());
        Pago propio = pago(42, 31, 80.0, "Pendiente");
        when(pagoRepository.findByIdPagoAndUsuarioId(42, 8)).thenReturn(Optional.of(propio));
        when(citaRepository.existsByIdCitaAndUsuarioId(31, 8)).thenReturn(true);
        when(citaRepository.existsByIdCitaAndUsuarioId(51, 8)).thenReturn(false);

        mockMvc.perform(put("/api/pagos/41").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(pagoJson(51, 90, "Pagado")))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/pagos/42").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(pagoJson(31, 90, "Pendiente")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/pagos/42").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(pagoJson(31, 80, "Pagado")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/pagos/42").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(pagoJson(51, 80, "Pendiente")))
                .andExpect(status().isNotFound());

        org.junit.jupiter.api.Assertions.assertEquals(80.0, propio.getMonto());
        org.junit.jupiter.api.Assertions.assertEquals("Pendiente", propio.getEstado());
        verify(pagoRepository, never()).save(any(Pago.class));
        verify(pagoRepository, never()).delete(any(Pago.class));
    }

    @Test
    void clientePuedeActualizarSoloModalidadYMetodoDePagoPropio() throws Exception {
        String token = token(8, Rol.CLIENTE);
        Pago propio = pago(42, 31, 80.0, "Pendiente");
        when(pagoRepository.findByIdPagoAndUsuarioId(42, 8)).thenReturn(Optional.of(propio));
        when(citaRepository.existsByIdCitaAndUsuarioId(31, 8)).thenReturn(true);
        when(pagoRepository.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/pagos/42").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idCita\":31,\"modalidad\":\"presencial\",\"metodo\":\"efectivo\",\"monto\":80,\"estado\":\"Pendiente\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modalidad").value("presencial"))
                .andExpect(jsonPath("$.metodo").value("efectivo"));
        org.junit.jupiter.api.Assertions.assertEquals(80.0, propio.getMonto());
        org.junit.jupiter.api.Assertions.assertEquals("Pendiente", propio.getEstado());
    }

    @Test
    void altaHeredadaAdminBloqueaLaCitaAntesDeComprobarDuplicados() throws Exception {
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(cita(31, 21, "Programada")));
        when(pagoRepository.findByIdCita(31)).thenReturn(Optional.of(pago(41, 31, 80.0, "Pendiente")));

        mockMvc.perform(post("/api/pagos").header("Authorization", bearer(token(6, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idCita\":31,\"modalidad\":\"presencial\",\"metodo\":\"efectivo\",\"monto\":80,\"estado\":\"Pendiente\"}"))
                .andExpect(status().isConflict());

        verify(citaRepository).findByIdForUpdate(31);
        verify(pagoRepository, never()).save(any(Pago.class));
    }

    @Test
    void adminPuedeConsultarYGestionarLosCrudAdministrativos() throws Exception {
        String token = token(6, Rol.ADMIN);
        when(usuarioRepository.findAll()).thenReturn(List.of(usuario(6, Rol.ADMIN)));
        when(mascotaRepository.findAll()).thenReturn(List.of(mascota(21, 8)));
        when(citaRepository.findAll()).thenReturn(List.of(new Cita()));
        when(pagoRepository.findAll()).thenReturn(List.of(new Pago()));
        when(veterinarioRepository.findAll()).thenReturn(List.of(new Veterinario()));
        when(servicioRepository.findAll()).thenReturn(List.of(new Servicio()));
        when(servicioRepository.save(any(Servicio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(get("/api/usuarios").header("Authorization", bearer(token))).andExpect(status().isOk());
        mockMvc.perform(get("/api/mascotas").header("Authorization", bearer(token))).andExpect(status().isOk());
        mockMvc.perform(get("/api/citas").header("Authorization", bearer(token))).andExpect(status().isOk());
        mockMvc.perform(get("/api/pagos").header("Authorization", bearer(token))).andExpect(status().isOk());
        mockMvc.perform(post("/api/servicios").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Consulta\",\"descripcion\":\"General\",\"precio\":80,\"duracionMinutos\":30}"))
                .andExpect(status().isOk());
    }

    @Test
    void listadoAdministrativoIncluyeDniNombreUsuarioYEstado() throws Exception {
        Usuario usuario = usuario(7, Rol.ADMIN);
        usuario.setDni("TEST-VV-0000000007");
        usuario.setNombreUsuario("admin_vitavet_7");
        usuario.setEstado(EstadoUsuario.ACTIVO);
        when(usuarioRepository.findAll()).thenReturn(List.of(usuario));

        mockMvc.perform(get("/api/usuarios")
                        .header("Authorization", bearer(token(7, Rol.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dni").value("TEST-VV-0000000007"))
                .andExpect(jsonPath("$[0].nombreUsuario").value("admin_vitavet_7"))
                .andExpect(jsonPath("$[0].estado").value("ACTIVO"))
                .andExpect(jsonPath("$[0].password").doesNotExist());
    }

    @Test
    void crearUsuarioRechazaDniDuplicadoSinGuardar() throws Exception {
        when(usuarioRepository.existsByCorreo("nuevo@vitavet.test")).thenReturn(false);
        when(usuarioRepository.existsByDni("TEST-VV-7")).thenReturn(true);

        mockMvc.perform(post("/api/usuarios")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(usuarioNuevoJson("TEST-VV-7", "nuevo_usuario")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El DNI ya está registrado"));

        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void crearUsuarioRechazaNombreUsuarioDuplicadoSinGuardar() throws Exception {
        when(usuarioRepository.existsByCorreo("nuevo@vitavet.test")).thenReturn(false);
        when(usuarioRepository.existsByDni("TEST-VV-NUEVO")).thenReturn(false);
        when(usuarioRepository.existsByNombreUsuario("usuario7")).thenReturn(true);

        mockMvc.perform(post("/api/usuarios")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(usuarioNuevoJson("TEST-VV-NUEVO", "usuario7")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El nombre de usuario ya está registrado"));

        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void crearUsuarioConIdentificadoresUnicosSeGuarda() throws Exception {
        when(usuarioRepository.existsByCorreo("nuevo@vitavet.test")).thenReturn(false);
        when(usuarioRepository.existsByDni("TEST-VV-NUEVO")).thenReturn(false);
        when(usuarioRepository.existsByNombreUsuario("nuevo_usuario")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/usuarios")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(usuarioNuevoJson("TEST-VV-NUEVO", "nuevo_usuario")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dni").value("TEST-VV-NUEVO"))
                .andExpect(jsonPath("$.nombreUsuario").value("nuevo_usuario"))
                .andExpect(jsonPath("$.password").doesNotExist());

        verify(usuarioRepository).save(any(Usuario.class));
    }

    @Test
    void actualizarUsuarioRechazaDniDeOtraCuentaConMensajeEspecifico() throws Exception {
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(usuario(6, Rol.ADMIN)));
        when(usuarioRepository.existsByCorreoAndIdUsuarioNot("usuario6@vitavet.test", 6)).thenReturn(false);
        when(usuarioRepository.existsByDniAndIdUsuarioNot("TEST-VV-7", 6)).thenReturn(true);

        mockMvc.perform(put("/api/usuarios/6")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"TEST-VV-7\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El DNI ya está registrado"));

        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void actualizarUsuarioRechazaNombreDeUsuarioDeOtraCuentaConMensajeEspecifico() throws Exception {
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(usuario(6, Rol.ADMIN)));
        when(usuarioRepository.existsByCorreoAndIdUsuarioNot("usuario6@vitavet.test", 6)).thenReturn(false);
        when(usuarioRepository.existsByDniAndIdUsuarioNot("TEST-VV-6", 6)).thenReturn(false);
        when(usuarioRepository.existsByNombreUsuarioAndIdUsuarioNot("usuario7", 6)).thenReturn(true);

        mockMvc.perform(put("/api/usuarios/6")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombreUsuario\":\"usuario7\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El nombre de usuario ya está registrado"));

        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void actualizarUsuarioPermiteConservarSusIdentificadoresActuales() throws Exception {
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(usuario(6, Rol.ADMIN)));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/usuarios/6")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"TEST-VV-6\",\"nombreUsuario\":\"usuario6\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dni").value("TEST-VV-6"))
                .andExpect(jsonPath("$.nombreUsuario").value("usuario6"));

        verify(usuarioRepository).existsByDniAndIdUsuarioNot("TEST-VV-6", 6);
        verify(usuarioRepository).existsByNombreUsuarioAndIdUsuarioNot("usuario6", 6);
    }

    @Test
    void conflictoDeIndiceUnicoEnBaseSeDevuelveConMensajeEspecifico() throws Exception {
        when(usuarioRepository.existsByCorreo("nuevo@vitavet.test")).thenReturn(false);
        when(usuarioRepository.existsByDni("TEST-VV-NUEVO")).thenReturn(false);
        when(usuarioRepository.existsByNombreUsuario("nuevo_usuario")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenThrow(
                new DataIntegrityViolationException("conflicto único",
                        new ConstraintViolationException("conflicto único", new SQLException(), "uq_usuario_dni")));

        mockMvc.perform(post("/api/usuarios")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(usuarioNuevoJson("TEST-VV-NUEVO", "nuevo_usuario")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El DNI ya está registrado"));
    }

    @Test
    void conflictoDeIndiceUnicoDeNombreUsuarioSeDevuelveConMensajeEspecifico() throws Exception {
        when(usuarioRepository.existsByCorreo("nuevo@vitavet.test")).thenReturn(false);
        when(usuarioRepository.existsByDni("TEST-VV-NUEVO")).thenReturn(false);
        when(usuarioRepository.existsByNombreUsuario("nuevo_usuario")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenThrow(
                new DataIntegrityViolationException("conflicto único",
                        new ConstraintViolationException("conflicto único", new SQLException(),
                                "vitavet.uq_usuario_nombre_usuario")));

        mockMvc.perform(post("/api/usuarios")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(usuarioNuevoJson("TEST-VV-NUEVO", "nuevo_usuario")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El nombre de usuario ya está registrado"));
    }

    @Test
    void conflictoConcurrenteDeDniAlEditarDevuelveMensajeEspecifico() throws Exception {
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(usuario(6, Rol.ADMIN)));
        when(usuarioRepository.save(any(Usuario.class))).thenThrow(
                new DataIntegrityViolationException("conflicto único",
                        new ConstraintViolationException("conflicto único", new SQLException(), "uq_usuario_dni")));

        mockMvc.perform(put("/api/usuarios/6")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"TEST-VV-NUEVO\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El DNI ya está registrado"));
    }

    @Test
    void conflictoConcurrenteDeNombreUsuarioAlEditarDevuelveMensajeEspecifico() throws Exception {
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(usuario(6, Rol.ADMIN)));
        when(usuarioRepository.save(any(Usuario.class))).thenThrow(
                new DataIntegrityViolationException("conflicto único",
                        new ConstraintViolationException("conflicto único", new SQLException(),
                                "uq_usuario_nombre_usuario")));

        mockMvc.perform(put("/api/usuarios/6")
                        .header("Authorization", bearer(token(7, Rol.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombreUsuario\":\"nuevo_usuario\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El nombre de usuario ya está registrado"));
    }

    @Test
    void adminPuedeActualizarYEliminarRegistrosDeTodosLosCrud() throws Exception {
        String token = token(6, Rol.ADMIN);
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(usuario(6, Rol.ADMIN)));
        when(usuarioRepository.existsById(6)).thenReturn(true);
        when(mascotaRepository.findById(21)).thenReturn(Optional.of(mascota(21, 8)));
        Cita adminAppointment = cita(31, 21, "Programada");
        when(citaRepository.findById(31)).thenReturn(Optional.of(adminAppointment));
        when(citaRepository.findByIdForUpdate(31)).thenReturn(Optional.of(adminAppointment));
        when(veterinarioRepository.findByIdForUpdate(1)).thenReturn(Optional.of(veterinarioParaReserva()));
        when(servicioRepository.findById(1)).thenReturn(Optional.of(servicioParaReserva()));
        when(citaRepository.findIntervalosProgramados(1, LocalDate.parse("2027-01-15"), 31)).thenReturn(List.of());
        when(mascotaRepository.existsById(21)).thenReturn(true);
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(pagoRepository.findById(41)).thenReturn(Optional.of(new Pago()));
        when(veterinarioRepository.findById(61)).thenReturn(Optional.of(new Veterinario()));
        when(veterinarioRepository.existsById(61)).thenReturn(true);
        when(servicioRepository.findById(51)).thenReturn(Optional.of(new Servicio()));
        when(servicioRepository.existsById(51)).thenReturn(true);

        mockMvc.perform(put("/api/usuarios/6").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Nicolas\",\"apellido\":\"Suarez\",\"correo\":\"nicolas@vitavet.test\",\"telefono\":\"999999999\",\"rol\":\"ADMIN\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/mascotas/21").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idUsuario\":8,\"nombre\":\"Luna\",\"tipo\":\"Perro\",\"raza\":\"Mestiza\",\"sexo\":\"Hembra\",\"edad\":4}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/citas/31").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idMascota\":21,\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2027-01-15\",\"hora\":\"10:00:00\",\"estado\":\"Programada\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/pagos/41").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idCita\":31,\"modalidad\":\"online\",\"metodo\":\"tarjeta\",\"monto\":80,\"estado\":\"pagado\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/veterinarios/61").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"apellido\":\"Vega\",\"especialidad\":\"General\",\"correo\":\"ana@vitavet.test\",\"telefono\":\"999999999\",\"fotoUrl\":\"../assets/images/veterinarios/ana-vega.png\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/servicios/51").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Consulta\",\"descripcion\":\"General\",\"precio\":80,\"duracionMinutos\":30}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/usuarios/6").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/mascotas/21").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/citas/31").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/pagos/41").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/veterinarios/61").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/servicios/51").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
    }

    @Test
    void clientePuedeActualizarSoloSuPerfilIgnorandoIdRolYPasswordDelBody() throws Exception {
        String token = token(8, Rol.CLIENTE);
        Usuario propio = usuario(8, Rol.CLIENTE);
        propio.setPassword("hash-original");
        when(usuarioRepository.findById(8)).thenReturn(Optional.of(propio));
        when(usuarioRepository.findByCorreo("nuevo@vitavet.test")).thenReturn(Optional.empty());
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/usuarios/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idUsuario\":999,\"nombre\":\"Test Nuevo\",\"apellido\":\"Mascota\","
                                + "\"correo\":\"nuevo@vitavet.test\",\"telefono\":\"987654321\","
                                + "\"rol\":\"ADMIN\",\"password\":\"password-atacante\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idUsuario").value(8))
                .andExpect(jsonPath("$.nombre").value("Test Nuevo"))
                .andExpect(jsonPath("$.apellido").value("Mascota"))
                .andExpect(jsonPath("$.correo").value("nuevo@vitavet.test"))
                .andExpect(jsonPath("$.telefono").value("987654321"))
                .andExpect(jsonPath("$.rol").value("CLIENTE"))
                .andExpect(jsonPath("$.password").doesNotExist());

        org.junit.jupiter.api.Assertions.assertEquals("hash-original", propio.getPassword());
        verify(usuarioRepository).findById(8);
        verify(usuarioRepository, never()).findById(999);

        mockMvc.perform(get("/api/usuarios/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Test Nuevo"))
                .andExpect(jsonPath("$.correo").value("nuevo@vitavet.test"));
    }

    @Test
    void adminPuedeActualizarSuPropioPerfilConMe() throws Exception {
        String token = token(6, Rol.ADMIN);
        Usuario propio = usuario(6, Rol.ADMIN);
        when(usuarioRepository.findById(6)).thenReturn(Optional.of(propio));
        when(usuarioRepository.findByCorreo("admin.nuevo@vitavet.test")).thenReturn(Optional.empty());
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(put("/api/usuarios/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Nicolas\",\"apellido\":\"Suarez\","
                                + "\"correo\":\"admin.nuevo@vitavet.test\",\"telefono\":\"987654321\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Nicolas"))
                .andExpect(jsonPath("$.rol").value("ADMIN"));
    }

    @Test
    void actualizarPerfilRechazaCamposObligatoriosVaciosYCorreoDuplicado() throws Exception {
        String token = token(8, Rol.CLIENTE);
        Usuario propio = usuario(8, Rol.CLIENTE);
        when(usuarioRepository.findById(8)).thenReturn(Optional.of(propio));
        when(usuarioRepository.findByCorreo("ocupado@vitavet.test"))
                .thenReturn(Optional.of(usuario(9, Rol.CLIENTE)));

        mockMvc.perform(put("/api/usuarios/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\" \",\"apellido\":\"Prueba\","
                                + "\"correo\":\"usuario8@vitavet.test\",\"telefono\":\"999999999\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/usuarios/me").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Usuario\",\"apellido\":\"Prueba\","
                                + "\"correo\":\"ocupado@vitavet.test\",\"telefono\":\"999999999\"}"))
                .andExpect(status().isConflict());

        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    @Test
    void clienteNoPuedeUsarPutAdministrativoPorId() throws Exception {
        mockMvc.perform(put("/api/usuarios/8").header("Authorization", bearer(token(8, Rol.CLIENTE)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Cambio\",\"apellido\":\"No autorizado\","
                                + "\"correo\":\"cambio@vitavet.test\",\"telefono\":\"999999999\"}"))
                .andExpect(status().isForbidden());
        verify(usuarioRepository, never()).save(any(Usuario.class));
    }

    private String token(Integer userId, Rol rol) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("correo", "usuario" + userId + "@vitavet.test")
                .claim("rol", rol.name())
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String usuarioNuevoJson(String dni, String nombreUsuario) {
        return "{\"nombre\":\"Nuevo\",\"apellido\":\"Usuario\",\"dni\":\"" + dni
                + "\",\"nombreUsuario\":\"" + nombreUsuario
                + "\",\"correo\":\"nuevo@vitavet.test\",\"telefono\":\"999999999\","
                + "\"password\":\"ClaveSegura123\"}";
    }

    private Usuario usuario(Integer id, Rol rol) {
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(id);
        usuario.setNombre("Usuario");
        usuario.setApellido("Prueba");
        usuario.setDni("TEST-VV-" + id);
        usuario.setNombreUsuario("usuario" + id);
        usuario.setCorreo("usuario" + id + "@vitavet.test");
        usuario.setPassword("hash-no-expuesto");
        usuario.setTelefono("999999999");
        usuario.setRol(rol);
        usuario.setEstado(EstadoUsuario.PENDIENTE);
        return usuario;
    }

    private Mascota mascota(Integer idMascota, Integer idUsuario) {
        Mascota mascota = new Mascota();
        mascota.setIdMascota(idMascota);
        mascota.setIdUsuario(idUsuario);
        mascota.setNombre("Luna");
        mascota.setTipo("Perro");
        mascota.setRaza("Mestiza");
        mascota.setSexo("Hembra");
        mascota.setEdad(3);
        return mascota;
    }

    private Veterinario veterinarioParaReserva() {
        Veterinario veterinario = new Veterinario();
        veterinario.setIdVeterinario(1);
        veterinario.setEspecialidad("Medicina general");
        return veterinario;
    }

    private Servicio servicioParaReserva() {
        Servicio servicio = new Servicio();
        servicio.setIdServicio(1);
        servicio.setNombre("Consulta general");
        servicio.setDuracionMinutos(50);
        return servicio;
    }

    private Cita cita(Integer idCita, Integer idMascota, String estado) {
        Cita cita = new Cita();
        cita.setIdCita(idCita);
        cita.setIdMascota(idMascota);
        cita.setIdVeterinario(1);
        cita.setIdServicio(1);
        cita.setFecha(LocalDate.parse("2026-10-01"));
        cita.setHora(java.time.LocalTime.of(10, 0));
        cita.setEstado(estado);
        return cita;
    }

    private Pago pago(Integer idPago, Integer idCita, Double monto, String estado) {
        Pago pago = new Pago();
        pago.setIdPago(idPago);
        pago.setIdCita(idCita);
        pago.setMonto(monto);
        pago.setEstado(estado);
        pago.setModalidad("online");
        pago.setMetodo("tarjeta");
        return pago;
    }

    private String citaJson(Integer idMascota, String estado) {
        return "{\"idMascota\":" + idMascota
                + ",\"idVeterinario\":1,\"idServicio\":1,\"fecha\":\"2026-10-01\","
                + "\"hora\":\"10:00:00\",\"estado\":\"" + estado + "\"}";
    }

    private String pagoJson(Integer idCita, int monto, String estado) {
        return "{\"idCita\":" + idCita
                + ",\"modalidad\":\"online\",\"metodo\":\"tarjeta\",\"monto\":" + monto
                + ",\"estado\":\"" + estado + "\"}";
    }
}
