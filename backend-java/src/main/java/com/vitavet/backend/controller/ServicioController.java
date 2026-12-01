package com.vitavet.backend.controller;

import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/servicios")
@CrossOrigin
public class ServicioController {

    private final ServicioRepository servicioRepository;
    private final AuditoriaService auditoria;

    public ServicioController(ServicioRepository servicioRepository, AuditoriaService auditoria) {
        this.servicioRepository = servicioRepository;
        this.auditoria = auditoria;
    }

    @GetMapping
    public List<Servicio> listar() {
        return servicioRepository.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Servicio> obtener(@PathVariable Integer id) {
        return servicioRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public Servicio crear(@RequestBody Servicio servicio) {
        Servicio creado = servicioRepository.save(servicio);
        auditoria.registrarActual("SERVICIOS", "CREAR", "Se registró un servicio.", "Servicio", creado.getIdServicio(), ResultadoAuditoria.EXITOSA);
        return creado;
    }

    @PutMapping("/{id}")
    public ResponseEntity<Servicio> actualizar(
            @PathVariable Integer id,
            @RequestBody Servicio datos) {

        return servicioRepository.findById(id)
                .map(servicio -> {
                    servicio.setNombre(datos.getNombre());
                    servicio.setDescripcion(datos.getDescripcion());
                    servicio.setPrecio(datos.getPrecio());
                    servicio.setDuracionMinutos(datos.getDuracionMinutos());

                    Servicio actualizado = servicioRepository.save(servicio);
                    auditoria.registrarActual("SERVICIOS", "MODIFICAR", "Se modificó un servicio.", "Servicio", id, ResultadoAuditoria.EXITOSA);
                    return ResponseEntity.ok(actualizado);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        if (!servicioRepository.existsById(id)) {
            return ResponseEntity.notFound().build();
        }

        servicioRepository.deleteById(id);
        auditoria.registrarActual("SERVICIOS", "ELIMINAR", "Se eliminó un servicio.", "Servicio", id, ResultadoAuditoria.EXITOSA);
        return ResponseEntity.noContent().build();
    }
}
