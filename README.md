<div align="center">

<img src="docs/assets/app-icon.svg" alt="StikSound App Icon" width="120" height="120" />

# StikSound

**Crea stickers con sonido de hasta 10 segundos. Elige una imagen y un audio, recorta el fragmento y genera un video. En Android puedes importar audio desde YouTube y enviar el sticker a tu propio chat de WhatsApp.**

[![Usar en la Web](https://img.shields.io/badge/Usar%20en%20la%20Web-GitHub%20Pages-0ea5e9?style=for-the-badge&logo=githubpages&logoColor=white)](https://silverfeit.github.io/StikSound/)
[![Descargar APK](https://img.shields.io/badge/Android-APK%201.1.11-25D366?style=for-the-badge&logo=android&logoColor=white)](https://github.com/xaqui/StikSound/releases/download/android-v1.1.11/StikSound-Android-1.1.11.apk)
[![Descargar](https://img.shields.io/github/v/release/SilverFeit/StikSound?style=for-the-badge&label=Descargar&color=25D366)](https://github.com/SilverFeit/StikSound/releases/latest)

[![Platforms](https://img.shields.io/badge/Platforms-Android%20%7C%20Web%20%7C%20Windows%20%7C%20macOS%20%7C%20Chrome-25D366?style=flat-square)](#usar-en-la-web-vs-instalar)
[![Local Processing](https://img.shields.io/badge/Procesamiento-100%25%20local-10b981?style=flat-square)](#privacidad-y-seguridad)
[![License](https://img.shields.io/badge/License-MIT%20OR%20Apache--2.0-6366f1?style=flat-square)](LICENSE-MIT)

[**Usar en la Web**](https://silverfeit.github.io/StikSound/) · [**Android**](#android) · [**Escritorio y extensión**](https://github.com/SilverFeit/StikSound/releases/latest) · [**Guía de uso**](#guía-de-uso-paso-a-paso) · [**Cómo funciona internamente**](#cómo-funciona-internamente) · [**Desarrollo**](#desarrollo)

</div>

---

## 🌐 Usar en la Web vs. Instalar

Puedes usar **StikSound directamente desde el navegador** sin instalar nada (funciona en PC, Android y iPhone como PWA), pero ten en cuenta la diferencia con **MyInstants**:

> [!IMPORTANT]
> **Versión Web ([silverfeit.github.io/StikSound](https://silverfeit.github.io/StikSound/)):** funciona **solo con audios ya descargados** en tu dispositivo (`MP3`, `WAV`, `M4A`, `OGG`, `AAC`) o el sonido de un video corto.
>
> **¿Quieres pegar enlaces directos de MyInstants?** Por seguridad de los navegadores (CORS), MyInstants bloquea la descarga directa desde páginas web. Para usar enlaces de MyInstants **toca instalar** la [app de escritorio (Windows/macOS) o la extensión de Chrome](https://github.com/SilverFeit/StikSound/releases/latest) — o bien descargar primero el MP3 desde MyInstants y elegirlo manualmente en la web.

| Característica | 🌐 Web (GitHub Pages) | 🤖 Android | 💻 Escritorio / 🧩 Extensión Chrome |
| --- | :---: | :---: | :---: |
| **Instalación** | [Abrir en el navegador](https://silverfeit.github.io/StikSound/) | [Instalar el APK](#android) | [Descargar release](https://github.com/SilverFeit/StikSound/releases/latest) |
| **Edición y codificación locales** | ✅ | ✅ | ✅ |
| **Imágenes de entrada** | PNG, JPG, WebP, GIF | PNG, JPG, WebP estático | PNG, JPG, WebP, GIF |
| **Videos cortos (`MP4`, `MOV`, `WebM`) como entrada** | ✅ | — | — |
| **Duración del recorte** | Máximo de 5 o 10 s | Ajustable de 0,1 a 10 s | Máximo de 5 o 10 s |
| **Archivos de audio locales** | ✅ | MP3, WAV, M4A | ✅ |
| **Importar audio de YouTube** | — | ✅ | — |
| **Pegar enlaces directos de MyInstants** | ❌ *(descarga el MP3 primero)* | — | ✅ |
| **Enviar un sticker con sonido a tu propio chat de WhatsApp** | — | ✅ | — |
| **WebM con transparencia** | ❌ *(solo MP4 en móvil/web)* | — | ✅ |

---

## Qué hace StikSound

StikSound combina **una imagen cuadrada** y **un fragmento de audio** en un archivo descargable o copiable. En Android puedes ajustar la duración hasta 10 segundos. En web, escritorio y la extensión puedes elegir el máximo con el botón `5s | 10s` (por defecto, 10 segundos).

Según la plataforma, permite:

- Usar stickers o memes en **PNG, JPG/JPEG, WebP o GIF**.
- Trabajar con **GIF animados**, reproduciéndolos en bucle durante el fragmento exportado.
- Agregar audio desde un archivo local **MP3, WAV, OGG, M4A o AAC**.
- Pegar un enlace de **MyInstants** y descargar ese sonido de forma validada.
- Seleccionar un fragmento de audio de **0,1 a 10 segundos**.
- Exportar un **MP4 compatible**, un **WebM con transparencia**, un **paquete ZIP** o un **WebP estático**.
- Guardar y reabrir proyectos `.stiksound.zip` con la imagen, el audio y la configuración del recorte.

> En Android, **Generar MP4** prepara el video. Para recibir el sticker con sonido en tu propio chat, elige **Enviar a WhatsApp**. Puedes marcarlo como favorito desde WhatsApp si tu cliente admite la reproducción de stickers con sonido.

---

## Guía de uso paso a paso

Estos pasos describen el editor web, de escritorio y de la extensión. El flujo móvil está en la [guía de Android](apps/android/README.md).

### 1. Carga el sticker

Tienes tres formas de cargar la imagen:

- Pegarla directamente con `Ctrl + V` o `Cmd + V`.
- Arrastrarla sobre la zona central.
- Hacer clic en la zona central y elegir el archivo.

StikSound analiza los bytes reales del archivo, no solamente su extensión. Así comprueba el formato, las dimensiones, si tiene transparencia y si es un GIF animado.

### 2. Encuadra la imagen en formato 1:1

Los stickers usan formato cuadrado. Si la imagen original no es cuadrada:

- StikSound calcula automáticamente un recorte `1:1` centrado.
- Puedes mover el mouse sobre la imagen, **sin hacer clic**, para desplazar el encuadre horizontal o verticalmente.
- La salida nunca se escala hacia arriba artificialmente: usa el lado menor de la imagen, con un máximo de `512 × 512 px`.
- Las dimensiones se redondean a números pares para evitar incompatibilidades con codificadores de video.

### 3. Agrega el audio

También tienes tres opciones:

- Arrastrar un archivo de audio sobre la barra inferior.
- Pulsar el botón **Audio** y elegir un archivo.
- Pegar un enlace válido de MyInstants.

Límites del archivo de origen:

| Regla | Límite |
| --- | ---: |
| Tamaño máximo del audio | 25 MB |
| Duración máxima del audio importado | 3 minutos |
| Duración mínima del fragmento seleccionado | 0,1 segundos |
| Duración máxima del fragmento exportado | 5 o 10 segundos (botón; por defecto 10) |

Si el audio dura lo mismo o menos que el máximo elegido, StikSound selecciona el audio completo automáticamente. Si dura más, selecciona los primeros 5 o 10 segundos (según el botón; 10 por defecto) y te permite mover esa ventana.

### 4. Ajusta el fragmento de sonido

La barra inferior muestra una forma de onda calculada a partir del audio real:

- Las barras representan picos mínimos y máximos en 1024 divisiones del audio.
- Al hacer clic sobre la onda, la ventana de recorte se centra cerca de ese punto.
- Si el audio supera el máximo elegido (`5s` o `10s`), aparece un deslizador para mover la ventana a lo largo del archivo.
- El indicador de la derecha muestra `seleccionado / máximo`, por ejemplo `10.0s / 10.0s`.
- El botón de reproducción escucha exactamente el tramo seleccionado.

### 5. Elige el fondo

Si el sticker tiene transparencia aparecen estas opciones:

- **Transparente:** exporta WebM con canal alfa cuando el navegador o WebView lo admite.
- **Blanco / Negro / Color:** compone la imagen sobre un fondo sólido para MP4.

MP4 no conserva transparencia real; por eso la transparencia se rellena con el color elegido. WebM sí puede conservar canal alfa mediante VP9 cuando WebCodecs está disponible.

### 6. Previsualiza, copia o descarga

Botones principales:

| Botón | Acción |
| --- | --- |
| `✕` | Borra sticker, audio, recorte y vista previa para empezar de cero. |
| `➔` | Genera la vista previa compatible e intenta copiar el resultado al portapapeles. |
| `⬇` | Abre el selector de formato y descarga el archivo elegido. |
| `⋯` | Abre opciones de proyecto, idioma y licencias. |

Si el sistema operativo o el navegador no permite copiar videos al portapapeles, usa `⬇` y comparte el archivo descargado manualmente.

---

## Formatos de entrada y salida

### Entrada de imagen

| Formato | Compatibilidad |
| --- | --- |
| PNG | Compatible, incluida transparencia. |
| JPG/JPEG | Compatible, sin transparencia. |
| WebP | Compatible como imagen de entrada; la animación WebP no es el flujo principal de v1. |
| GIF | Compatible; los GIF animados se decodifican por cuadros y se repiten en bucle. |
| MP4, MOV, WebM | Solo en la versión web, como clip de entrada de hasta 60 segundos. La exportación sigue el máximo de 5 o 10 segundos. |

Límites de seguridad para imágenes:

- 20 MB por archivo.
- Máximo 8000 px de ancho o alto.
- Máximo 40 megapíxeles decodificados.

### Entrada de audio

| Formato | Compatibilidad |
| --- | --- |
| MP3 | Compatible a través del decodificador del navegador/WebView o Rust. |
| WAV | Compatible; además existe un decodificador PCM de respaldo. |
| OGG | Compatible cuando el decodificador de la plataforma lo admite. |
| M4A/AAC | Compatible cuando el decodificador de la plataforma lo admite. |

### Salida

| Formato | Uso recomendado | Qué contiene |
| --- | --- | --- |
| MP4 | Máxima compatibilidad | Video cuadrado con fondo sólido y audio AAC cuando WebCodecs está disponible. |
| WebM | Alta calidad/transparencia | Video VP9 con alfa y audio Opus cuando WebCodecs está disponible. |
| ZIP `.stiksound.zip` | Paquete portable/proyecto | Imagen, audio y metadatos del proyecto o paquete. |
| WebP | Sticker estático | Una imagen `1:1` sin audio, optimizada para entrar en el límite de 100 KB. |

La duración del video exportado sigue al fragmento de audio seleccionado, con una tolerancia de validación de ±50 ms.

---

## Cómo funciona internamente

### Flujo general

```text
Sticker/Imagen + Audio
        │
        ▼
Validación y lectura de formatos
        │
        ├─ Imagen: dimensiones, alpha, animación y recorte 1:1
        │
        └─ Audio: duración, canales, sample rate, mezcla mono y forma de onda
        │
        ▼
Proyecto en memoria
        │
        ├─ sticker
        ├─ audio
        ├─ start_ms / end_ms del fragmento
        └─ formato de exportación elegido
        │
        ▼
Validación antes de exportar
        │
        ▼
Renderizado local
        │
        ├─ video MP4/WebM
        ├─ paquete ZIP
        └─ WebP estático
        │
        ▼
Vista previa, copia o descarga
```

### Pipeline de imagen

1. Se leen los bytes del archivo y se identifica el formato por cabecera.
2. Se rechazan imágenes demasiado grandes o potencialmente peligrosas por dimensiones.
3. Se calcula el recorte cuadrado desde `crop_x` y `crop_y` normalizados.
4. En imágenes estáticas se dibuja un único cuadro.
5. En GIF animados se decodifican los cuadros y sus tiempos; luego se programa una secuencia en bucle que cubre exactamente la duración seleccionada.
6. Para MP4 se compone sobre el color de fondo elegido; para WebM se conserva el canal alfa cuando el codificador lo permite.

### Pipeline de audio

1. Se prueba el archivo y se obtiene duración, sample rate y número de canales.
2. El audio se decodifica y se mezcla a mono.
3. Se calculan 1024 picos para dibujar la forma de onda.
4. El fragmento se recorta con `start_ms` y `end_ms` enteros en milisegundos.
5. El fragmento se remuestrea a **48 kHz mono**, que es la base usada por la exportación.
6. La validación exige una selección entre **100 ms y el máximo elegido (5.000 o 10.000 ms; por defecto 10.000)**.

### Codificación de video

StikSound usa dos rutas locales, en este orden:

1. **WebCodecs + muxers TypeScript:** cuando la plataforma expone `VideoEncoder` y `AudioEncoder`, genera MP4 H.264/AAC o WebM VP9/Opus sin invocar servicios externos.
2. **Canvas + MediaRecorder:** si WebCodecs no está disponible, dibuja el canvas, captura el stream y graba audio/video con los códecs que soporte esa plataforma.

Si ninguna de las dos rutas existe, la exportación de video devuelve un error estructurado en lugar de fallar silenciosamente.

### Proyectos `.stiksound.zip`

Un proyecto guardado contiene:

```text
manifest.json
assets/<archivo-de-imagen>
assets/<archivo-de-audio>
```

El manifiesto guarda:

- identificadores y nombres de assets;
- formato, dimensiones y transparencia de la imagen;
- duración, sample rate y origen del audio;
- `start_ms`, `end_ms`, volumen y fades;
- perfil de exportación activo.

Al abrirlo se validan las rutas internas para impedir entradas maliciosas como `../` y se recalcula la forma de onda.

---

## Arquitectura del repositorio

```text
apps/
  android/       App Android con Capacitor, Media3 y envío a WhatsApp
  desktop/       App Tauri para Windows/macOS
  extension/     Extensión Chrome Manifest V3
  web/           App Web / PWA desplegada en GitHub Pages
packages/
  core/          Modelo de proyecto, invariantes, validación y casos de uso
  ui/            Editor React, barra de recorte y textos i18n
  media-web/     Sniffing, decodificación, trim, waveform, mux y ZIP en TypeScript
  providers/     Extracción y política de URLs de MyInstants
crates/
  audio-engine/  Probe/decodificación/trim de audio en Rust
  image-engine/  Probe y utilidades de imagen en Rust
  video-engine/  Validación y mux de video en Rust
  project-store/ Escritura atómica y paquetes en Rust
docs/            Requisitos, arquitectura, especificaciones y decisiones
```

React llama a los casos de uso de `packages/core`, que delegan el trabajo de medios en el motor de cada plataforma. Android usa Media3 para generar el MP4 y herramientas nativas para importar audio de YouTube y preparar el sticker con sonido.

---

## Instalación

### Android

El APK 1.1.11 es una compilación de prueba para **Android 10 o posterior** en `arm64-v8a` y `x86_64`. [Descargar APK](https://github.com/xaqui/StikSound/releases/download/android-v1.1.11/StikSound-Android-1.1.11.apk) · [Ver release](https://github.com/xaqui/StikSound/releases/tag/android-v1.1.11)

1. Abre el APK en el teléfono para instalar StikSound.
2. Elige una imagen PNG, JPG o WebP estática y un audio local, o pega un enlace en **Desde YouTube**. Ajusta el inicio y la duración del recorte.
3. Pulsa **Generar MP4**. Puedes guardar el video en la galería o elegir una carpeta y un nombre.
4. Si aún no has vinculado tu cuenta, abre **Vincular WhatsApp** y pulsa **Generar código**. Selecciona y copia el código, y pégalo en **Dispositivos vinculados → Vincular dispositivo → Vincular con número de teléfono** en WhatsApp.
5. Para recibir el sticker con sonido, pulsa **Enviar a WhatsApp → Enviar a mi chat** y abre tu chat en WhatsApp.

Consulta la [guía de Android](apps/android/README.md) para ver los límites de YouTube, la vinculación paso a paso y cómo compilar el APK.

### Windows y macOS

1. Abre [**Releases**](https://github.com/SilverFeit/StikSound/releases/latest).
2. Descarga el instalador o ejecutable para tu plataforma:
   - Windows: archivo `windows-x64`.
   - macOS: archivo `macos-universal`.
3. Abre StikSound. No necesitas instalar FFmpeg ni un editor de video aparte para el flujo principal.

En macOS, si aparece el aviso de desarrollador no verificado, haz clic derecho sobre la app y elige **Abrir**.

### Extensión de Chrome, Edge o Brave

1. Descarga `StikSound-*-chrome-extension.zip` desde [**Releases**](https://github.com/SilverFeit/StikSound/releases/latest).
2. Descomprímelo en una carpeta permanente.
3. Abre `chrome://extensions/`.
4. Activa **Modo de desarrollador**.
5. Pulsa **Cargar descomprimida** y selecciona la carpeta descomprimida.
6. Haz clic en el icono de StikSound: se abrirá el editor en una pestaña.

---

## Privacidad y seguridad

- No existe un servidor de StikSound que reciba tus imágenes o audios.
- El procesamiento de medios se hace localmente en la app o en la pestaña de la extensión.
- Las descargas se inician al cargar un enlace de MyInstants en escritorio o en la extensión, o uno de YouTube en Android.
- El envío desde Android usa una sesión vinculada de WhatsApp no oficial. StikSound guarda la sesión en el almacenamiento privado de la app y envía el sticker a tu propio chat tras tu confirmación.
- MyInstants está restringido por política de URLs:
  - solo HTTPS;
  - solo `myinstants.com` y `www.myinstants.com`;
  - sin usuario/contraseña embebidos;
  - sin puertos distintos de 443;
  - máximo 2 redirecciones;
  - máximo 25 MB por audio;
  - tiempo máximo de descarga de 20 segundos.
- En desktop, la descarga se realiza desde el backend Rust para evitar limitaciones de CORS y aplica validaciones adicionales de direcciones IP privadas o reservadas.
- Los paquetes ZIP se validan contra path traversal antes de abrirse.
- Los sonidos descargados desde MyInstants pertenecen a sus respectivos autores.

---

## Desarrollo

### Requisitos

- Node.js 22 o superior.
- npm 10 o superior.
- Rust stable.
- Para compilar la app Tauri en Linux pueden hacer falta las dependencias nativas de WebKitGTK indicadas por la documentación de Tauri; en Windows y macOS se usan los WebViews del sistema.

### Instalar dependencias

```bash
git clone https://github.com/SilverFeit/StikSound.git
cd StikSound
npm install
```

### Ejecutar validaciones

```bash
npm run typecheck
npm test
npm run build
cargo test --workspace --exclude stiksound-desktop
```

### Ejecutar la extensión en modo desarrollo

```bash
npm run build --workspace=@stiksound/extension
```

Luego carga `apps/extension/dist` como extensión descomprimida desde `chrome://extensions/`.

Para reconstruir automáticamente al editar:

```bash
npm run dev --workspace=@stiksound/extension
```

### Ejecutar el frontend desktop con Vite

```bash
npm run dev --workspace=@stiksound/desktop
```

### Ejecutar la app Tauri completa

```bash
cd apps/desktop
npx tauri dev
```

### Compilar la app desktop

```bash
cd apps/desktop
npx tauri build
```

### Compilar la app Android

La [guía de compilación para Android](apps/android/README.md#compilar-el-apk) incluye los requisitos y los comandos para preparar FFmpeg, QuickJS, el cliente vinculado y el APK.

---

## Solución de problemas

| Problema | Causa probable | Qué hacer |
| --- | --- | --- |
| “Enlace rechazado por seguridad” | La URL no es HTTPS de MyInstants o tiene formato no permitido | Copia el enlace público del instante o el archivo directo desde `myinstants.com`. |
| “No se pudo leer este audio” | El archivo está corrupto o el códec no existe en esa plataforma | Prueba con MP3 o WAV, o exporta nuevamente el audio desde otra app. |
| El video transparente sale con fondo | Elegiste MP4 o la plataforma no soporta alfa VP9 | Usa la salida WebM transparente. |
| El botón copiar no pega en WhatsApp | El navegador/sistema bloquea videos en el portapapeles | Descarga el archivo con `⬇` y compártelo manualmente. |
| El audio suena recortado | El fragmento seleccionado está limitado al máximo elegido (5 o 10 segundos) | Cambia el botón `5s \| 10s`, mueve la ventana de recorte o usa un audio más corto. |
| El WebP falla por tamaño | WhatsApp exige stickers estáticos pequeños | Usa una imagen más simple o exporta como video. |

---

## Documentación adicional

- Índice técnico: [docs/README.md](docs/README.md)
- Arquitectura: [docs/architecture/overview.md](docs/architecture/overview.md)
- Requisitos funcionales: [docs/requirements/functional-requirements.md](docs/requirements/functional-requirements.md)
- Exportación: [docs/specifications/export.md](docs/specifications/export.md)
- Seguridad: [docs/specifications/security.md](docs/specifications/security.md)
- Plan de pruebas: [docs/qa/test-plan.md](docs/qa/test-plan.md)

## License

Dual-licensed under either of:

- Apache License, Version 2.0 ([LICENSE-APACHE](LICENSE-APACHE))
- MIT License ([LICENSE-MIT](LICENSE-MIT))

at your option (`MIT OR Apache-2.0`).
