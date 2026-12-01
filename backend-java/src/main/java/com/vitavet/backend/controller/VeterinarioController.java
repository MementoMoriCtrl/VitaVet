package com.vitavet.backend.controller;

import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.dto.VeterinarioFotoResponse;
import com.vitavet.backend.repository.VeterinarioRepository;
import com.vitavet.backend.service.VeterinarioPhotoStorage;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/veterinarios")
@CrossOrigin
public class VeterinarioController {

    private final VeterinarioRepository veterinarioRepository;
    private final VeterinarioPhotoStorage photoStorage;
    private final AuditoriaService auditoria;

    public VeterinarioController(VeterinarioRepository veterinarioRepository, VeterinarioPhotoStorage photoStorage, AuditoriaService auditoria) {
        this.veterinarioRepository = veterinarioRepository;
        this.photoStorage = photoStorage;
        this.auditoria = auditoria;
    }

    @GetMapping
    public List<Veterinario> listarVeterinarios() {
        return veterinarioRepository.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Veterinario> obtenerVeterinario(@PathVariable Integer id) {
        return veterinarioRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<Veterinario> crearVeterinario(@RequestBody Veterinario veterinario, @AuthenticationPrincipal Jwt jwt) {
        if (!esReferenciaLocalValida(veterinario.getFotoUrl())) {
            return ResponseEntity.badRequest().build();
        }
        Veterinario creado = veterinarioRepository.save(veterinario);
        auditoria.registrar(jwt, "VETERINARIOS", "CREAR", "Se registró un veterinario.", "Veterinario", creado.getIdVeterinario(), ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.ok(creado);
    }

    @PostMapping(path = "/fotos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VeterinarioFotoResponse subirFotografia(@RequestPart("foto") MultipartFile foto) {
        return photoStorage.store(foto);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Veterinario> actualizarVeterinario(
            @PathVariable Integer id,
            @RequestBody Veterinario datos, @AuthenticationPrincipal Jwt jwt) {

        return veterinarioRepository.findById(id)
                .map(veterinario -> {
                    if (!esReferenciaLocalValida(datos.getFotoUrl())) {
                        return ResponseEntity.badRequest().<Veterinario>build();
                    }
                    veterinario.setNombre(datos.getNombre());
                    veterinario.setApellido(datos.getApellido());
                    veterinario.setEspecialidad(datos.getEspecialidad());
                    veterinario.setCorreo(datos.getCorreo());
                    veterinario.setTelefono(datos.getTelefono());
                    veterinario.setFotoUrl(datos.getFotoUrl());

                    Veterinario actualizado = veterinarioRepository.save(veterinario);
                    auditoria.registrar(jwt, "VETERINARIOS", "MODIFICAR", "Se modificó un veterinario.", "Veterinario", id, ResultadoAuditoria.EXITOSA, null, null);
                    return ResponseEntity.ok(actualizado);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarVeterinario(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {

        if (!veterinarioRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }

        veterinarioRepository.deleteById(id);
        auditoria.registrar(jwt, "VETERINARIOS", "ELIMINAR", "Se eliminó un veterinario.", "Veterinario", id, ResultadoAuditoria.EXITOSA, null, null);
        return ResponseEntity.noContent().build();
    }

    private static boolean esReferenciaLocalValida(String fotoUrl) {
        return fotoUrl != null && fotoUrl.matches("^\\.\\./assets/images/veterinarios/[A-Za-z0-9_-]+\\.(png|jpg)$");
    }
}
