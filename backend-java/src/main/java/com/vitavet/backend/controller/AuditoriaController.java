package com.vitavet.backend.controller;

import com.vitavet.backend.dto.*;
import com.vitavet.backend.model.ResultadoAuditoria;
import com.vitavet.backend.service.AuditoriaPdfService;
import com.vitavet.backend.service.AuditoriaService;
import org.springframework.data.domain.Page;
import org.springframework.data.web.PagedModel;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/auditoria")
public class AuditoriaController {
    private final AuditoriaService service;
    private final AuditoriaPdfService pdf;
    public AuditoriaController(AuditoriaService service, AuditoriaPdfService pdf) { this.service = service; this.pdf = pdf; }

    @GetMapping
    public PagedModel<AuditoriaResponse> listar(@RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta, @RequestParam(required = false) String usuario,
            @RequestParam(required = false) String modulo, @RequestParam(required = false) String accion,
            @RequestParam(required = false) ResultadoAuditoria resultado,
            @RequestParam(defaultValue = "0") int pagina, @RequestParam(defaultValue = "25") int tamano) {
        validarPagina(pagina, tamano);
        try { return new PagedModel<>(service.listar(desde, hasta, usuario, modulo, accion, resultado, pagina, tamano)); }
        catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage()); }
    }

    @GetMapping("/estadisticas")
    public AuditoriaEstadisticas estadisticas(@RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta, @RequestParam(required = false) String usuario,
            @RequestParam(required = false) String modulo, @RequestParam(required = false) String accion,
            @RequestParam(required = false) ResultadoAuditoria resultado) {
        try { return service.estadisticas(desde, hasta, usuario, modulo, accion, resultado); }
        catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage()); }
    }

    @GetMapping("/{id}")
    public AuditoriaResponse detalle(@PathVariable long id) {
        try { return service.detalle(id); }
        catch (NoSuchElementException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage()); }
    }

    @GetMapping("/exportar/pdf")
    public ResponseEntity<byte[]> exportar(@RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta, @RequestParam(required = false) String usuario,
            @RequestParam(required = false) String modulo, @RequestParam(required = false) String accion,
            @RequestParam(required = false) ResultadoAuditoria resultado, @AuthenticationPrincipal Jwt jwt) {
        try {
            if (service.contarExportacion(desde, hasta, usuario, modulo, accion, resultado) > 5000)
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El informe supera 5,000 registros. Reduce el periodo o agrega filtros para exportarlo completo.");
            String admin = jwt == null ? "Administrador" : service.nombreUsuario(Integer.valueOf(jwt.getSubject()));
            byte[] body = pdf.generar(service.exportar(desde, hasta, usuario, modulo, accion, resultado), desde, hasta, admin);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=vitavet-informe-auditoria.pdf").body(body);
        } catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage()); }
    }
    private static void validarPagina(int pagina, int tamano) { if (pagina < 0 || tamano < 1 || tamano > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La paginación debe usar página no negativa y tamaño entre 1 y 100."); }
}
