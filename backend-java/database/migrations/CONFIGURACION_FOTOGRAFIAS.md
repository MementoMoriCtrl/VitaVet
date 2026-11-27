# Configuración local de fotografías de veterinarios (Windows)

El backend requiere la variable `VITAVET_VETERINARIOS_IMAGE_DIRECTORY`; ya no usa
una ruta predeterminada relativa al directorio desde el que se inicia Java.
Configúrala apuntando a la carpeta de assets que publica el frontend:

```powershell
$env:VITAVET_VETERINARIOS_IMAGE_DIRECTORY = "C:\Users\NSM_2\MARCOS_DESARROLLO_WEB\VitaVet\frontend\assets\images\veterinarios"
```

Ese comando aplica a la ventana actual de PowerShell. Para guardarla en el
entorno del usuario y que esté disponible en nuevas ventanas:

```powershell
[Environment]::SetEnvironmentVariable(
  "VITAVET_VETERINARIOS_IMAGE_DIRECTORY",
  "C:\Users\NSM_2\MARCOS_DESARROLLO_WEB\VitaVet\frontend\assets\images\veterinarios",
  "User"
)
```

Después de guardarla, abre una nueva terminal y reinicia el backend. El valor
debe apuntar exactamente a `frontend\assets\images\veterinarios`: las
referencias persistidas en `foto_url` son relativas a las páginas del frontend,
por ejemplo `../assets/images/veterinarios/<UUID>.png`.

La carga acepta PNG y JPEG, limita el archivo a 5 MB, 4096 píxeles por lado y
12 megapíxeles totales. El formato se detecta por el contenido y debe coincidir
con el MIME declarado. El servidor decodifica y vuelve a codificar los píxeles
antes de escribir un archivo nuevo con nombre UUID; no conserva los bytes
originales ni sus datos agregados al final.
