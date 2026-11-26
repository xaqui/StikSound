package app.stiksound.android;

import android.content.Context;

import com.getcapacitor.JSObject;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

final class WhatsAppClientProcess implements AutoCloseable {
    private final Process process;
    private final ScheduledFuture<?> timeout;
    private final BufferedReader reader;

    private WhatsAppClientProcess(Process process, ScheduledFuture<?> timeout) {
        this.process = process;
        this.timeout = timeout;
        reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    }

    static JSONObject request(Context context, String operation) throws JSONException {
        File directory = new File(context.getNoBackupFilesDir(), "stiksound-whatsapp");
        return new JSONObject().put("operation", operation).put("directory", directory.getAbsolutePath());
    }

    static WhatsAppClientProcess start(Context context, ScheduledExecutorService watchdog, JSONObject input,
            int timeout) throws IOException {
        File binary = new File(context.getApplicationInfo().nativeLibraryDir, "libstiksound_whatsapp.so");
        Process process = new ProcessBuilder(binary.getAbsolutePath()).redirectError(new File("/dev/null")).start();
        try {
            try (var request = process.getOutputStream()) {
                request.write(input.toString().getBytes(StandardCharsets.UTF_8));
            }
            return new WhatsAppClientProcess(process,
                watchdog.schedule((Runnable) process::destroyForcibly, timeout, TimeUnit.SECONDS));
        } catch (Exception error) {
            process.destroyForcibly();
            throw error;
        }
    }

    JSObject read() throws Exception {
        String line = reader.readLine();
        if (line == null) throw new IOException("No WhatsApp client response");
        return new JSObject(line);
    }

    void stop() {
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
