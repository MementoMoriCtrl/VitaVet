package com.vitavet.backend.controller;

import com.vitavet.backend.model.Mascota;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.security.JwtIdentity;
import com.vitavet.backend.service.CatalogoService;
import com.vitavet.backend.service.VeterinarioPhotoStorage;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.http.CacheControl;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/mascotas")
@CrossOrigin(origins = "*")
public class MascotaController {

    private final MascotaRepository mascotaRepository;
    private final CatalogoService catalogos;
    private final VeterinarioPhotoStorage photoStorage;
    private final AuditoriaService auditoria;

    public MascotaController(MascotaRepository mascotaRepository, CatalogoService catalogos,
                             VeterinarioPhotoStorage photoStorage, AuditoriaService auditoria) {
        this.mascotaRepository = mascotaRepository;
        this.catalogos = catalogos;
        this.photoStorage = photoStorage;
        this.auditoria = auditoria;
    }

    @GetMapping
    public List<Mascota> listarMascotas(@AuthenticationPrincipal Jwt jwt) {
        List<Mascota> mascotas = JwtIdentity.isAdmin(jwt)
                ? mascotaRepository.findAll()
                : mascotaRepository.findByIdUsuario(JwtIdentity.userId(jwt));
        mascotas.forEach(this::attachPhotoUrl);
        return mascotas;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Mascota> buscarMascota(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        return buscarPorIdentidad(id, jwt)
                .map(mascota -> ResponseEntity.ok(attachPhotoUrl(mascota)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping(path = "/{id}/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Mascota> actualizarFotografia(
            @PathVariable Integer id,
            @RequestPart("foto") MultipartFile foto,
            @AuthenticationPrincipal Jwt jwt) {
        return buscarPorIdentidad(id, jwt)
                .map(mascota -> {
                    mascota.setFotoUrl(photoStorage.storePetPhoto(id, foto));
                    return ResponseEntity.ok(mascota);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping(path = "/{id}/foto", produces = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE})
    public ResponseEntity<byte[]> obtenerFotografia(
            @PathVariable Integer id,
            @AuthenticationPrincipal Jwt jwt) {
        if (buscarPorIdentidad(id, jwt).isEmpty()) return ResponseEntity.notFound().build();
        VeterinarioPhotoStorage.PetPhoto photo = photoStorage.readPetPhoto(id);
        if (photo == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.bytes());
    }

    @PostMapping
    public Mascota registrarMascota(@RequestBody Mascota mascota, @AuthenticationPrincipal Jwt jwt) {
        validarCatalogos(mascota);
        if (!JwtIdentity.isAdmin(jwt)) {
            mascota.setIdUsuario(JwtIdentity.userId(jwt));
        }
        Mascota creada = mascotaRepository.save(mascota);
        auditoria.registrar(jwt, "MASCOTAS", "CREAR", "Se registró una mascota.", "Mascota", creada.getIdMascota(), ResultadoAuditoria.EXITOSA, null, null);
        return creada;
    }

    @PutMapping("/{id}")
    public ResponseEntity<Mascota> actualizarMascota(
            @PathVariable Integer id,
            @RequestBody Mascota datosMascota,
            @AuthenticationPrincipal Jwt jwt) {

        return buscarPorIdentidad(id, jwt)
                .map(mascota -> {
                    validarCatalogos(datosMascota);
                    if (JwtIdentity.isAdmin(jwt)) {
                        mascota.setIdUsuario(datosMascota.getIdUsuario());
                    }
                    mascota.setNombre(datosMascota.getNombre());
                    mascota.setTipo(datosMascota.getTipo());
                    mascota.setRaza(datosMascota.getRaza());
                    mascota.setSexo(datosMascota.getSexo());
                    mascota.setEdad(datosMascota.getEdad());

                    Mascota actualizada = mascotaRepository.save(mascota);
                    auditoria.registrar(jwt, "MASCOTAS", "MODIFICAR", "Se modificaron los datos de una mascota.", "Mascota", id, ResultadoAuditoria.EXITOSA, null, null);
                    return ResponseEntity.ok(actualizada);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminarMascota(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        return buscarPorIdentidad(id, jwt)
                .map(mascota -> {
                    mascotaRepository.delete(mascota);
                    auditoria.registrar(jwt, "MASCOTAS", "ELIMINAR", "Se eliminó una mascota.", "Mascota", id, ResultadoAuditoria.EXITOSA, null, null);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private java.util.Optional<Mascota> buscarPorIdentidad(Integer id, Jwt jwt) {
        return JwtIdentity.isAdmin(jwt)
                ? mascotaRepository.findById(id)
                : mascotaRepository.findByIdMascotaAndIdUsuario(id, JwtIdentity.userId(jwt));
    }

    private void validarCatalogos(Mascota mascota) {
        catalogos.validar("tipo_animal", mascota.getTipo(), 30);
        catalogos.validar("sexo", mascota.getSexo(), 20);
    }

    private Mascota attachPhotoUrl(Mascota mascota) {
        mascota.setFotoUrl(photoStorage.photoUrl(mascota.getIdMascota()));
        return mascota;
    }
}
