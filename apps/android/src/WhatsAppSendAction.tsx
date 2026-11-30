import React, { useEffect, useId, useRef, useState } from "react";
import { registerPlugin } from "@capacitor/core";
import type { ExportArtifact, LocaleCode } from "@stiksound/core";
import { toBase64 } from "./android-media";

type LinkState = { state: "unlinked" | "linked" } | { state: "pending"; code?: string };

const whatsapp = registerPlugin<{
  getLinkStatus(): Promise<LinkState>;
  beginLink(input: { phone: string }): Promise<LinkState>;
  cancelLink(): Promise<void>;
  unlink(): Promise<LinkState>;
  sendToSelf(input: { video: string; durationMs: number }): Promise<{ state: "accepted" | "delivered" }>;
  openWhatsApp(): Promise<void>;
}>("StikSoundWhatsApp");

const COPY = {
  es: {
    heading: "Enviar a WhatsApp",
    account: "Vincular WhatsApp",
    linked: "WhatsApp vinculado",
    linkedHint: "Tu sesión está guardada. Puedes enviar stickers cuando quieras.",
    close: "Cerrar",
    phone: "Tu número con prefijo internacional",
    link: "Generar código",
    code: "Código de vinculación",
    howTo: "En WhatsApp ve a Dispositivos vinculados → Vincular dispositivo → Vincular con número de teléfono e introduce este código.",
    waiting: "Esperando confirmación en WhatsApp…",
    loading: "Conectando…",
    sending: "Enviando el sticker y esperando confirmación…",
    sendHint: "El sticker se enviará a tu propio chat.",
    send: "Enviar a mi chat",
    unlink: "Desvincular",
    open: "Abrir WhatsApp",
    delivered: "Tu teléfono confirmó la entrega. Abre tu chat para escuchar el sticker.",
    accepted: "WhatsApp aceptó el mensaje. La entrega queda pendiente de confirmación.",
    errors: {
      "invalid-phone": "Introduce tu número completo con el prefijo del país.",
      "link-failed": "No se pudo vincular. Genera un código nuevo e inténtalo de nuevo.",
      "expired": "El código caducó. Genera uno nuevo.",
      "not-linked": "La sesión ya no está vinculada. Vincula tu cuenta de nuevo.",
      "not-installed": "WhatsApp no está instalado en este teléfono.",
      "network": "No se pudo conectar con WhatsApp. Comprueba tu conexión.",
      "encode-failed": "No se pudo preparar el sticker con sonido.",
      "encode-video": "No se pudo leer el MP4 generado.",
      "encode-frame": "No se pudo extraer la imagen WebP del MP4.",
      "encode-audio": "No se pudo convertir el audio del MP4 a Opus.",
      "upload-failed": "No se pudieron subir los archivos del sticker.",
      "send-failed": "WhatsApp no confirmó el envío. Revisa tu chat antes de reintentar.",
      "internal": "No se pudo completar la operación de WhatsApp.",
      "busy": "Hay una vinculación en curso."
    }
  },
  en: {
    heading: "Send to WhatsApp",
    account: "Link WhatsApp",
    linked: "WhatsApp linked",
    linkedHint: "Your session is saved. You can send stickers whenever you want.",
    close: "Close",
    phone: "Your phone number with country code",
    link: "Generate code",
    code: "Linking code",
    howTo: "In WhatsApp, go to Linked devices → Link a device → Link with phone number, then enter this code.",
    waiting: "Waiting for confirmation in WhatsApp…",
    loading: "Connecting…",
    sending: "Sending your sticker and waiting for confirmation…",
    sendHint: "The sticker will be sent to your own chat.",
    send: "Send to my chat",
    unlink: "Unlink",
    open: "Open WhatsApp",
    delivered: "Your phone confirmed delivery. Open your chat to play the sticker.",
    accepted: "WhatsApp accepted the message. Delivery is awaiting confirmation.",
    errors: {
      "invalid-phone": "Enter your full phone number with its country code.",
      "link-failed": "Couldn't link your account. Generate a new code and try again.",
      "expired": "The code expired. Generate a new one.",
      "not-linked": "This device is no longer linked. Link your account again.",
      "not-installed": "WhatsApp isn't installed on this phone.",
      "network": "Couldn't connect to WhatsApp. Check your connection.",
      "encode-failed": "Couldn't prepare the sound sticker.",
      "encode-video": "Could not read the generated MP4.",
      "encode-frame": "Could not extract the WebP image from the MP4.",
      "encode-audio": "Could not convert MP4 audio to Opus.",
      "upload-failed": "Couldn't upload the sticker files.",
      "send-failed": "WhatsApp didn't confirm the send. Check your chat before retrying.",
      "internal": "Couldn't complete the WhatsApp operation.",
      "busy": "Linking is already in progress."
    }
  }
} as const;

