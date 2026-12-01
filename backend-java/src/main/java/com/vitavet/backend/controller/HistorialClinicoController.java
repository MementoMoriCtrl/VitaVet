package com.vitavet.backend.controller;

import com.vitavet.backend.dto.HistorialClinicoResponse;
import com.vitavet.backend.dto.HistorialClinicoUpdateRequest;
import com.vitavet.backend.service.HistorialClinicoService;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@RestController
@RequestMapping("/api/mascotas/{idMascota}/historial")
public class HistorialClinicoController {
    private final HistorialClinicoService historial;
    private final AuditoriaService auditoria;

    public HistorialClinicoController(HistorialClinicoService historial, AuditoriaService auditoria) { this.historial = historial; this.auditoria = auditoria; }

    @GetMapping
    public HistorialClinicoResponse consultar(@PathVariable Integer idMascota, @AuthenticationPrincipal Jwt jwt) {
        return historial.consultar(idMascota, jwt);
    }

    @PutMapping("/registros/{idRegistro}")
    public HistorialClinicoResponse.Registro actualizar(@PathVariable Integer idMascota,
            @PathVariable Integer idRegistro, @RequestBody HistorialClinicoUpdateRequest datos,
            @AuthenticationPrincipal Jwt jwt) {
        HistorialClinicoResponse.Registro updated = historial.actualizar(idMascota, idRegistro, datos, jwt);
        auditoria.registrar(jwt, "HISTORIAL_CLINICO", "MODIFICAR", "Se modificó una atención clínica.", "RegistroClinico", idRegistro, ResultadoAuditoria.EXITOSA, null, "Mascota " + idMascota);
        return updated;
    }

    @PostMapping("/registros")
    public HistorialClinicoResponse.Registro registrar(@PathVariable Integer idMascota,
            @RequestBody HistorialClinicoUpdateRequest datos, @AuthenticationPrincipal Jwt jwt) {
        HistorialClinicoResponse.Registro created = historial.registrar(idMascota, datos, jwt);
        auditoria.registrar(jwt, "HISTORIAL_CLINICO", "REGISTRAR", "Se registró una atención clínica.", "RegistroClinico", created.id(), ResultadoAuditoria.EXITOSA, null, "Mascota " + idMascota);
        return created;
    }

    @GetMapping("/pdf")
    public ResponseEntity<byte[]> descargar(@PathVariable Integer idMascota, @AuthenticationPrincipal Jwt jwt) {
        byte[] pdf = historial.descargarPdf(idMascota, jwt);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"historial-clinico-mascota-" + idMascota + ".pdf\"")
                .body(pdf);
    }
}
