package app.stiksound.android;

import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.util.Base64;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@CapacitorPlugin(name = "StikSoundWhatsApp")
public final class StikSoundWhatsAppPlugin extends Plugin {
    private static final int MAX_MP4_BASE64 = 28_000_000;
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.ExecutorService pairMonitor = Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
    private static final AtomicReference<Exchange> pairing = new AtomicReference<>();
    private static final AtomicReference<JSObject> pairingResult = new AtomicReference<>();

    private static final java.util.concurrent.atomic.AtomicBoolean pairingStarting = new java.util.concurrent.atomic.AtomicBoolean();
    private static final Object pairingLock = new Object();

    static void abortPairing() {
        synchronized (pairingLock) {
            Exchange active = pairing.getAndSet(null);
            if (active != null) active.stop();
            pairingResult.set(new JSObject().put("error", "link-failed"));
        }
    }

    private void stopPairingService() {
        getContext().getApplicationContext().stopService(new Intent(getContext(), WhatsAppPairingService.class));
    }

    @PluginMethod
    public void getLinkStatus(PluginCall call) {
        worker.execute(() -> {
            if (pairingStarting.get() || pairing.get() != null) {
                call.resolve(new JSObject().put("state", "pending"));
                return;
            }
            JSObject result = pairingResult.getAndSet(null);
            if (result == null) run(call, "status");
            else respond(call, result);
        });
    }

    @PluginMethod
    public void beginLink(PluginCall call) {
        String phone = call.getString("phone", "");
        if (!phone.matches("[1-9][0-9]{6,14}")) {
            reject(call, "invalid-phone");
            return;
        }
        if (pairing.get() != null || !pairingStarting.compareAndSet(false, true)) {
            reject(call, "busy");
            return;
        }
        try {
            getContext().startForegroundService(new Intent(getContext(), WhatsAppPairingService.class));
        } catch (Exception error) {
            pairingStarting.set(false);
            reject(call, "link-failed");
            return;
        }
        worker.execute(() -> {
            pairingResult.set(null);
            Exchange exchange = null;
            try {
                exchange = start(request("pair").put("phone", phone), 165);
                JSObject result = exchange.read();
                if (!"pending".equals(result.getString("state"))) {
                    respond(call, result);
                    exchange.close();
                    return;
                }
                final Exchange active = exchange;
                pairing.set(active);
                pairMonitor.execute(() -> monitor(active));
                call.resolve(result);
            } catch (Exception error) {
                if (exchange != null) exchange.close();
                reject(call, "link-failed");
            } finally {
                pairingStarting.set(false);
                if (pairing.get() == null) stopPairingService();
            }
        });
    }

    private void monitor(Exchange active) {
        JSObject result;
        try (active) {
            result = active.read();
        } catch (Exception error) {
            result = new JSObject().put("error", "link-failed");
        }
        final JSObject outcome = result;
        synchronized (pairingLock) {
            if (pairing.get() == active) {
                pairingResult.set(outcome);
                pairing.set(null);
                stopPairingService();
            }
        }
    }

    @PluginMethod
    public void cancelLink(PluginCall call) {
        worker.execute(() -> {
            Exchange active = pairing.getAndSet(null);
            pairingResult.set(null);
            if (active != null) active.stop();
            stopPairingService();
            call.resolve();
        });
    }

    @PluginMethod
    public void unlink(PluginCall call) {
        worker.execute(() -> run(call, "unlink"));
    }

    @PluginMethod
    public void openWhatsApp(PluginCall call) {
        var packages = getContext().getPackageManager();
        Intent intent = packages.getLaunchIntentForPackage("com.whatsapp");
        if (intent == null) intent = packages.getLaunchIntentForPackage("com.whatsapp.w4b");
        if (intent == null) {
            reject(call, "not-installed");
            return;
        }
        getContext().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        call.resolve();
    }

    @PluginMethod
    public void sendToSelf(PluginCall call) {
        String video = call.getString("video", "");
        Integer duration = call.getInt("durationMs");
        if (video.isEmpty() || video.length() > MAX_MP4_BASE64 || duration == null ||
                duration < 100 || duration > 10_000) {
            reject(call, "encode-failed");
            return;
        }
        worker.execute(() -> {
            File folder = null;
            String stage = "session";
            try {
                if (pairingStarting.get() || pairing.get() != null) { reject(call, "busy"); return; }
                try (Exchange check = start(request("status"), 65)) {
                    JSObject status = check.read();
                    if (!"linked".equals(status.getString("state"))) {
                        String reason = status.getString("error");
                        reject(call, reason == null ? "not-linked" : reason);
                        return;
                    }
                }
                stage = "video";
                folder = Files.createTempDirectory(getContext().getCacheDir().toPath(), "stiksound-send-").toFile();
                File mp4 = new File(folder, "clip.mp4");
                File image = new File(folder, "frame.webp");
                File audio = new File(folder, "clip.ogg");
                Files.write(mp4.toPath(), Base64.decode(video, Base64.DEFAULT));
                stage = "frame";
                prepareFrame(mp4, image);
                stage = "audio";
                prepareAudio(mp4, audio, duration);
                stage = "send";
                try (Exchange exchange = start(request("send").put("durationMs", duration)
                        .put("image", image.getAbsolutePath()).put("audio", audio.getAbsolutePath()), 105)) {
                    respond(call, exchange.read());
                }
            } catch (Exception error) {
                android.util.Log.w("StikSoundWhatsApp", "Failed stage: " + stage + " (" + error.getClass().getSimpleName() + ")");
                reject(call, "session".equals(stage) ? "network" : "send".equals(stage) ? "send-failed" : "encode-" + stage);
            } finally {
                if (folder != null) {
                    new File(folder, "clip.mp4").delete();
                    new File(folder, "frame.webp").delete();
                    new File(folder, "clip.ogg").delete();
                    folder.delete();
                }
            }
        });
    }

