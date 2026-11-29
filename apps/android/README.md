# StikSound para Android

StikSound combina una imagen PNG, JPG o WebP con audio local MP3, WAV o M4A o con un fragmento de YouTube. Ajusta **Duración del recorte** de 0,1 a 10 segundos, escucha el tramo y pulsa **Generar MP4**. Después puedes usar **Elegir ubicación** para escoger la carpeta y el nombre desde el selector de Android, o **Guardar en galería** para guardarlo en `Movies/StikSound`.

En **Desde YouTube**, pega el enlace de un video o Short público o no listado que dure como máximo 15 minutos. StikSound descarga solo la pista de audio, con un límite de 25 MiB. Desliza la forma de onda para mover el inicio del tramo o usa la primera barra para saltar a otro punto. Ajusta la duración con la segunda barra. Pulsa **Escuchar fragmento** para comprobarlo y **Usar fragmento** para aplicarlo a la imagen. Puedes ajustar de nuevo el tramo hasta generar el MP4, momento en que StikSound borra la pista descargada y descarta el recorte.

Cuando tu cuenta de WhatsApp tenga habilitado **Audio** en el creador de stickers, podrás seleccionar el archivo desde **Crear sticker** y conservar su sonido.

## Enviar desde StikSound

Puedes vincular tu cuenta desde **Vincular WhatsApp** en la pantalla principal. En WhatsApp ve a **Dispositivos vinculados → Vincular dispositivo → Vincular con número de teléfono** y deja abierta la pantalla del código. Regresa a StikSound, introduce tu número con prefijo internacional y pulsa **Generar código**. Selecciona y copia el código que aparece, y pégalo en WhatsApp.

Una vez vinculada la cuenta, pulsa **Generar MP4** y elige **Enviar a WhatsApp → Enviar a mi chat**. Durante el envío puedes abrir tu chat en WhatsApp para recibir el sticker y guardarlo como favorito. StikSound espera hasta 30 segundos después de la aceptación del servidor para que tu teléfono confirme la entrega.

StikSound se vincula como un cliente de WhatsApp no oficial. La app conserva la sesión en su almacenamiento privado y solo envía a tu propio chat cuando pulsas el botón. Puedes cerrar esa sesión en **Desvincular** o en **Dispositivos vinculados** de WhatsApp. Tu cliente de WhatsApp debe admitir la reproducción de stickers con sonido. [Vinculación por código](https://faq.whatsapp.com/1324084875126592)

## Usar el MP4 en WhatsApp Web

Puedes pasar el MP4 al ordenador y usarlo en la pestaña **Video** de la extensión de escritorio **Stickers con sonido**. Abre el chat de WhatsApp Web donde quieras enviarlo, carga el MP4 en la extensión y revisa el sticker antes de enviarlo. Después puedes guardarlo como favorito en el teléfono. [Guía de la extensión](https://github.com/Shirtep/WA-audio-stickers#uso)

La extensión vincula un WebP y un archivo de audio dentro de un mensaje desde una sesión abierta de WhatsApp Web. La interfaz oficial de paquetes de Android entrega archivos de sticker WebP y carece de un campo documentado para adjuntar audio. [Detalles de la extensión](https://github.com/Shirtep/WA-audio-stickers/blob/main/docs/como-funciona.md) · [API de stickers de Android](https://github.com/WhatsApp/stickers/blob/main/Android/README.md)

## Compilar el APK

Necesitas Node.js 22 o superior, Python 3.14, JDK 21, Go 1.27.4 y la plataforma Android SDK 36. Configura `JAVA_HOME` y `ANDROID_HOME` para que Gradle los encuentre.

Antes de compilar el APK, prepara FFmpeg y QuickJS para `arm64-v8a` y `x86_64`. Desde la raíz del repositorio, en Linux, macOS o WSL, usa el NDK r30 de ese sistema y ten disponibles CMake, Make, `curl` y `shasum`.

```bash
bash apps/android/scripts/build-media-tools.sh /ruta/al/android-ndk-r30
bash apps/android/scripts/build-whatsapp-client.sh /ruta/al/android-ndk-r30
```

Si compilas con WSL, ejecuta los scripts sobre el mismo checkout que abrirás desde Windows. Ambos dejan los ejecutables en `apps/android/android/app/src/generated/jniLibs`. Para compilar el cliente se necesitan también Go y `patch` en ese entorno. Gradle añade `yt-dlp` y sus dependencias Python al APK. El recorte y la exportación se ejecutan en el teléfono. La descarga desde YouTube y el envío a WhatsApp requieren Internet.

Desde la raíz del repositorio, en PowerShell:

```powershell
npm ci
npm run android:sync --workspace=@stiksound/android
Set-Location apps/android/android
.\gradlew.bat :app:assembleDebug
```

El APK de pruebas se genera en `apps/android/android/app/build/outputs/apk/debug/app-debug.apk`. Puedes instalarlo en Android 10 o posterior. En macOS o Linux, usa `./gradlew :app:assembleDebug` en el mismo directorio.

La interfaz se empaqueta dentro de la aplicación. Media3 genera un MP4 de 512 × 512 con H.264 y AAC. Android guarda los videos en su biblioteca de medios y los mantiene al desinstalar StikSound.

## Comprobar en el teléfono

1. Importa una imagen y un audio que dure más de 10 segundos.
2. Pon **Duración del recorte** en 3,7 segundos, mueve el inicio del tramo y escúchalo.
3. Abre **Elegir ubicación**, cancela y vuelve a abrir el selector. Guarda el video en Descargas con un nombre propio y comprueba que **Abrir video** lo reproduce. Guarda también una copia en la galería.
4. Repite con 10 segundos en modo avión.
5. Carga un video corto con **Desde YouTube**, elige una duración de 6,2 segundos, mueve el inicio, escucha el tramo y aplica el recorte. Genera el video y comprueba que el MP4 contiene el tramo seleccionado.
6. Comprueba que los videos aparecen en el selector de **Crear sticker** de WhatsApp. En cuentas que ya tengan el botón **Audio**, conserva el audio original y prueba a reproducir el sticker en un segundo teléfono.
7. Usa **Vincular WhatsApp** para vincular una cuenta de prueba antes de generar un MP4. Después de generarlo, pulsa **Enviar a WhatsApp → Enviar a mi chat**. Comprueba que aparece un sticker con icono de sonido y que puedes escucharlo. Luego comprueba que **Desvincular** retira la sesión.
