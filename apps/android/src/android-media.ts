import { registerPlugin } from "@capacitor/core";
import {
  LIMITS,
  StikSoundError,
  computeSquareCrop,
  stickerMimeType,
  type VideoRenderRequest,
  type VideoRenderResult
} from "@stiksound/core";
import { WebMediaEngine, encodeWavBytes, sniffAudioContainer, sniffImageHeader } from "@stiksound/media-web";

export const androidMedia = registerPlugin<{
  encodeMp4(input: { image: string; audio: string; durationMs: number }): Promise<{
    video: string;
    durationMs: number;
  }>;
  saveVideo(input: { video: string }): Promise<{ name: string }>;
  stageVideoForPicker(input: { video: string }): Promise<{ token: string }>;
  saveVideoAs(input: { token: string }): Promise<{ cancelled: true } | { name?: string }>;
  openSavedVideo(): Promise<void>;
}>("StikSoundMedia");

export function toBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(",", 2)[1]!);
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
}

export class AndroidMediaEngine extends WebMediaEngine {
  public override async probeImage(bytes: Uint8Array) {
    if (bytes.length > LIMITS.MAX_IMAGE_BYTES) {
      throw new StikSoundError("file-too-large");
    }
    const info = sniffImageHeader(bytes);
    if (info.format === "gif" || info.animated) {
      throw new StikSoundError("unsupported-image");
    }
    try {
      const bitmap = await createImageBitmap(new Blob([bytes.slice().buffer], { type: stickerMimeType(info.format) }));
      const { width, height } = bitmap;
      bitmap.close();
      return { ...info, width, height };
    } catch {
      throw new StikSoundError("unsupported-image");
    }
  }

  public override async probeAudio(bytes: Uint8Array) {
    const { format } = sniffAudioContainer(bytes);
    if (format !== "mp3" && format !== "wav" && format !== "m4a") {
      throw new StikSoundError("unsupported-audio");
    }
    return super.probeAudio(bytes);
  }

  public override async renderVideo(request: VideoRenderRequest): Promise<VideoRenderResult> {
    const pcm = await this.renderAudio(request.audioBytes, {
      start_ms: request.startMs,
      end_ms: request.endMs,
      volume: request.volume
    });
    const bitmap = await createImageBitmap(new Blob([request.stickerBytes.slice().buffer], {
      type: stickerMimeType(request.stickerFormat)
    }));
    const canvas = document.createElement("canvas");
    try {
      const crop = computeSquareCrop(bitmap.width, bitmap.height, request.cropX, request.cropY);
      // Use an encoder-friendly, fixed resolution, including for tiny source images.
      canvas.width = canvas.height = LIMITS.STICKER_DIMENSION_PX;
      const ctx = canvas.getContext("2d", { alpha: false });
      if (!ctx) throw new StikSoundError("encode-failed");
      ctx.fillStyle = request.matteColor;
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(
        bitmap,
        crop.srcX, crop.srcY, crop.cropSide, crop.cropSide,
        0, 0, canvas.width, canvas.height
      );
    } finally {
      bitmap.close();
    }
    const frame = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob((blob) => blob ? resolve(blob) : reject(new StikSoundError("encode-failed")), "image/png");
    });
    // Both local and YouTube clips pass through renderAudio: mono PCM at 48 kHz.
    // Use the selected sample count, not the padded AAC/container duration, for WhatsApp.
    const durationMs = Math.round(pcm.samples.length / 48);
    if (pcm.sampleRate !== 48000 || pcm.channels !== 1 || durationMs < 100 || durationMs > 10000 || !pcm.samples.every(Number.isFinite)) {
      throw new StikSoundError("encode-failed", "Invalid normalized PCM audio.");
    }
    const wav = new Blob([encodeWavBytes(pcm).slice().buffer], { type: "audio/wav" });
    const [image, audio] = await Promise.all([toBase64(frame), toBase64(wav)]);
    const output = await androidMedia.encodeMp4({ image, audio, durationMs });
    return {
      bytes: Uint8Array.from(atob(output.video), (byte) => byte.charCodeAt(0)),
      mimeType: "video/mp4",
      extension: "mp4",
      durationMs,
      hasAlpha: false
    };
  }
}
