import React, { useEffect, useRef, useState } from "react";
import { registerPlugin } from "@capacitor/core";
import type { ExportArtifact, LocaleCode } from "@stiksound/core";
import { toBase64 } from "./android-media";

type LinkState = { state: "unlinked" | "linked" } | { state: "pending"; code?: string };

const whatsapp = registerPlugin<{
  getLinkStatus(): Promise<LinkState>;
  beginLink(input: { phone: string }): Promise<LinkState>;
  cancelLink(): Promise<void>;
  copyLinkCode(input: { code: string }): Promise<void>;
  unlink(): Promise<LinkState>;
  sendToSelf(input: { video: string; durationMs: number }): Promise<{ state: "accepted" | "delivered" }>;
  openWhatsApp(): Promise<void>;
}>("StikSoundWhatsApp");

const COPY = {
  es: {
    heading: "Enviar a WhatsApp",
    close: "Cerrar",
    phone: "Tu número con prefijo internacional",
    beforeLink: "Puedes dejar WhatsApp en la pantalla que pide el código antes de generarlo.",
    link: "Generar código",
    code: "Código de vinculación",
    copyCode: "Copiar código",
    copied: "Código copiado",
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
      "link-interrupted": "La conexión se interrumpió antes de confirmar la vinculación. Genera un código nuevo.",
      "copy-failed": "No se pudo copiar el código.",
      "not-linked": "La sesión ya no está vinculada. Vincula tu cuenta de nuevo.",
      "not-installed": "WhatsApp no está instalado en este teléfono.",
      "network": "No se pudo conectar con WhatsApp. Comprueba tu conexión.",
      "encode-failed": "No se pudo preparar el sticker con sonido.",
      "upload-failed": "No se pudieron subir los archivos del sticker.",
      "send-failed": "WhatsApp no confirmó el envío. Revisa tu chat antes de reintentar.",
      "internal": "No se pudo completar la operación de WhatsApp.",
      "busy": "Hay una vinculación en curso."
    }
  },
  en: {
    heading: "Send to WhatsApp",
    close: "Close",
    phone: "Your phone number with country code",
    beforeLink: "You can open the code-entry screen in WhatsApp before generating a code.",
    link: "Generate code",
    code: "Linking code",
    copyCode: "Copy code",
    copied: "Code copied",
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
      "link-interrupted": "The connection closed before linking was confirmed. Generate a new code.",
      "copy-failed": "Couldn't copy the code.",
      "not-linked": "This device is no longer linked. Link your account again.",
      "not-installed": "WhatsApp isn't installed on this phone.",
      "network": "Couldn't connect to WhatsApp. Check your connection.",
      "encode-failed": "Couldn't prepare the sound sticker.",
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
  artifact: ExportArtifact;
  locale: LocaleCode;
  disabled: boolean;
}) {
  const copy = COPY[locale];
  const dialog = useRef<HTMLDialogElement>(null);
  const [state, setState] = useState<LinkState["state"]>("unlinked");
  const [phone, setPhone] = useState("");
  const [code, setCode] = useState("");
  const [copied, setCopied] = useState(false);
  const [busy, setBusy] = useState<"connecting" | "sending" | null>(null);
  const [error, setError] = useState<ErrorCode | null>(null);
  const [delivery, setDelivery] = useState<"accepted" | "delivered" | null>(null);
  const durationMs = artifact.durationMs;

  useEffect(() => {
    if (state !== "pending") return;
    let stopped = false;
    let checking = false;
    let timer: number;
    async function check() {
      if (stopped || checking || document.hidden) return;
      window.clearTimeout(timer);
      checking = true;
      try {
        const result = await whatsapp.getLinkStatus();
        if (stopped) return;
        if (result.state === "pending") {
          if (result.code) setCode(result.code);
          if (!document.hidden) timer = window.setTimeout(check, 1200);
        } else {
          setCode("");
          setState(result.state);
        }
      } catch (failure) {
        if (stopped) return;
        setCode("");
        setState("unlinked");
        setError(failureCode(failure));
      } finally {
        checking = false;
      }
    }
    document.addEventListener("visibilitychange", check);
    void check();
    return () => {
      stopped = true;
      window.clearTimeout(timer);
      document.removeEventListener("visibilitychange", check);
    };
  }, [state]);

  async function loadStatus() {
    dialog.current?.showModal();
    setError(null);
    setBusy("connecting");
    try {
      const status = await whatsapp.getLinkStatus();
      setState(status.state);
      setCode(status.state === "pending" ? status.code ?? "" : "");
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
    setCopied(false);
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

  async function copyCode() {
    setError(null);
    try {
      await whatsapp.copyLinkCode({ code });
      setCopied(true);
    } catch (failure) {
      setError(failureCode(failure));
    }
  }

  async function unlink() {
    setError(null);
    setBusy("connecting");
    try {
      const result = await whatsapp.unlink();
      setDelivery(null);
      setState(result.state);
    } catch (failure) {
      setError(failureCode(failure));
    } finally {
      setBusy(null);
    }
  }

  async function send() {
    if (busy || delivery || state !== "linked" || durationMs === undefined) return;
    setError(null);
    setBusy("sending");
    try {
      const video = await toBase64(new Blob([artifact.bytes.slice().buffer], { type: artifact.mimeType }));
      const result = await whatsapp.sendToSelf({ video, durationMs });
      setDelivery(result.state);
    } catch (failure) {
      const reason = failureCode(failure);
      if (reason === "not-linked") setState("unlinked");
      setError(reason);
    } finally {
      setBusy(null);
    }
  }

  const open = () => whatsapp.openWhatsApp().catch((failure) => setError(failureCode(failure)));
  if (artifact.mimeType !== "video/mp4" || durationMs === undefined) return null;
  return (
    <>
      <button type="button" className="stik-pill-btn" data-testid="whatsapp-send-btn"
        disabled={disabled || !!busy} onClick={loadStatus}>{copy.heading}</button>
      <dialog className="stik-youtube-dialog" ref={dialog} aria-labelledby="stik-whatsapp-heading"
        onCancel={(event) => { event.preventDefault(); void close(); }}>
        <header className="stik-youtube-header">
          <h2 id="stik-whatsapp-heading">{copy.heading}</h2>
          <button type="button" className="stik-pill-btn" disabled={!!busy} onClick={close}>{copy.close}</button>
        </header>
        {state === "unlinked" && (
          <form className="stik-youtube-form" onSubmit={(event) => { event.preventDefault(); void startLink(); }}>
            <small>{copy.beforeLink}</small>
            <label htmlFor="stik-whatsapp-phone">{copy.phone}</label>
            <input id="stik-whatsapp-phone" type="tel" inputMode="tel" autoComplete="tel"
              value={phone} required maxLength={24} disabled={!!busy}
              onChange={(event) => setPhone(event.target.value)} />
            <div className="stik-youtube-actions">
              <button type="button" className="stik-pill-btn" disabled={!!busy} onClick={open}>{copy.open}</button>
              <button type="submit" className="stik-pill-btn stik-pill-accent" disabled={!!busy}>{copy.link}</button>
            </div>
          </form>
        )}
        {state === "pending" && (
          <>
            <p>{copy.howTo}</p>
            {code && <output className="stik-whatsapp-code" aria-label={copy.code}>{code}</output>}
            <div className="stik-youtube-actions">
              {code && <button type="button" className="stik-pill-btn" onClick={copyCode}>{copied ? copy.copied : copy.copyCode}</button>}
              <button type="button" className="stik-pill-btn stik-pill-accent" onClick={open}>{copy.open}</button>
            </div>
          </>
        )}
        {state === "linked" && (
          <>
            <p role={delivery ? "status" : undefined}>{delivery ? copy[delivery] : copy.sendHint}</p>
            <div className="stik-youtube-actions">
              <button type="button" className="stik-pill-btn" disabled={!!busy} onClick={unlink}>{copy.unlink}</button>
              {delivery || busy === "sending"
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
        {error && <p className="stik-toast error" role="alert">{copy.errors[error]}</p>}
      </dialog>
    </>
  );
}
