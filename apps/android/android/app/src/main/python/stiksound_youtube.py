"""Download one bounded YouTube audio stream into a private Android session."""

import json
import tempfile
import time
from pathlib import Path

import yt_dlp
from yt_dlp.utils import DownloadError

MAX_DURATION_SECONDS = 15 * 60
MAX_BYTES = 25 * 1024 * 1024
DOWNLOAD_TIMEOUT_SECONDS = 180


class ImportFailure(Exception):
    pass


class QuietLogger:
    def debug(self, message):
        pass

    def warning(self, message):
        pass

    def error(self, message):
        pass


def download_audio(url, directory, quickjs, listener):
    root = Path(directory)
    deadline = time.monotonic() + DOWNLOAD_TIMEOUT_SECONDS
    last_percent = -1

    def check_current():
        if listener.isCancelled():
            raise ImportFailure("cancelled")
        if time.monotonic() >= deadline:
            raise ImportFailure("network")

    def on_progress(progress):
        nonlocal last_percent
        check_current()
        downloaded = progress.get("downloaded_bytes") or 0
        if downloaded > MAX_BYTES:
            raise ImportFailure("too-large")
        total = progress.get("total_bytes") or progress.get("total_bytes_estimate")
        percent = min(100, round(downloaded * 100 / total)) if total else -1
        if percent >= 0 and percent != last_percent:
            last_percent = percent
            listener.onProgress("downloading", percent)

    options = {
        "allowed_extractors": ["Youtube"],
        "noplaylist": True,
        "format": "bestaudio[ext=m4a][protocol=https]/bestaudio[ext=webm][protocol=https]",
        "js_runtimes": {"quickjs": {"path": quickjs}},
        "remote_components": [],
        "cachedir": False,
        "max_filesize": MAX_BYTES,
        "socket_timeout": 12,
        "retries": 1,
        "fragment_retries": 1,
        "outtmpl": str(root / "source.%(ext)s"),
        "quiet": True,
        "noprogress": True,
        "logger": QuietLogger(),
        "progress_hooks": [on_progress],
    }
    try:
        check_current()
        # The QuickJS provider needs a script on disk. Keep it with the session it belongs to.
        previous_tempdir = tempfile.tempdir
        tempfile.tempdir = directory
        try:
            return _download(url, root, options, listener, check_current)
        finally:
            tempfile.tempdir = previous_tempdir
    except ImportFailure as error:
        return json.dumps({"error": str(error)})
    except (DownloadError, OSError) as error:
        if listener.isCancelled():
            return json.dumps({"error": "cancelled"})
        message = str(error).lower()
        if any(marker in message for marker in (
            "unavailable", "private video", "sign in", "not available", "members-only", "removed", "age-restricted"
        )):
            code = "unavailable"
        elif "requested format" in message or "no video formats" in message:
            code = "no-audio"
        elif any(marker in message for marker in ("timed out", "connection", "network", "name resolution", "dns")):
            code = "network"
        else:
            code = "download-failed"
        return json.dumps({"error": code})


def _download(url, root, options, listener, check_current):
    with yt_dlp.YoutubeDL(options) as downloader:
        info = downloader.extract_info(url, download=False)
        check_current()
        if not info or info.get("live_status") in {"is_live", "is_upcoming", "post_live"}:
            raise ImportFailure("unavailable")
        if info.get("availability") not in {None, "public", "unlisted"}:
            raise ImportFailure("unavailable")
        duration = info.get("duration")
        if not isinstance(duration, (int, float)) or not 0.1 <= duration <= MAX_DURATION_SECONDS:
            raise ImportFailure("duration" if isinstance(duration, (int, float)) else "unavailable")
        if info.get("acodec") in {None, "none"} or info.get("vcodec") != "none":
            raise ImportFailure("no-audio")
        if (info.get("filesize") or 0) > MAX_BYTES:
            raise ImportFailure("too-large")

        listener.onProgress("downloading", -1)
        # Continue with the validated metadata and selected format without re-extracting the URL.
        downloader.process_ie_result(info, download=True)
        check_current()
        source = root / f"source.{info['ext']}"
        if not source.is_file() or source.stat().st_size == 0:
            raise ImportFailure("download-failed")
        if source.stat().st_size > MAX_BYTES:
            raise ImportFailure("too-large")
        return json.dumps({
            "file": source.name,
            "title": (info.get("title") or "YouTube")[:255],
            "durationMs": round(duration * 1000),
        })
