import React, { useCallback, useEffect, useRef, useState } from "react";
import { LIMITS } from "@stiksound/core";
import { AudioDurationControl, type ExtraAudioSourceProps } from "@stiksound/ui";
import { youtubeAudio, type YoutubeAudioTrack, type YoutubeProgress } from "./youtube-audio";
import "./youtube-audio.css";

const COPY = {
  es: {
    heading: "Audio de YouTube",
    open: "Desde YouTube",
    adjust: "Ajustar audio de YouTube",
    url: "Enlace del video o Short",
    load: "Cargar audio",
    sourceLimit: "Hasta 15 minutos de audio · 25 MB",
    change: "Cambiar enlace",
    close: "Cerrar",
    cancel: "Cancelar",
    preview: "Escuchar fragmento",
    pause: "Pausar",
    use: "Usar fragmento",
    range: "Inicio del fragmento",
    duration: "Duración del fragmento",
    hint: "Desliza la onda para mover el recorte. Usa la primera barra para saltar a otro punto.",
    checking: "Comprobando el video…",
    downloading: "Descargando audio…",
    waveform: "Preparando la onda…",
    trimming: "Recortando audio…",
    releasing: "Cancelando…",
    errors: {
      "invalid-link": "Pega un enlace a un video o Short de YouTube.",
      "unavailable": "Este video no está disponible para importar.",
      "duration": "El video supera los 15 minutos o es demasiado corto.",
      "too-large": "La pista de audio supera los 25 MB.",
      "no-audio": "YouTube no ofrece una pista de audio que se pueda descargar.",
      "network": "Falló la conexión con YouTube. Inténtalo de nuevo.",
      "busy": "La importación anterior aún se está cancelando. Inténtalo en unos segundos.",
      "runtime": "Esta instalación no incluye las herramientas de audio.",
      "trim": "No se pudo usar este fragmento. Prueba a cambiar el inicio del recorte.",
      "preview": "No se pudo reproducir la vista previa.",
      "download-failed": "No se pudo descargar el audio. Comprueba el enlace e inténtalo de nuevo."
    }
  },
  en: {
    heading: "YouTube audio",
    open: "From YouTube",
    adjust: "Adjust YouTube audio",
    url: "Video or Short link",
    load: "Load audio",
    sourceLimit: "Up to 15 minutes of audio · 25 MB",
    change: "Change link",
    close: "Close",
    cancel: "Cancel",
    preview: "Play selection",
    pause: "Pause",
    use: "Use selection",
    range: "Selection start",
    duration: "Selection duration",
    hint: "Drag the waveform to move the clip. Use the first slider to jump to another point.",
    checking: "Checking the video…",
    downloading: "Downloading audio…",
    waveform: "Preparing the waveform…",
    trimming: "Trimming audio…",
    releasing: "Cancelling…",
    errors: {
      "invalid-link": "Paste a link to a YouTube video or Short.",
      "unavailable": "This video is not available to import.",
      "duration": "The video is longer than 15 minutes or too short.",
      "too-large": "The audio track is larger than 25 MB.",
      "no-audio": "YouTube did not offer a downloadable audio track.",
      "network": "Could not connect to YouTube. Try again.",
      "busy": "The previous import is still cancelling. Try again in a moment.",
      "runtime": "This installation does not include the audio tools.",
      "trim": "Could not use this selection. Try moving the start of the clip.",
      "preview": "Could not play the selection.",
      "download-failed": "Could not download the audio. Check the link and try again."
    }
  }
} as const;

type ErrorCode = keyof typeof COPY.es.errors;
type Phase = YoutubeProgress["stage"] | "trimming" | "releasing";

function errorCode(error: unknown, fallback: ErrorCode): ErrorCode {
  const code = (error as { code?: string } | null)?.code;
  return code && Object.hasOwn(COPY.es.errors, code) ? code as ErrorCode : fallback;
}

function timeLabel(ms: number): string {
  const seconds = Math.floor(ms / 1000) % 60;
  return `${Math.floor(ms / 60_000)}:${String(seconds).padStart(2, "0")}.${Math.floor(ms % 1000 / 100)}`;
}

function peakAt(track: YoutubeAudioTrack, time: number, step: number): number {
  if (time < 0 || time >= track.durationMs) return 0;
  const from = Math.floor(time / track.peakIntervalMs);
  const to = Math.min(track.peaks.length, Math.ceil((time + step) / track.peakIntervalMs));
  let peak = 0;
  for (let index = from; index < to; index++) {
    peak = Math.max(peak, track.peaks[index] ?? 0);
  }
  return Math.max(5, peak / 255 * 92);
}