type ErrorCode = keyof typeof COPY.es.errors;

function failureCode(error: unknown): ErrorCode {
  const code = (error as { code?: string } | null)?.code;
  return code && Object.hasOwn(COPY.es.errors, code) ? code as ErrorCode : "internal";
}

export function WhatsAppSendAction({ artifact, locale, disabled }: {
  artifact?: ExportArtifact;
  locale: LocaleCode;
  disabled: boolean;
}) {
  const copy = COPY[locale];
  const dialog = useRef<HTMLDialogElement>(null);
  const [state, setState] = useState<LinkState["state"]>("unlinked");
  const [phone, setPhone] = useState("");
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState<"connecting" | "sending" | null>(null);
  const [error, setError] = useState<ErrorCode | null>(null);
  const [delivery, setDelivery] = useState<"accepted" | "delivered" | null>(null);
  const durationMs = artifact?.durationMs;
  const id = useId();
  const heading = artifact ? copy.heading : copy.account;

  useEffect(() => {
    if (artifact) return;
    let active = true;
    const refresh = () => {
      if (dialog.current?.open || document.visibilityState === "hidden") return;
      void whatsapp.getLinkStatus().then(result => { if (active && !dialog.current?.open) setState(result.state); }).catch(() => {});
    };
    refresh();
    document.addEventListener("visibilitychange", refresh);
    window.addEventListener("stiksound-whatsapp-status", refresh);
    return () => { active = false; document.removeEventListener("visibilitychange", refresh); window.removeEventListener("stiksound-whatsapp-status", refresh); };
  }, [artifact]);

  useEffect(() => {
    if (state !== "pending") return;
    let stopped = false;
    let timer: number;
    async function check() {
      try {
        const result = await whatsapp.getLinkStatus();
        if (stopped) return;
        if (result.state === "pending") {
          timer = window.setTimeout(check, 1200);
        } else {
          setCode("");
          setState(result.state);
          window.dispatchEvent(new Event("stiksound-whatsapp-status"));
        }
      } catch (failure) {
        if (stopped) return;
        setCode("");
        setState("unlinked");
        setError(failureCode(failure));
      }
    }
    timer = window.setTimeout(check, 1200);
    return () => {
      stopped = true;
      window.clearTimeout(timer);
    };
  }, [state]);

  async function loadStatus() {
    dialog.current?.showModal();
    setError(null);
    setBusy("connecting");
    try {
      const status = await whatsapp.getLinkStatus();
      setState(status.state);
    } catch (failure) {
      setError(failureCode(failure));
    } finally {
      setBusy(null);
    }
  }

  async function close() {
    if (busy) return;
    dialog.current?.close();
    if (state === "pending") {
      setState("unlinked");
      setCode("");
      setBusy("connecting");
      try {
        await whatsapp.cancelLink();
      } catch (failure) {
        setError(failureCode(failure));
      } finally {
        setBusy(null);
      }
    }
  }

  async function startLink() {
    const normalized = phone.trim().replace(/^\+/, "").replace(/[\s().-]/g, "");
    if (!/^[1-9][0-9]{6,14}$/.test(normalized)) {
      setError("invalid-phone");
      return;
    }
    setError(null);
    setBusy("connecting");
    try {
      const result = await whatsapp.beginLink({ phone: normalized });
      setState(result.state);
      if (result.state === "pending") setCode(result.code ?? "");
      setPhone("");
    } catch (failure) {
      setError(failureCode(failure));
    } finally {
      setBusy(null);
    }
  }

  async function unlink() {
    setError(null);
    setBusy("connecting");
    try {
      const result = await whatsapp.unlink();
      setDelivery(null);
      setState(result.state);
      window.dispatchEvent(new Event("stiksound-whatsapp-status"));
    } catch (failure) {
      setError(failureCode(failure));
    } finally {
      setBusy(null);
    }
  }

  async function send() {
    if (!artifact || busy || delivery || state !== "linked" || durationMs === undefined) return;
    setError(null);
    setBusy("sending");
    try {
      const video = await toBase64(new Blob([artifact.bytes.slice().buffer], { type: artifact.mimeType }));
      const result = await whatsapp.sendToSelf({ video, durationMs });
      setDelivery(result.state);
    } catch (failure) {
      const reason = failureCode(failure);
      if (reason === "not-linked" || reason === "network") setState("unlinked");
      setError(reason);
    } finally {
      setBusy(null);
    }
  }

  const open = () => whatsapp.openWhatsApp().catch((failure) => setError(failureCode(failure)));
  if (artifact && (artifact.mimeType !== "video/mp4" || durationMs === undefined)) return null;
  return (
    <>
      <button type="button" className="stik-pill-btn" data-testid={artifact ? "whatsapp-send-btn" : "whatsapp-link-btn"}
        disabled={disabled || !!busy} onClick={loadStatus}>{!artifact && state === "linked" ? copy.linked : heading}</button>
      <dialog className="stik-youtube-dialog" ref={dialog} aria-labelledby={`${id}-heading`}
        onCancel={(event) => { event.preventDefault(); void close(); }}>
        <header className="stik-youtube-header">
          <h2 id={`${id}-heading`}>{heading}</h2>
          <button type="button" className="stik-pill-btn" disabled={!!busy} onClick={close}>{copy.close}</button>
        </header>
        {state === "unlinked" && (
          <form className="stik-youtube-form" onSubmit={(event) => { event.preventDefault(); void startLink(); }}>
            <label htmlFor={`${id}-phone`}>{copy.phone}</label>
            <input id={`${id}-phone`} type="tel" inputMode="tel" autoComplete="tel"
              value={phone} required maxLength={24} disabled={!!busy}
              onChange={(event) => setPhone(event.target.value)} />
            <button type="submit" className="stik-pill-btn stik-pill-accent" disabled={!!busy}>{copy.link}</button>
          </form>
        )}
        {state === "pending" && (
          <>
            <p>{copy.howTo}</p>
            {code && <output className="stik-whatsapp-code" aria-label={copy.code}>{code}</output>}
            <div className="stik-youtube-actions">
              <button type="button" className="stik-pill-btn stik-pill-accent" onClick={open}>{copy.open}</button>
            </div>
          </>
        )}
        {state === "linked" && (
          <>
            <p role={delivery ? "status" : undefined}>{delivery ? copy[delivery] : artifact ? copy.sendHint : copy.linkedHint}</p>
            <div className="stik-youtube-actions">
              <button type="button" className="stik-pill-btn" disabled={!!busy} onClick={unlink}>{copy.unlink}</button>
              {!artifact || delivery || busy === "sending"
                ? <button type="button" className="stik-pill-btn stik-pill-accent" onClick={open}>{copy.open}</button>
                : <button type="button" className="stik-pill-btn stik-pill-accent" disabled={!!busy} onClick={send}>{copy.send}</button>}
            </div>
          </>
        )}
        {(busy || state === "pending") && (
          <div className="stik-youtube-progress" role="status">
            <span className="stik-export-spinner" aria-hidden="true" />
            {busy === "sending" ? copy.sending : busy ? copy.loading : copy.waiting}
          </div>
        )}
        {error && <><p className="stik-toast error" role="alert">{copy.errors[error]}</p><button type="button" className="stik-pill-btn" onClick={() => { void navigator.clipboard.writeText(`StikSound WhatsApp: ${error}; state=${state}`).catch(() => {}); }}>{locale === "es" ? "Copiar diagnóstico" : "Copy diagnostics"}</button></>}
      </dialog>
    </>
  );
}
