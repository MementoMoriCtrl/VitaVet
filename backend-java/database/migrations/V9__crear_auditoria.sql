-- Registro independiente de auditoría. Revisar tipos contra la instancia destino y
-- ejecutar manualmente después de respaldo; Hibernate tiene ddl-auto=none.
CREATE TABLE `auditoria` (
    `id_auditoria` BIGINT NOT NULL AUTO_INCREMENT,
    `id_usuario` INT NULL,
    `usuario_responsable` VARCHAR(120) NULL,
    `fecha_hora` DATETIME NOT NULL,
    `modulo` VARCHAR(40) NOT NULL,
    `accion` VARCHAR(60) NOT NULL,
    `descripcion` VARCHAR(255) NOT NULL,
    `entidad` VARCHAR(60) NULL,
    `id_entidad` VARCHAR(80) NULL,
    `resultado` VARCHAR(12) NOT NULL,
    `ip_origen` VARCHAR(45) NULL,
    `detalles` VARCHAR(500) NULL,
    PRIMARY KEY (`id_auditoria`),
    KEY `idx_auditoria_fecha` (`fecha_hora`),
    KEY `idx_auditoria_usuario` (`id_usuario`),
    KEY `idx_auditoria_modulo` (`modulo`),
    KEY `idx_auditoria_accion` (`accion`),
    KEY `idx_auditoria_resultado` (`resultado`),
    KEY `idx_auditoria_filtros` (`fecha_hora`, `modulo`, `resultado`),
    CONSTRAINT `chk_auditoria_resultado` CHECK (`resultado` IN ('EXITOSA', 'FALLIDA'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- No hay FK intencional: conservar el id histórico si la cuenta se elimina.
-- Restringir UPDATE/DELETE en el usuario de aplicación puede reducir alteraciones,
-- pero una cuenta privilegiada de MySQL aún puede modificar datos directamente.
