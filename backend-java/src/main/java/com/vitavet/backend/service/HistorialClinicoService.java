package com.vitavet.backend.service;

import com.vitavet.backend.dto.HistorialClinicoResponse;
import com.vitavet.backend.dto.HistorialClinicoUpdateRequest;
import com.vitavet.backend.model.Mascota;
import com.vitavet.backend.model.RegistroClinico;
import com.vitavet.backend.model.Usuario;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.repository.RegistroClinicoRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import com.vitavet.backend.security.JwtIdentity;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class HistorialClinicoService {
    private final MascotaRepository mascotas;
    private final RegistroClinicoRepository registros;
    private final UsuarioRepository usuarios;
    private final HistorialClinicoPdfService pdf;

    public HistorialClinicoService(MascotaRepository mascotas, RegistroClinicoRepository registros,
                                   UsuarioRepository usuarios, HistorialClinicoPdfService pdf) {
        this.mascotas = mascotas;
        this.registros = registros;
        this.usuarios = usuarios;
        this.pdf = pdf;
    }

    public HistorialClinicoResponse consultar(Integer idMascota, Jwt jwt) {
        Mascota mascota = (JwtIdentity.isAdmin(jwt)
                ? mascotas.findById(idMascota)
                : mascotas.findByIdMascotaAndIdUsuario(idMascota, JwtIdentity.userId(jwt)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la mascota."));
        Usuario propietario = usuarios.findById(mascota.getIdUsuario())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el propietario."));
        List<HistorialClinicoResponse.Registro> items = registros
                .findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(mascota.getIdMascota())
                .stream().map(HistorialClinicoService::toResponse).toList();
        return new HistorialClinicoResponse(mascota.getIdMascota(), mascota.getNombre(), mascota.getTipo(),
                mascota.getRaza(), mascota.getEdad(), propietario.getNombre() + " " + propietario.getApellido(), items);
    }

    public byte[] descargarPdf(Integer idMascota, Jwt jwt) {
        return pdf.generar(consultar(idMascota, jwt));
    }

    public HistorialClinicoResponse.Registro actualizar(Integer idMascota, Integer idRegistro,
            HistorialClinicoUpdateRequest datos, Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo ADMIN puede editar atenciones clínicas.");
        }
        validar(datos);
        mascotas.findById(idMascota)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la mascota."));
        RegistroClinico registro = registros.findByIdRegistroAndIdMascota(idRegistro, idMascota)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la atención clínica."));
        registro.setFechaAtencion(datos.fechaAtencion());
        registro.setMotivoConsulta(datos.motivoConsulta().trim());
        registro.setVeterinario(datos.veterinario().trim());
        registro.setEvaluacionGeneral(datos.evaluacionGeneral().trim());
        registro.setObservacionesClinicas(datos.observacionesClinicas().trim());
        registro.setTratamientoProcedimiento(datos.tratamientoProcedimiento().trim());
        registro.setRecomendacionesSeguimiento(datos.recomendacionesSeguimiento().trim());
        return toResponse(registros.save(registro));
    }

    public HistorialClinicoResponse.Registro registrar(Integer idMascota,
            HistorialClinicoUpdateRequest datos, Jwt jwt) {
        if (!JwtIdentity.isAdmin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo ADMIN puede registrar atenciones clínicas.");
        }
        validar(datos);
        mascotas.findById(idMascota)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la mascota."));
        RegistroClinico registro = new RegistroClinico();
        registro.setIdMascota(idMascota);
        registro.setFechaAtencion(datos.fechaAtencion());
        registro.setMotivoConsulta(datos.motivoConsulta().trim());
        registro.setVeterinario(datos.veterinario().trim());
        registro.setEvaluacionGeneral(datos.evaluacionGeneral().trim());
        registro.setObservacionesClinicas(datos.observacionesClinicas().trim());
        registro.setTratamientoProcedimiento(datos.tratamientoProcedimiento().trim());
        registro.setRecomendacionesSeguimiento(datos.recomendacionesSeguimiento().trim());
        registro.setDemostracion(false);
        return toResponse(registros.save(registro));
    }

    private static void validar(HistorialClinicoUpdateRequest datos) {
        if (datos == null || datos.fechaAtencion() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha de atención es obligatoria.");
        }
        validarTexto("El motivo de consulta", datos.motivoConsulta(), 160);
        validarTexto("El veterinario", datos.veterinario(), 120);
        validarTexto("La evaluación general", datos.evaluacionGeneral(), 500);
        validarTexto("Las observaciones clínicas", datos.observacionesClinicas(), 700);
        validarTexto("El tratamiento o procedimiento", datos.tratamientoProcedimiento(), 500);
        validarTexto("Las recomendaciones y seguimiento", datos.recomendacionesSeguimiento(), 500);
    }

    private static void validarTexto(String label, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " es obligatorio.");
        }
        if (value.trim().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + " no puede superar " + maxLength + " caracteres.");
        }
    }

    private static HistorialClinicoResponse.Registro toResponse(RegistroClinico registro) {
        return new HistorialClinicoResponse.Registro(registro.getIdRegistro(), registro.getFechaAtencion(),
                registro.getMotivoConsulta(), registro.getVeterinario(), registro.getEvaluacionGeneral(),
                registro.getObservacionesClinicas(), registro.getTratamientoProcedimiento(),
                registro.getRecomendacionesSeguimiento(), registro.isDemostracion());
    }
}
