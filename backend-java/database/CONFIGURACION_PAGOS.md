# Pagos Yape/Plin

La ampliación del módulo usa columnas adicionales en `pago`. Antes de aplicarla,
verifique que la tabla actual aún no tenga esas columnas y que su estructura base
coincida con el modelo JPA. Después de esa revisión, la migración nueva es
`migrations/V7__comprobantes_y_verificacion_pagos.sql`. No se ejecutó durante el
desarrollo.

Los comprobantes se guardan por defecto en
`${user.home}/.vitavet/pagos-privados`, fuera de las carpetas servidas por el
frontend. En producción puede establecer `VITAVET_PAGOS_IMAGE_DIRECTORY` a un
directorio privado con permisos de escritura del backend. El backend rechaza
directorios cuya ruta esté dentro de `assets`, `public`, `static` o `www`.

Para mostrar los QR reales de la clínica, configure:

- `VITAVET_YAPE_QR_FILE`: ruta a una imagen JPEG o PNG del QR real de Yape.
- `VITAVET_PLIN_QR_FILE`: ruta a una imagen JPEG o PNG del QR real de Plin.

Si las variables están vacías o las imágenes no se encuentran, la pantalla muestra
un marcador de demostración claramente no escaneable. No se incluyeron QR ni datos
de recepción de dinero inventados.

Las rutas de los QR se leen desde el sistema de archivos del servidor, pero solo se
entregan por `GET /api/pagos/qr/{metodo}` a usuarios autenticados. Los comprobantes
de clientes permanecen en almacenamiento privado y se consultan mediante su pago
autorizado.
