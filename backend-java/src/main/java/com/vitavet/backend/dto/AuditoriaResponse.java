package com.vitavet.backend.dto;

import com.vitavet.backend.model.ResultadoAuditoria;
import java.time.LocalDateTime;

public record AuditoriaResponse(Long idAuditoria, Integer idUsuario, String usuarioResponsable,
        LocalDateTime fechaHora, String modulo, String accion, String descripcion,
        String entidad, String idEntidad, ResultadoAuditoria resultado, String ipOrigen, String detalles) { }