export function YoutubeAudioPicker({ locale, disabled, onOpen, onUseClip }: ExtraAudioSourceProps) {
  const copy = COPY[locale];
  const dialog = useRef<HTMLDialogElement>(null);
  const player = useRef<HTMLAudioElement>(null);
  const playhead = useRef<HTMLDivElement>(null);
  const animationFrame = useRef(0);
  const session = useRef<string | null>(null);
  const applied = useRef<string | null>(null);
  const drag = useRef<{ pointerId: number; x: number; start: number } | null>(null);
  const [url, setUrl] = useState("");
  const [track, setTrack] = useState<YoutubeAudioTrack | null>(null);
  const [length, setLength] = useState(0);
  const [startMs, setStartMs] = useState(0);
  const [phase, setPhase] = useState<Phase | null>(null);
  const [percent, setPercent] = useState<number>();
  const [error, setError] = useState<ErrorCode | null>(null);
  const [playing, setPlaying] = useState(false);
  const maxLength = track ? Math.min(track.durationMs, LIMITS.MAX_AUDIO_TRIM_MS) : 0;
  const endMs = startMs + length;
  const visibleMs = 3 * length;

  const stopPreview = useCallback(() => {
    cancelAnimationFrame(animationFrame.current);
    player.current?.pause();
    if (playhead.current) playhead.current.hidden = true;
    setPlaying(false);
  }, []);

  useEffect(() => {
    const listener = youtubeAudio.onProgress((progress) => {
      if (progress.id !== session.current) return;
      setPhase(progress.stage);
      setPercent(progress.percent);
    });
    return () => {
      void listener.then((handle) => handle.remove(), () => undefined);
      cancelAnimationFrame(animationFrame.current);
      player.current?.pause();
      const id = session.current;
      session.current = null;
      if (id) void youtubeAudio.release(id).catch(() => undefined);
    };
  }, []);

  async function discardSource() {
    const id = session.current;
    session.current = null;
    applied.current = null;
    stopPreview();
    setTrack(null);
    setError(null);
    if (!id) return;
    setPhase("releasing");
    try {
      await youtubeAudio.release(id);
    } finally {
      setPhase(null);
    }
  }

  function dismiss() {
    if (phase === "trimming" || phase === "releasing") return;
    stopPreview();
    dialog.current?.close();
    setError(null);
    if (session.current !== applied.current) void discardSource().catch(() => undefined);
  }

  async function load() {
    if (!url.trim() || phase || session.current) return;
    const id = crypto.randomUUID();
    session.current = id;
    setError(null);
    setPhase("checking");
    setPercent(undefined);
    try {
      const audio = await youtubeAudio.load(url, id);
      if (session.current !== id) return;
      setTrack(audio);
      setStartMs(0);
      setLength(Math.min(audio.durationMs, LIMITS.MAX_AUDIO_TRIM_MS));
    } catch (failure) {
      if (session.current !== id) return;
      session.current = null;
      setError(errorCode(failure, "download-failed"));
    } finally {
      if (session.current === id || session.current === null) {
        setPhase((current) => current === "releasing" ? current : null);
      }
    }
  }

  function setStart(value: number, nextLength = length) {
    if (!track) return;
    stopPreview();
    const limit = track.durationMs - nextLength;
    setStartMs(Math.max(0, Math.min(limit, Math.round(value))));
  }

  async function togglePreview() {
    const media = player.current;
    if (!media || !track) return;
    if (!media.paused) {
      stopPreview();
      return;
    }
    const from = startMs / 1000;
    const to = endMs / 1000;
    setError(null);
    try {
      media.currentTime = from;
      await media.play();
      setPlaying(true);
      const follow = () => {
        if (media.paused || media.currentTime >= to) {
          stopPreview();
        } else {
          if (playhead.current) {
            playhead.current.hidden = false;
            const progress = Math.max(0, (media.currentTime - from) / (to - from));
            playhead.current.style.left = `${(1 + progress) * 100 / 3}%`;
          }
          animationFrame.current = requestAnimationFrame(follow);
        }
      };
      animationFrame.current = requestAnimationFrame(follow);
    } catch (failure) {
      if (media === player.current && dialog.current?.open && (failure as DOMException).name !== "AbortError") {
        setError("preview");
      }
    }
  }

  async function useClip() {
    if (!track || phase || disabled) return;
    stopPreview();
    setError(null);
    setPhase("trimming");
    try {
      const { id, title } = track;
      const bytes = await youtubeAudio.trim(id, startMs, endMs);
      const used = await onUseClip({
        bytes,
        name: `${title.slice(0, 230)}.wav`,
        release: () => youtubeAudio.release(id)
      });
      if (used) {
        applied.current = id;
        dialog.current?.close();
      } else {
        setError("trim");
      }
    } catch (failure) {
      setError(errorCode(failure, "trim"));
    } finally {
      setPhase(null);
    }
  }

  const windowStart = startMs - length;
  const waveBars = 66;
  return (
    <div className="stik-youtube-entry">
      <button type="button" className="stik-pill-btn" disabled={disabled || phase === "releasing"}
        onClick={() => {
          onOpen();
          dialog.current?.showModal();
        }}>
        {track && applied.current === track.id ? copy.adjust : copy.open}
      </button>
      <dialog className="stik-youtube-dialog" ref={dialog} aria-labelledby="stik-youtube-heading"
        onCancel={(event) => { event.preventDefault(); dismiss(); }}>
        <header className="stik-youtube-header">
          <h2 id="stik-youtube-heading">{copy.heading}</h2>
          <button type="button" className="stik-pill-btn" disabled={phase === "trimming" || phase === "releasing"}
            onClick={dismiss}>{phase ? copy.cancel : copy.close}</button>
        </header>
        {track ? (
          <>
            <div className="stik-youtube-track">
              <strong>{track.title}</strong>
              <button type="button" className="stik-pill-btn" disabled={!!phase}
                onClick={() => void discardSource().catch(() => setError("download-failed"))}>{copy.change}</button>
            </div>
            <p className="stik-youtube-hint">{copy.hint}</p>
            <div className="stik-youtube-wave" aria-hidden="true"
              onPointerDown={(event) => {
                if (phase || event.button !== 0) return;
                event.currentTarget.setPointerCapture(event.pointerId);
                drag.current = { pointerId: event.pointerId, x: event.clientX, start: startMs };
              }}
              onPointerMove={(event) => {
                const current = drag.current;
                if (!current || current.pointerId !== event.pointerId) return;
                const width = event.currentTarget.clientWidth;
                if (width) setStart(current.start - (event.clientX - current.x) * visibleMs / width);
              }}
              onLostPointerCapture={() => { drag.current = null; }}>
              <div className="stik-youtube-window" />
              {Array.from({ length: waveBars }, (_, index) => {
                const step = visibleMs / waveBars;
                const time = windowStart + index * step;
                return <span key={index} className={time >= startMs && time < endMs ? "in-range" : ""}
                  style={{ height: `${peakAt(track, time, step)}%` }} />;
              })}
              <div className="stik-youtube-playhead" ref={playhead} hidden />
            </div>
            <div className="stik-youtube-times"><span>{timeLabel(startMs)}</span><span>{timeLabel(endMs)}</span></div>
            <input type="range" className="stik-youtube-overview" aria-label={copy.range}
              aria-valuetext={timeLabel(startMs)} disabled={!!phase || track.durationMs === length}
              min={0} max={track.durationMs - length} step="any" value={startMs}
              onChange={(event) => setStart(Number(event.target.value))} />
            <div className="stik-youtube-times"><span>0:00</span><span>{timeLabel(track.durationMs)}</span></div>
            <AudioDurationControl label={copy.duration} durationMs={length} maxMs={maxLength} disabled={!!phase}
              onChange={(ms) => {
                setLength(ms);
                setStart(startMs, ms);
              }} />
            <div className="stik-youtube-actions">
              <button type="button" className="stik-pill-btn" disabled={!!phase}
                onClick={togglePreview}>{playing ? copy.pause : copy.preview}</button>
              <button type="button" className="stik-pill-btn stik-pill-accent" disabled={!!phase || disabled}
                onClick={useClip}>{copy.use}</button>
            </div>
            <audio ref={player} src={track.url} preload="metadata" onEnded={stopPreview} />
          </>
        ) : (
          <form className="stik-youtube-form" onSubmit={(event) => {
            event.preventDefault();
            void load();
          }}>
            <label htmlFor="stik-youtube-url">{copy.url}</label>
            <input id="stik-youtube-url" type="url" inputMode="url" autoComplete="off" autoCapitalize="none"
              placeholder="https://youtu.be/…" value={url} disabled={!!phase} maxLength={2048}
              onChange={(event) => setUrl(event.target.value)} />
            <small>{copy.sourceLimit}</small>
            <button className="stik-pill-btn stik-pill-accent" disabled={!!phase || !url.trim()}>{copy.load}</button>
          </form>
        )}
        {phase && <div className="stik-youtube-progress" role="status">
          <span className="stik-export-spinner" aria-hidden="true" />
          {copy[phase]} {phase === "downloading" && percent !== undefined ? `${percent}%` : ""}
        </div>}
        {error && <p className="stik-toast error" role="alert">{copy.errors[error]}</p>}
      </dialog>
    </div>
  );
}
