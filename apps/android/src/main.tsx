import React from "react";
import { createRoot } from "react-dom/client";
import { StikSoundError, type ExportArtifact, type LocaleCode } from "@stiksound/core";
import { StikSoundMinimalApp, type ExtraAudioSourceProps, type ShellBridge, type UiLabels } from "@stiksound/ui";
import { AndroidMediaEngine, androidMedia, toBase64 } from "./android-media";
import { YoutubeAudioPicker } from "./YoutubeAudioPicker";
import { WhatsAppSendAction } from "./WhatsAppSendAction";
import "../../../packages/ui/src/styles.css";
import "../../web/src/mobile.css";
import "./styles.css";

function mp4ToBase64(artifact: ExportArtifact): Promise<string> {
  if (artifact.mimeType !== "video/mp4") throw new StikSoundError("encode-failed");
  return toBase64(new Blob([artifact.bytes.slice().buffer], { type: "video/mp4" }));
}

const shell: ShellBridge = {
  async saveArtifact(artifact) {
    const video = await mp4ToBase64(artifact);
    const { name } = await androidMedia.saveVideo({ video });
    return name;
  },
  async saveArtifactAs(artifact) {
    const video = await mp4ToBase64(artifact);
    const { token } = await androidMedia.stageVideoForPicker({ video });
    const result = await androidMedia.saveVideoAs({ token });
    return "cancelled" in result ? null : (result.name ?? artifact.fileName);
  },
  openSavedArtifact: () => androidMedia.openSavedVideo()
};

const labels: Record<LocaleCode, Partial<UiLabels>> = {
  es: {
    stickerDropTitle: "Elige una imagen",
    stickerDropHint: "PNG, JPG o WebP de tu teléfono",
    hoverCropHint: "Arrastra para encuadrar",
    audioPickBtn: "Elegir audio",
    exportDisabledMissingSticker: "Elige una imagen primero",
    exportDisabledMissingAudio: "Elige un archivo de audio",
    exportTooltip: "Generar MP4",
    downloadBtnLabel: "Generar MP4",
    copyAgainBtn: "Abrir video",
    exportSuccessVideo: "Guardado en la galería · Movies/StikSound/{file}",
    aboutRights: "Puedes elegir el MP4 desde Crear sticker cuando el editor de WhatsApp permita conservar el audio."
  },
  en: {
    stickerDropTitle: "Choose an image",
    stickerDropHint: "PNG, JPG or WebP from your phone",
    hoverCropHint: "Drag to frame",
    audioPickBtn: "Choose audio",
    exportDisabledMissingSticker: "Choose an image first",
    exportDisabledMissingAudio: "Choose an audio file",
    exportTooltip: "Generate MP4",
    downloadBtnLabel: "Generate MP4",
    copyAgainBtn: "Open video",
    exportSuccessVideo: "Saved to your gallery · Movies/StikSound/{file}",
    aboutRights: "Pick the MP4 from Create sticker when the WhatsApp editor lets you keep its audio."
  }
};

const locale: LocaleCode = navigator.language.toLowerCase().startsWith("es") ? "es" : "en";
document.documentElement.lang = locale;

function renderYoutubePicker(props: ExtraAudioSourceProps) {
  return <YoutubeAudioPicker {...props} />;
}

createRoot(document.getElementById("root")!).render(
  <StikSoundMinimalApp
    engine={new AndroidMediaEngine()}
    shell={shell}
    initialLocale={locale}
    platform={{ galleryExport: true, myInstantsUrl: false, transparentVideo: false }}
    labelOverrides={labels}
    renderExtraAudioSource={renderYoutubePicker}
    renderAccountAction={(language, disabled) => <WhatsAppSendAction locale={language} disabled={disabled} />}
    renderReadyVideoActions={(artifact, language, disabled) =>
      <WhatsAppSendAction artifact={artifact} locale={language} disabled={disabled} />}
  />
);
