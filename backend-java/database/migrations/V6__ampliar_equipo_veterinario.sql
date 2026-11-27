-- Ejecutar manualmente en la base vitavet, después de V5.
-- El procedimiento comprueba los cuatro registros base, inserta por correo,
-- valida los seis registros y el total final; cualquier error hace ROLLBACK.
-- Si CALL falla, el handler revierte los datos y el procedimiento auxiliar
-- queda creado; elimínelo manualmente luego de revisar el error.
DELIMITER //
CREATE PROCEDURE `vitavet_v6_ampliar_equipo_guard`()
BEGIN
    DECLARE v_originales INT DEFAULT 0;
    DECLARE v_total INT DEFAULT 0;
    DECLARE v_nuevos INT DEFAULT 0;
    DECLARE v_nuevos_validos INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SELECT COUNT(*) INTO v_originales
    FROM `veterinario`
    WHERE (`id_veterinario` = 1 AND `nombre` = 'Valeria' AND `apellido` = 'Torres')
       OR (`id_veterinario` = 2 AND `nombre` = 'Carlos' AND `apellido` = 'Ramirez')
       OR (`id_veterinario` = 3 AND `nombre` = 'Andrea' AND `apellido` = 'Mendoza')
       OR (`id_veterinario` = 4 AND `nombre` = 'Sebastian' AND `apellido` = 'Rojas');

    IF v_originales <> 4 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'V6 cancelada: no coinciden los cuatro veterinarios originales (IDs 1-4).';
    END IF;

    UPDATE `veterinario`
    SET `foto_url` = CASE `id_veterinario`
        WHEN 1 THEN '../assets/images/veterinarios/valeria-torres.png'
        WHEN 2 THEN '../assets/images/veterinarios/carlos-ramirez.png'
        WHEN 3 THEN '../assets/images/veterinarios/andrea-mendoza.png'
        WHEN 4 THEN '../assets/images/veterinarios/sebastian-rojas.png'
        ELSE `foto_url`
    END
    WHERE (`id_veterinario` = 1 AND `nombre` = 'Valeria' AND `apellido` = 'Torres')
       OR (`id_veterinario` = 2 AND `nombre` = 'Carlos' AND `apellido` = 'Ramirez')
       OR (`id_veterinario` = 3 AND `nombre` = 'Andrea' AND `apellido` = 'Mendoza')
       OR (`id_veterinario` = 4 AND `nombre` = 'Sebastian' AND `apellido` = 'Rojas');

    INSERT INTO `veterinario` (`nombre`, `apellido`, `especialidad`, `correo`, `telefono`, `foto_url`)
    SELECT 'Gabriela', 'Núñez', 'Cardiología veterinaria', 'gabriela.nunez@vitavet.test', '900555005', '../assets/images/veterinarios/gabriela-nunez.png'
    WHERE NOT EXISTS (SELECT 1 FROM `veterinario` WHERE `correo` = 'gabriela.nunez@vitavet.test');

    INSERT INTO `veterinario` (`nombre`, `apellido`, `especialidad`, `correo`, `telefono`, `foto_url`)
    SELECT 'Mateo', 'Salazar', 'Odontología veterinaria', 'mateo.salazar@vitavet.test', '900555006', '../assets/images/veterinarios/mateo-salazar.png'
    WHERE NOT EXISTS (SELECT 1 FROM `veterinario` WHERE `correo` = 'mateo.salazar@vitavet.test');

    INSERT INTO `veterinario` (`nombre`, `apellido`, `especialidad`, `correo`, `telefono`, `foto_url`)
    SELECT 'Luciana', 'Prado', 'Oftalmología veterinaria', 'luciana.prado@vitavet.test', '900555007', '../assets/images/veterinarios/luciana-prado.png'
    WHERE NOT EXISTS (SELECT 1 FROM `veterinario` WHERE `correo` = 'luciana.prado@vitavet.test');

    INSERT INTO `veterinario` (`nombre`, `apellido`, `especialidad`, `correo`, `telefono`, `foto_url`)
    SELECT 'Diego', 'Paredes', 'Traumatología veterinaria', 'diego.paredes@vitavet.test', '900555008', '../assets/images/veterinarios/diego-paredes.png'
    WHERE NOT EXISTS (SELECT 1 FROM `veterinario` WHERE `correo` = 'diego.paredes@vitavet.test');

    INSERT INTO `veterinario` (`nombre`, `apellido`, `especialidad`, `correo`, `telefono`, `foto_url`)
    SELECT 'Camila', 'Huamán', 'Medicina de animales exóticos', 'camila.huaman@vitavet.test', '900555009', '../assets/images/veterinarios/camila-huaman.png'
    WHERE NOT EXISTS (SELECT 1 FROM `veterinario` WHERE `correo` = 'camila.huaman@vitavet.test');

    INSERT INTO `veterinario` (`nombre`, `apellido`, `especialidad`, `correo`, `telefono`, `foto_url`)
    SELECT 'Rafael', 'Castillo', 'Medicina general', 'rafael.castillo@vitavet.test', '900555010', '../assets/images/veterinarios/rafael-castillo.png'
    WHERE NOT EXISTS (SELECT 1 FROM `veterinario` WHERE `correo` = 'rafael.castillo@vitavet.test');

    SELECT COUNT(*) INTO v_total FROM `veterinario`;
    SELECT COUNT(*), COALESCE(SUM(CASE
        WHEN (`correo` = 'gabriela.nunez@vitavet.test' AND `nombre` = 'Gabriela' AND `apellido` = 'Núñez' AND `especialidad` = 'Cardiología veterinaria' AND `telefono` = '900555005')
          OR (`correo` = 'mateo.salazar@vitavet.test' AND `nombre` = 'Mateo' AND `apellido` = 'Salazar' AND `especialidad` = 'Odontología veterinaria' AND `telefono` = '900555006')
          OR (`correo` = 'luciana.prado@vitavet.test' AND `nombre` = 'Luciana' AND `apellido` = 'Prado' AND `especialidad` = 'Oftalmología veterinaria' AND `telefono` = '900555007')
          OR (`correo` = 'diego.paredes@vitavet.test' AND `nombre` = 'Diego' AND `apellido` = 'Paredes' AND `especialidad` = 'Traumatología veterinaria' AND `telefono` = '900555008')
          OR (`correo` = 'camila.huaman@vitavet.test' AND `nombre` = 'Camila' AND `apellido` = 'Huamán' AND `especialidad` = 'Medicina de animales exóticos' AND `telefono` = '900555009')
          OR (`correo` = 'rafael.castillo@vitavet.test' AND `nombre` = 'Rafael' AND `apellido` = 'Castillo' AND `especialidad` = 'Medicina general' AND `telefono` = '900555010')
        THEN 1 ELSE 0 END), 0)
    INTO v_nuevos, v_nuevos_validos
    FROM `veterinario`
    WHERE `correo` IN (
        'gabriela.nunez@vitavet.test', 'mateo.salazar@vitavet.test',
        'luciana.prado@vitavet.test', 'diego.paredes@vitavet.test',
        'camila.huaman@vitavet.test', 'rafael.castillo@vitavet.test'
    );

    IF v_total <> 10 OR v_nuevos <> 6 OR v_nuevos_validos <> 6 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'V6 cancelada: se requieren exactamente diez veterinarios y los seis nuevos registros esperados.';
    END IF;

    COMMIT;
END//
DELIMITER ;

CALL `vitavet_v6_ampliar_equipo_guard`();
DROP PROCEDURE `vitavet_v6_ampliar_equipo_guard`;

SELECT `id_veterinario`, `nombre`, `apellido`, `especialidad`, `foto_url`
FROM `veterinario`
ORDER BY `id_veterinario`;
SELECT COUNT(*) AS `total_veterinarios` FROM `veterinario`;
