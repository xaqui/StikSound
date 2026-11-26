package app.stiksound.android;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.PersistableBundle;
import android.util.Base64;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@CapacitorPlugin(name = "StikSoundWhatsApp")
public final class StikSoundWhatsAppPlugin extends Plugin {
    private static final int MAX_MP4_BASE64 = 28_000_000;
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();

    @PluginMethod
    public void getLinkStatus(PluginCall call) {
        worker.execute(() -> {
            JSObject result = WhatsAppPairingService.status();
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
        try {
            if (!WhatsAppPairingService.begin(getContext().getApplicationContext(), phone, result -> respond(call, result))) {
                reject(call, "busy");
            }
        } catch (RuntimeException error) {
            reject(call, "link-interrupted");
        }
    }

    @PluginMethod
    public void cancelLink(PluginCall call) {
        WhatsAppPairingService.cancel();
        call.resolve();
    }

    @PluginMethod
    public void copyLinkCode(PluginCall call) {
        String code = call.getString("code", "").replace("-", "");
        if (!code.matches("[A-Z0-9]{8}")) {
            reject(call, "link-failed");
            return;
        }
        var clipboard = getContext().getSystemService(ClipboardManager.class);
        if (clipboard == null) {
            reject(call, "copy-failed");
            return;
        }
        ClipData clip = ClipData.newPlainText("StikSound", code);
        if (Build.VERSION.SDK_INT >= 33) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        call.resolve();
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
            try {
                folder = Files.createTempDirectory(getContext().getCacheDir().toPath(), "stiksound-send-").toFile();
                File mp4 = new File(folder, "clip.mp4");
                File image = new File(folder, "frame.webp");
                File audio = new File(folder, "clip.ogg");
                Files.write(mp4.toPath(), Base64.decode(video, Base64.DEFAULT));
                prepareFrame(mp4, image);
                prepareAudio(mp4, audio, duration);
                var request = WhatsAppClientProcess.request(getContext(), "send").put("durationMs", duration)
                    .put("image", image.getAbsolutePath()).put("audio", audio.getAbsolutePath());
                try (var exchange = WhatsAppClientProcess.start(getContext(), watchdog, request, 105)) {
                    respond(call, exchange.read());
                }
            } catch (Exception error) {
                reject(call, "encode-failed");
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
                if (frame.getWidth() != 512 || frame.getHeight() != 512 || !frame.compress(format, 82, output)) {
                    throw new IOException("Could not encode square WebP");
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
            "-c:a", "opus", "-b:a", "32000", "-f", "ogg", "-y", target.getAbsolutePath()).start();
        try {
            if (!process.waitFor(20, TimeUnit.SECONDS) || process.exitValue() != 0 || target.length() <= 36) {
                throw new IOException("Could not encode Opus");
            }
        } finally {
            process.destroyForcibly();
        }
    }

    private void run(PluginCall call, String operation) {
        try (var exchange = WhatsAppClientProcess.start(getContext(), watchdog,
                WhatsAppClientProcess.request(getContext(), operation), 65)) {
            respond(call, exchange.read());
        } catch (Exception error) {
            reject(call, "network");
        }
    }

    private String tool(String name) {
        return new File(getContext().getApplicationInfo().nativeLibraryDir, name).getAbsolutePath();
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
        worker.shutdown();
        watchdog.shutdown();
    }
}
