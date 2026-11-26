import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";

export interface YoutubeAudioTrack {
  id: string;
  title: string;
  durationMs: number;
  url: string;
  peakIntervalMs: number;
  peaks: Uint8Array;
}

type NativeTrack = Omit<YoutubeAudioTrack, "peaks"> & { peaks: string };

export interface YoutubeProgress {
  id: string;
  stage: "checking" | "downloading" | "waveform";
  percent?: number;
}

const native = registerPlugin<{
  importAudio(input: { url: string; id: string }): Promise<NativeTrack>;
  trimAudio(input: { id: string; startMs: number; endMs: number }): Promise<{ wav: string }>;
  releaseAudio(input: { id: string }): Promise<void>;
  addListener(event: "youtubeProgress", listener: (progress: YoutubeProgress) => void): Promise<PluginListenerHandle>;
}>("StikSoundYoutube");

function decodeBytes(encoded: string): Uint8Array {
  return Uint8Array.from(atob(encoded), (byte) => byte.charCodeAt(0));
}

export const youtubeAudio = {
  async load(url: string, id: string): Promise<YoutubeAudioTrack> {
    const track = await native.importAudio({ url, id });
    return { ...track, url: Capacitor.convertFileSrc(track.url), peaks: decodeBytes(track.peaks) };
  },
  async trim(id: string, startMs: number, endMs: number): Promise<Uint8Array> {
    const { wav } = await native.trimAudio({ id, startMs, endMs });
    return decodeBytes(wav);
  },
  release: (id: string) => native.releaseAudio({ id }),
  onProgress: (listener: (progress: YoutubeProgress) => void) => native.addListener("youtubeProgress", listener)
};
