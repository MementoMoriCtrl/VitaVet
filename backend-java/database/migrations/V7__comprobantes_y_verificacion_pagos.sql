-- Extiende pago de forma aditiva para registrar transferencias y verificar comprobantes.
-- No cambia ni elimina los pagos existentes; los campos nuevos quedan NULL para filas históricas.
-- Ejecutar manualmente luego de verificar copia de seguridad y la estructura actual de vitavet.pago.
ALTER TABLE `pago`
    ADD COLUMN `numero_operacion` VARCHAR(80) NULL,
    ADD COLUMN `fecha_pago` DATETIME NULL,
    ADD COLUMN `comprobante_ref` VARCHAR(255) NULL,
    ADD COLUMN `fecha_verificacion` DATETIME NULL,
    ADD COLUMN `motivo_rechazo` VARCHAR(500) NULL;
