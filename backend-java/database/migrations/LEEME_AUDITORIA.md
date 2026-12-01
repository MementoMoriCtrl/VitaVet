# Auditoría VitaVet

## Aplicación manual

La aplicación usa `ddl-auto=none` y no aplica migraciones automáticamente. Antes de habilitar el módulo en un entorno, revise el SQL V9 contra el esquema vigente, genere un respaldo y aplíquelo manualmente con una cuenta de migración autorizada, por ejemplo:

```powershell
mysql -u <usuario_migracion> -p vitavet < backend-java/database/migrations/V9__crear_auditoria.sql
```

Después confirme la estructura con `SHOW CREATE TABLE auditoria;` y despliegue el backend. Este archivo no fue ejecutado por el desarrollo del módulo. El repositorio conserva nombres V2 históricos duplicados; V9 es el siguiente prefijo libre.

## Consistencia y privacidad

Los eventos de operaciones de negocio se escriben con `REQUIRES_NEW` después de que la transacción del negocio confirma, cuando existe una. Así, un rollback del negocio no genera un falso éxito. Los errores al guardar auditoría se escriben en el log del servidor y no convierten una operación de negocio confirmada en una respuesta de error; esa política evita respuestas ambiguas, pero puede dejar un hueco de auditoría que debe alertarse y reconciliarse operativamente. Los intentos fallidos de login se registran inmediatamente, sin credenciales ni correo.

No se copian datos del comprobante ni contenido clínico. La IP proviene de `getRemoteAddr()`; no se confía en cabeceras `Forwarded` o `X-Forwarded-For` porque su configuración de proxy no está verificada. No hay endpoint de logout backend ni revocación de JWT en la arquitectura actual, así que no se emite evento de cierre de sesión. Los registros anteriores a instalar la migración no se reconstruyen.

La tabla no tiene FK a usuario ni borrado desde la aplicación, por lo que los eventos sobreviven al borrado de cuentas. Esto no vuelve la tabla inmutable: una cuenta con privilegios directos sobre MySQL puede actualizar o borrar filas. En producción conviene que la cuenta de aplicación tenga `INSERT` y `SELECT` sobre `auditoria`, sin `UPDATE` ni `DELETE`, y que las credenciales DBA se mantengan separadas.

La exportación PDF limita la consulta a 5,000 registros; si el conjunto filtrado supera ese máximo, solicita acotar los filtros para no cargar cantidades ilimitadas en memoria.
