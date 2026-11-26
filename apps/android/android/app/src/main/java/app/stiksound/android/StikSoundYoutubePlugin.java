package app.stiksound.android;

import android.net.Uri;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Keep;

import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@CapacitorPlugin(name = "StikSoundYoutube")
public final class StikSoundYoutubePlugin extends Plugin {
    private static final String TAG = "StikSoundYoutube";
    private static final int MAX_DURATION_MS = 900_000;
    private static final int WAVEFORM_RATE = 8000;
    private static final int WAVEFORM_INTERVAL_MS = 50;
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
    private final AtomicReference<Session> active = new AtomicReference<>();

    @Override
    public void load() {
        worker.execute(() -> deleteTree(cacheRoot()));
    }

    @PluginMethod
    public void importAudio(PluginCall call) {
        final String url;
        String id = call.getString("id");
        try {
            url = YoutubeLink.canonicalize(call.getString("url"));
            if (id == null || !UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException error) {
            call.reject("Invalid YouTube link.", "invalid-link");
            return;
        }

        Session session = new Session(id, url, new File(cacheRoot(), id));
        if (!active.compareAndSet(null, session)) {
            call.reject("An audio source is already open.", "busy");
            return;
        }
        worker.execute(() -> download(call, session));
    }

    private void download(PluginCall call, Session session) {
        String failure = "download-failed";
        try {
            session.checkActive();
            File quickjs = tool("libstiksound_qjs.so");
            session.emit("checking", -1);
            Files.createDirectories(session.directory.toPath());
            if (!Python.isStarted()) Python.start(new AndroidPlatform(getContext().getApplicationContext()));
            String response = Python.getInstance().getModule("stiksound_youtube").callAttr(
                "download_audio", session.url, session.directory.getAbsolutePath(), quickjs.getAbsolutePath(), session
            ).toString();
            session.checkActive();
            JSONObject result = new JSONObject(response);
            if (result.has("error")) throw new YoutubeFailure(result.getString("error"));
            String name = result.getString("file");
            int durationMs = result.getInt("durationMs");
            if (!name.matches("source\\.(m4a|webm|mp4|ogg|opus)") || durationMs < 100 || durationMs > MAX_DURATION_MS) {
                throw new YoutubeFailure("no-audio");
            }
            File file = new File(session.directory, name);
            if (!file.isFile()) throw new YoutubeFailure("no-audio");
            session.emit("waveform", -1);
            JSObject audio = waveform(session, file, durationMs);
            session.checkActive();
            session.audio = file;
            session.durationMs = audio.getInt("durationMs");
            audio.put("title", result.getString("title"));
            audio.put("id", session.id);
            audio.put("url", Uri.fromFile(file).toString());
            call.resolve(audio);
            return;
        } catch (YoutubeFailure error) {
            failure = error.getMessage();
        } catch (Exception error) {
            // Report the class without putting any URL or media payload in Android logs.
            Log.w(TAG, "YouTube import failed (" + error.getClass().getSimpleName() + ")");
        }
        active.compareAndSet(session, null);
        deleteTree(session.directory);
        call.reject("Could not import audio from YouTube.", session.cancelled.get() ? "cancelled" : failure);
    }

    @PluginMethod
    public void trimAudio(PluginCall call) {
        Session session = active.get();
        if (session == null || !session.id.equals(call.getString("id"))) {
            call.reject("The audio source is no longer available.", "unavailable");
            return;
        }
        int start = call.getInt("startMs", -1);
        int end = call.getInt("endMs", -1);
        worker.execute(() -> {
            File clip = new File(session.directory, "selection.wav");
            try {
                session.checkActive();
                if (session.audio == null || start < 0 || end > session.durationMs || end - start < 100 || end - start > 10_000) {
                    throw new YoutubeFailure("trim");
                }
                var args = new ArrayList<>(Arrays.asList("-ss", seconds(start), "-i", session.audio.getAbsolutePath(),
                    "-t", seconds(end - start), "-map", "0:a:0", "-vn", "-ac", "1", "-ar", "48000",
                    "-c:a", "pcm_s16le", "-f", "wav", "-y", clip.getAbsolutePath()));
                try (RunningTool ffmpeg = startFfmpeg(session, args)) {
                    ffmpeg.awaitSuccess();
                }
                session.checkActive();
                if (clip.length() <= 44 || clip.length() > 1_000_000) throw new YoutubeFailure("trim");
                JSObject response = new JSObject();
                response.put("wav", Base64.encodeToString(Files.readAllBytes(clip.toPath()), Base64.NO_WRAP));
                // The export uses this short fragment in memory. No standalone WAV remains on disk.
                Files.delete(clip.toPath());
                call.resolve(response);
            } catch (Exception error) {
                call.reject("Could not trim the selected audio.", session.cancelled.get() ? "cancelled" : "trim");
            } finally {
                clip.delete();
            }
        });
    }

    @PluginMethod
    public void releaseAudio(PluginCall call) {
        Session session = active.get();
        if (session == null || !session.id.equals(call.getString("id"))) {
            call.resolve();
            return;
        }
        session.cancel();
        worker.execute(() -> {
            deleteTree(session.directory);
            active.compareAndSet(session, null);
            call.resolve();
        });
    }

    private JSObject waveform(Session session, File file, int durationMs) throws Exception {
        // Fixed 50 ms intervals preserve the shape when zooming into a long track.
        final int interval = WAVEFORM_RATE * WAVEFORM_INTERVAL_MS / 1000;
        final int maxSamples = (MAX_DURATION_MS + 1000) * (WAVEFORM_RATE / 1000);
        byte[] peaks = new byte[maxSamples / interval + 1];
        int samples = 0;
        var args = new ArrayList<>(Arrays.asList("-i", file.getAbsolutePath(), "-map", "0:a:0", "-vn",
            "-ac", "1", "-ar", Integer.toString(WAVEFORM_RATE), "-c:a", "pcm_s16le", "-f", "s16le", "pipe:1"));
        try (RunningTool ffmpeg = startFfmpeg(session, args);
                var input = new DataInputStream(new BufferedInputStream(ffmpeg.process.getInputStream(), 32768))) {
            while (true) {
                short value;
                try {
                    value = Short.reverseBytes(input.readShort());
                } catch (EOFException end) {
                    break;
                }
                if (samples >= maxSamples) throw new YoutubeFailure("duration");
                int index = samples++ / interval;
                peaks[index] = (byte) Math.max(peaks[index] & 0xff, Math.min(255, Math.abs((int) value) / 128));
            }
            ffmpeg.awaitSuccess();
        }
        session.checkActive();
        int decodedMs = samples / (WAVEFORM_RATE / 1000);
        if (decodedMs < 100 || decodedMs + 1000 < durationMs) throw new YoutubeFailure("no-audio");
        int actualMs = Math.min(decodedMs, MAX_DURATION_MS);
        int intervals = (actualMs * (WAVEFORM_RATE / 1000) + interval - 1) / interval;
        JSObject result = new JSObject();
        result.put("durationMs", actualMs);
        result.put("peakIntervalMs", WAVEFORM_INTERVAL_MS);
        result.put("peaks", Base64.encodeToString(peaks, 0, intervals, Base64.NO_WRAP));
        return result;
    }

    private RunningTool startFfmpeg(Session session, ArrayList<String> args) throws Exception {
        session.checkActive();
        var command = new ArrayList<>(Arrays.asList(tool("libstiksound_ffmpeg.so").getAbsolutePath(),
            "-nostdin", "-hide_banner", "-loglevel", "quiet", "-threads", "2"));
        command.addAll(args);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        session.process.set(process);
        RunningTool running = new RunningTool(session, process);
        if (session.cancelled.get()) running.close();
        session.checkActive();
        return running;
    }

    private File tool(String name) throws YoutubeFailure {
        File binary = new File(getContext().getApplicationInfo().nativeLibraryDir, name);
        if (!binary.canExecute()) throw new YoutubeFailure("runtime");
        return binary;
    }

    private File cacheRoot() {
        return new File(getContext().getCacheDir(), "youtube-sources");
    }

    private static String seconds(int ms) {
        return String.format(Locale.ROOT, "%.3f", ms / 1000.0);
    }

    private static void deleteTree(File root) {
        if (!root.exists()) return;
        try (var entries = Files.walk(root.toPath())) {
            for (Path path : entries.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) {
                Files.deleteIfExists(path);
            }
        } catch (IOException error) {
            Log.w(TAG, "Could not clear temporary YouTube files");
        }
    }

    @Override
    protected void handleOnDestroy() {
        Session session = active.getAndSet(null);
        if (session != null) {
            session.cancel();
            worker.execute(() -> deleteTree(session.directory));
        }
        worker.shutdown();
        watchdog.shutdownNow();
    }

    @Keep
    public final class Session {
        private final String id;
        private final String url;
        private final File directory;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicReference<Process> process = new AtomicReference<>();
        private File audio;
        private int durationMs;

        private Session(String id, String url, File directory) {
            this.id = id;
            this.url = url;
            this.directory = directory;
        }

        @Keep
        public boolean isCancelled() {
            return cancelled.get();
        }

        @Keep
        public void onProgress(String stage, int percent) {
            emit(stage, percent);
        }

        private void emit(String stage, int percent) {
            if (cancelled.get()) return;
            JSObject event = new JSObject();
            event.put("id", id);
            event.put("stage", stage);
            if (percent >= 0) event.put("percent", percent);
            notifyListeners("youtubeProgress", event);
        }

        private void checkActive() throws YoutubeFailure {
            if (cancelled.get()) throw new YoutubeFailure("cancelled");
        }

        private void cancel() {
            cancelled.set(true);
            Process running = process.get();
            if (running != null) running.destroyForcibly();
        }
    }

    private final class RunningTool implements AutoCloseable {
        private final Session session;
        private final Process process;
        private final java.util.concurrent.ScheduledFuture<?> timeout;

        private RunningTool(Session session, Process process) {
            this.session = session;
            this.process = process;
            timeout = watchdog.schedule((Runnable) process::destroyForcibly, 45, TimeUnit.SECONDS);
        }

        private void awaitSuccess() throws Exception {
            int status = process.waitFor();
            session.checkActive();
            if (status != 0) throw new YoutubeFailure("no-audio");
        }

        @Override
        public void close() {
            timeout.cancel(false);
            if (process.isAlive()) process.destroyForcibly();
            session.process.compareAndSet(process, null);
        }
    }

    private static final class YoutubeFailure extends Exception {
        private YoutubeFailure(String code) {
            super(code);
        }
    }
}
