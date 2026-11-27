package com.vitavet.backend.controller;

import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.dto.VeterinarioFotoResponse;
import com.vitavet.backend.repository.VeterinarioRepository;
import com.vitavet.backend.service.VeterinarioPhotoStorage;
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

    public VeterinarioController(VeterinarioRepository veterinarioRepository, VeterinarioPhotoStorage photoStorage) {
        this.veterinarioRepository = veterinarioRepository;
        this.photoStorage = photoStorage;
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
    public ResponseEntity<Veterinario> crearVeterinario(@RequestBody Veterinario veterinario) {
        if (!esReferenciaLocalValida(veterinario.getFotoUrl())) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(veterinarioRepository.save(veterinario));
    }

    @PostMapping(path = "/fotos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VeterinarioFotoResponse subirFotografia(@RequestPart("foto") MultipartFile foto) {
        return photoStorage.store(foto);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Veterinario> actualizarVeterinario(
            @PathVariable Integer id,
            @RequestBody Veterinario datos) {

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

                    return ResponseEntity.ok(veterinarioRepository.save(veterinario));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarVeterinario(@PathVariable Integer id) {

        if (!veterinarioRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }

        veterinarioRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    private static boolean esReferenciaLocalValida(String fotoUrl) {
        return fotoUrl != null && fotoUrl.matches("^\\.\\./assets/images/veterinarios/[A-Za-z0-9_-]+\\.(png|jpg)$");
    }
}
