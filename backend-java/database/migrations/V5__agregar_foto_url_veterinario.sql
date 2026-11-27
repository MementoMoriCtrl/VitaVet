-- Ejecutar manualmente una sola vez en vitavet.
-- No volver a ejecutar: foto_url debe agregarse solo si todavía no existe.
-- Este script agrega únicamente la columna foto_url.
ALTER TABLE `veterinario`
    ADD COLUMN `foto_url` VARCHAR(255) NULL AFTER `telefono`;
