-- Script de datos de demostracion academica; no ejecutarlo antes de revisar la lista de destino.
-- Requiere que existan exactamente seis mascotas cuyo propietario es Test Mascota
-- (nombre completo o nombre de usuario). Si el conteo no es seis, no inserta registros.
-- Vista previa de las mascotas destino:
-- SELECT m.id_mascota, m.nombre, m.tipo, m.raza, m.edad, u.nombre, u.apellido
-- FROM mascota m JOIN usuario u ON u.id_usuario = m.id_usuario
-- WHERE CONCAT_WS(' ', TRIM(u.nombre), TRIM(u.apellido)) = 'Test Mascota'
--    OR LOWER(u.nombre_usuario) IN ('test mascota', 'testmascota');

INSERT INTO historial_clinico
    (id_mascota, fecha_atencion, motivo_consulta, veterinario, evaluacion_general,
     observaciones_clinicas, tratamiento_procedimiento, recomendaciones_seguimiento, es_demostracion)
SELECT t.id_mascota, v.fecha_atencion, v.motivo, 'Equipo veterinario VitaVet',
       v.evaluacion, v.observaciones, v.procedimiento, v.recomendaciones, 1
FROM (
    SELECT m.id_mascota, m.tipo
    FROM mascota m
    JOIN usuario u ON u.id_usuario = m.id_usuario
    WHERE CONCAT_WS(' ', TRIM(u.nombre), TRIM(u.apellido)) = 'Test Mascota'
       OR LOWER(u.nombre_usuario) IN ('test mascota', 'testmascota')
    HAVING (SELECT COUNT(*) FROM mascota mc
            JOIN usuario uc ON uc.id_usuario = mc.id_usuario
            WHERE CONCAT_WS(' ', TRIM(uc.nombre), TRIM(uc.apellido)) = 'Test Mascota'
               OR LOWER(uc.nombre_usuario) IN ('test mascota', 'testmascota')) = 6
) t
CROSS JOIN (
    SELECT DATE('2025-02-10') fecha_atencion, 1 visita
    UNION ALL SELECT DATE('2025-09-18'), 2
) d
CROSS JOIN LATERAL (
    SELECT d.fecha_atencion,
      CASE
        WHEN LOWER(t.tipo) LIKE '%perro%' THEN IF(d.visita = 1, 'Consulta preventiva', 'Control de vacunacion y desparasitacion')
        WHEN LOWER(t.tipo) LIKE '%gato%' THEN IF(d.visita = 1, 'Consulta preventiva felina', 'Control preventivo y vacunacion')
        ELSE IF(d.visita = 1, 'Evaluacion preventiva', 'Control general y prevencion parasitaria')
      END motivo,
      CASE WHEN LOWER(t.tipo) LIKE '%gato%' THEN 'Paciente alerta, hidratacion y condicion corporal adecuadas.'
           ELSE 'Paciente en buen estado general, activo y con condicion corporal adecuada.' END evaluacion,
      'Sin signos de alarma durante la evaluacion. Constantes dentro de parametros clinicos esperados.' observaciones,
      CASE
        WHEN LOWER(t.tipo) LIKE '%perro%' AND d.visita = 1 THEN 'Examen clinico general y orientacion preventiva.'
        WHEN LOWER(t.tipo) LIKE '%perro%' THEN 'Revision del esquema preventivo y desparasitacion segun peso.'
        WHEN LOWER(t.tipo) LIKE '%gato%' AND d.visita = 1 THEN 'Examen clinico general y orientacion preventiva para felinos.'
        WHEN LOWER(t.tipo) LIKE '%gato%' THEN 'Control preventivo y revision del esquema de vacunacion.'
        WHEN d.visita = 1 THEN 'Examen general no invasivo y recomendaciones de manejo.'
        ELSE 'Control general y orientacion preventiva acorde con la especie.'
      END procedimiento,
      'Mantener controles preventivos, agua fresca y consultar ante cambios de apetito o conducta.' recomendaciones
) v
ON DUPLICATE KEY UPDATE id_registro = id_registro;
