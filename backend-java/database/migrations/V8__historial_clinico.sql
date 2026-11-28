CREATE TABLE IF NOT EXISTS `historial_clinico` (
    `id_registro` INT NOT NULL AUTO_INCREMENT,
    `id_mascota` INT NOT NULL,
    `fecha_atencion` DATE NOT NULL,
    `motivo_consulta` VARCHAR(160) NOT NULL,
    `veterinario` VARCHAR(120) NOT NULL,
    `evaluacion_general` VARCHAR(500) NOT NULL,
    `observaciones_clinicas` VARCHAR(700) NOT NULL,
    `tratamiento_procedimiento` VARCHAR(500) NOT NULL,
    `recomendaciones_seguimiento` VARCHAR(500) NOT NULL,
    `es_demostracion` TINYINT(1) NOT NULL DEFAULT 0,
    PRIMARY KEY (`id_registro`),
    KEY `idx_historial_mascota_fecha` (`id_mascota`, `fecha_atencion`, `id_registro`),
    UNIQUE KEY `uq_historial_mascota_fecha_motivo` (`id_mascota`, `fecha_atencion`, `motivo_consulta`),
    CONSTRAINT `fk_historial_clinico_mascota`
        FOREIGN KEY (`id_mascota`) REFERENCES `mascota` (`id_mascota`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