    private static void prepareFrame(File source, File target) throws IOException {
        try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
            retriever.setDataSource(source.getAbsolutePath());
            Bitmap frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) throw new IOException("Could not read video frame");
            try (var output = new FileOutputStream(target)) {
                Bitmap.CompressFormat format = Build.VERSION.SDK_INT >= 30
                    ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
                Bitmap square = frame.getWidth() == 512 && frame.getHeight() == 512 ? frame : Bitmap.createScaledBitmap(frame, 512, 512, true);
                try {
                    if (!square.compress(format, 82, output)) {
                    throw new IOException("Could not encode square WebP");
                    }
                } finally {
                    if (square != frame) square.recycle();
                }
            } finally {
                frame.recycle();
            }
        }
    }

    private void prepareAudio(File source, File target, int duration) throws Exception {
        Process process = new ProcessBuilder(tool("libstiksound_ffmpeg.so"), "-nostdin", "-loglevel", "quiet",
            "-i", source.getAbsolutePath(), "-map", "0:a:0", "-vn", "-ac", "1", "-ar", "48000",
            "-t", String.format(Locale.ROOT, "%.3f", duration / 1000.0), "-strict", "experimental",
            "-c:a", "opus", "-b:a", "32000", "-f", "ogg", "-y", target.getAbsolutePath()).redirectError(new File("/dev/null")).redirectOutput(new File("/dev/null")).start();
        try {
            if (!process.waitFor(20, TimeUnit.SECONDS) || process.exitValue() != 0 || target.length() <= 36) {
                throw new IOException("Could not encode Opus");
            }
        } finally {
            process.destroyForcibly();
        }
    }

    private void run(PluginCall call, String operation) {
        try (Exchange exchange = start(request(operation), 65)) {
            respond(call, exchange.read());
        } catch (Exception error) {
            reject(call, "network");
        }
    }

    private JSONObject request(String operation) throws Exception {
        File directory = new File(getContext().getNoBackupFilesDir(), "stiksound-whatsapp");
        return new JSONObject().put("operation", operation).put("directory", directory.getAbsolutePath());
    }

    private String tool(String name) {
        return new File(getContext().getApplicationInfo().nativeLibraryDir, name).getAbsolutePath();
    }

    private Exchange start(JSONObject input, int timeout) throws IOException {
        Process process = new ProcessBuilder(tool("libstiksound_whatsapp.so"))
            .redirectError(new File("/dev/null")).start();
        try {
            try (var request = process.getOutputStream()) {
                request.write(input.toString().getBytes(StandardCharsets.UTF_8));
            }
            return new Exchange(process, watchdog.schedule((Runnable) process::destroyForcibly, timeout, TimeUnit.SECONDS));
        } catch (Exception error) {
            process.destroyForcibly();
            throw error;
        }
    }

    private static void respond(PluginCall call, JSObject result) {
        String error = result.getString("error");
        if (error == null) call.resolve(result);
        else reject(call, error);
    }

    private static void reject(PluginCall call, String code) {
        call.reject("WhatsApp operation failed.", code);
    }

    @Override
    protected void handleOnDestroy() {
        // Pairing is process-scoped and must survive Activity recreation.
        worker.shutdown();
    }

    private static final class Exchange implements AutoCloseable {
        private final Process process;
        private final ScheduledFuture<?> timeout;
        private final BufferedReader reader;

        private Exchange(Process process, ScheduledFuture<?> timeout) {
            this.process = process;
            this.timeout = timeout;
            this.reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        }

        private JSObject read() throws Exception {
            String line = reader.readLine();
            if (line == null) throw new IOException("No WhatsApp client response");
            return new JSObject(line);
        }

        private void stop() {
            process.destroyForcibly();
        }

        @Override
        public void close() {
            timeout.cancel(false);
            if (process.isAlive()) process.destroy();
            try {
                reader.close();
            } catch (IOException ignored) {
                // The child process is already closing its pipes.
            }
        }
    }
}
