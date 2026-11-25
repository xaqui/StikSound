# StikSound para Android

StikSound combina una imagen PNG, JPG o WebP con audio local MP3, WAV o M4A. Elige el tramo de 5 o 10 segundos, escúchalo y usa **Guardar MP4**. El video queda en la galería, en `Movies/StikSound`.

Cuando tu cuenta de WhatsApp tenga habilitado **Audio** en el creador de stickers, podrás seleccionar el archivo desde **Crear sticker** y conservar su sonido.

## Compilar el APK

Necesitas Node.js 22 o superior, JDK 21 y la plataforma Android SDK 36. Configura `JAVA_HOME` y `ANDROID_HOME` para que Gradle los encuentre.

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
2. Elige **5 s**, mueve el inicio del tramo y escúchalo.
3. Guarda y abre el video desde la galería. Comprueba imagen, audio y duración.
4. Repite con **10 s** en modo avión.
5. Comprueba que los videos aparecen en el selector de **Crear sticker** de WhatsApp. En cuentas que ya tengan el botón **Audio**, conserva el audio original y prueba a reproducir el sticker en un segundo teléfono.
