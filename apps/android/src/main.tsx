import React from "react";
import { createRoot } from "react-dom/client";
import { StikSoundError, type LocaleCode } from "@stiksound/core";
import { StikSoundMinimalApp, type ShellBridge, type UiLabels } from "@stiksound/ui";
import { AndroidMediaEngine, androidMedia, toBase64 } from "./android-media";
import "../../../packages/ui/src/styles.css";
import "../../web/src/mobile.css";
import "./styles.css";

const shell: ShellBridge = {
  async saveArtifact(artifact) {
    if (artifact.mimeType !== "video/mp4") throw new StikSoundError("encode-failed");
    const video = await toBase64(new Blob([artifact.bytes.slice().buffer], { type: "video/mp4" }));
    const { name } = await androidMedia.saveVideo({ video });
    return name;
  },
  openSavedArtifact: () => androidMedia.openSavedVideo()
};

const labels: Record<LocaleCode, Partial<UiLabels>> = {
  es: {
    stickerDropTitle: "Elige una imagen",
    stickerDropHint: "PNG, JPG o WebP de tu teléfono",
    hoverCropHint: "Arrastra para encuadrar",
    audioPickBtn: "Elegir audio",
    exportTooltip: "Guardar MP4 en la galería",
    downloadBtnLabel: "Guardar MP4",
    copyAgainBtn: "Abrir video",
    exportSuccessVideo: "Guardado en la galería · Movies/StikSound/{file}",
    aboutRights: "Puedes elegir el MP4 desde Crear sticker cuando el editor de WhatsApp permita conservar el audio."
  },
  en: {
    stickerDropTitle: "Choose an image",
    stickerDropHint: "PNG, JPG or WebP from your phone",
    hoverCropHint: "Drag to frame",
    audioPickBtn: "Choose audio",
    exportTooltip: "Save MP4 to your gallery",
    downloadBtnLabel: "Save MP4",
    copyAgainBtn: "Open video",
    exportSuccessVideo: "Saved to your gallery · Movies/StikSound/{file}",
    aboutRights: "Pick the MP4 from Create sticker when the WhatsApp editor lets you keep its audio."
  }
};

const locale: LocaleCode = navigator.language.toLowerCase().startsWith("es") ? "es" : "en";
document.documentElement.lang = locale;

createRoot(document.getElementById("root")!).render(
  <StikSoundMinimalApp
    engine={new AndroidMediaEngine()}
    shell={shell}
    initialLocale={locale}
    platform={{ galleryExport: true, myInstantsUrl: false, transparentVideo: false }}
    labelOverrides={labels}
  />
);
