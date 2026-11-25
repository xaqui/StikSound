# StikSound para Android: plan de la primera versión

Fecha: 2026-11-25

## Objetivo

Crear en el teléfono un clip cuadrado con una imagen y un fragmento de audio, previsualizarlo y guardarlo como MP4 en la galería. El usuario conservará ese archivo para usarlo en el creador de stickers con sonido de WhatsApp cuando la función esté disponible en su cuenta.

La entrega de esta versión es el **archivo local reproducible con sonido**. WhatsApp decide si puede convertirlo en un sticker con sonido. La función está llegando gradualmente a algunas cuentas beta de Android y la API de paquetes para aplicaciones externas todavía no admite audio.

Fuentes: [prueba del creador beta](https://wabetainfo.com/whatsapp-is-rolling-out-new-sound-sticker-messages-on-android/) y [respuesta sobre la API para terceros](https://github.com/WhatsApp/stickers/issues/1163).

## Alcance inicial

- Android 10 o posterior.
- Importar una imagen local PNG, JPG o WebP y un audio local MP3, WAV o M4A que el dispositivo pueda decodificar.
- Recorte cuadrado de la imagen y selección de 5 o 10 segundos de audio, aprovechando `packages/core` y `packages/ui`.
- Vista previa con audio.
- Exportar MP4 cuadrado H.264/AAC con el tramo elegido y comprobar el tipo real del archivo antes de guardarlo.
- Guardar el MP4 en `Movies/StikSound` mediante `MediaStore.Video`, de modo que aparezca en la galería y en el selector de videos de WhatsApp.
- Mostrar el nombre y ubicación del archivo guardado, con una acción para abrirlo o compartirlo como video si el usuario lo desea.

GIF, enlaces de MyInstants, WebM transparente y proyectos ZIP quedan para una iteración posterior. El editor Android debe mostrar solamente los formatos de entrada y salida que funcionen en los dispositivos probados.

## Enfoque técnico

La aplicación de `apps/android` usa Capacitor, con el frontend React y los paquetes compartidos `packages/core` y `packages/ui`. El puente nativo codifica y guarda el video. Los [pasos de compilación](../apps/android/README.md) describen cómo generar el APK.

El motor web puede devolver WebM cuando recurre a `MediaRecorder`. Android usa Media3 Transformer para producir MP4 H.264/AAC y comprueba ambas pistas antes de guardar. El editor comparte con las demás plataformas el recorte, la forma de onda y la previsualización.

Fuentes: [Capacitor para una web existente](https://capacitorjs.com/docs/getting-started), [Media3 Transformer](https://developer.android.com/media/media3/transformer/composition), [almacenamiento de medios en Android](https://developer.android.com/training/data-storage/shared/media).

## Orden de trabajo

1. **Base Android.** Empaquetar el editor con Capacitor y conectar la selección, el encuadre y la previsualización.
2. **Exportación.** Codificar con Media3 y comprobar H.264, AAC y las duraciones de 5 y 10 segundos.
3. **Guardado local.** Publicar el archivo en `MediaStore.Video` bajo `Movies/StikSound` y mostrar el resultado.
4. **Validación.** Instalar el APK y probar importación, recorte, errores, reproducción y guardado sin conexión. Comprobar que el archivo aparece en el selector de WhatsApp en un teléfono físico.

## Criterios de aceptación

- Una persona instala el APK, elige una imagen y un audio locales, selecciona 5 o 10 segundos y obtiene un MP4 audible sin usar un servidor.
- El MP4 guardado se reproduce fuera de StikSound y aparece en la galería del teléfono.
- El archivo es un MP4 H.264/AAC real, no un WebM renombrado.
- El usuario puede encontrarlo desde el selector de videos de WhatsApp. La conversión a sticker con sonido se comprobará aparte cuando la cuenta tenga habilitado el editor beta.
- La interfaz explica que guardar el archivo no lo registra automáticamente como sticker en WhatsApp.

## Dependencias para empezar

- Un teléfono Android físico para las pruebas de medios y galería.
- Node.js 22 o superior, JDK 21 y Android SDK 36. El APK se puede compilar desde la línea de comandos con el Gradle Wrapper incluido.

## Resultado de la verificación

- El APK 1.1.1 se instaló en un emulador Android 15 y exportó sin conexión con PNG + WAV, JPG + MP3 y WebP + M4A.
- Los archivos quedaron publicados en `Movies/StikSound`. Android registró 512 × 512 píxeles y duraciones de 5 y 10 segundos. Se decodificó el audio de los archivos guardados y se confirmó que correspondía al tramo seleccionado.
- El botón **Abrir video** abrió la exportación en Google Fotos. El editor mostró un error al importar una imagen inválida y permitió continuar.
- El selector de videos de Android mostró las cuatro exportaciones, incluidas las de 5 y 10 segundos.
- Queda pendiente comprobar en un teléfono físico que WhatsApp muestra el MP4 en su selector de videos.
