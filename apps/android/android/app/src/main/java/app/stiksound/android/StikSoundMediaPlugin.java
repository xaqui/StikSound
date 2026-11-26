package app.stiksound.android;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;

import androidx.annotation.OptIn;
import androidx.activity.result.ActivityResult;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.UUID;

@OptIn(markerClass = UnstableApi.class)
@CapacitorPlugin(name = "StikSoundMedia")
public final class StikSoundMediaPlugin extends Plugin {
    private static final int MAX_INPUT_BYTES = 2 * 1024 * 1024;
    private static final int MAX_MP4_BYTES = 16 * 1024 * 1024;
    private static final String MP4_MIME = "video/mp4";
    private static final String GALLERY_PATH = Environment.DIRECTORY_MOVIES + "/StikSound/";
    private VideoExport activeExport;
    private Uri savedVideo;
    private boolean closed;

    @PluginMethod
    public void encodeMp4(PluginCall call) {
        int durationMs = call.getInt("durationMs", 0);
        if (durationMs < 100 || durationMs > 10_000) {
            call.reject("Expected a clip of 100 to 10000 ms.");
            return;
        }
        final VideoExport export;
        try {
            byte[] image = decode(call.getString("image"), MAX_INPUT_BYTES);
            byte[] audio = decode(call.getString("audio"), MAX_INPUT_BYTES);
            export = new VideoExport(Files.createTempDirectory(getContext().getCacheDir().toPath(), "stiksound-").toFile());
            try {
                Files.write(export.image.toPath(), image);
                Files.write(export.audio.toPath(), audio);
            } catch (IOException error) {
                export.clean();
                throw error;
            }
        } catch (Exception error) {
            call.reject("Could not prepare the video.", error);
            return;
        }
        getBridge().executeOnMainThread(() -> startExport(call, export, durationMs));
    }

    private void startExport(PluginCall call, VideoExport export, int durationMs) {
        if (closed || activeExport != null) {
            execute(export::clean);
            call.reject("Another export is in progress.");
            return;
        }
        activeExport = export;
        try {
            EditedMediaItem image = new EditedMediaItem.Builder(
                new MediaItem.Builder().setUri(Uri.fromFile(export.image)).setImageDurationMs(durationMs).build()
            ).setFrameRate(30).build();
            EditedMediaItem audio = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(export.audio))).build();
            Composition composition = new Composition.Builder(
                EditedMediaItemSequence.withVideoFrom(Collections.singletonList(image)),
                EditedMediaItemSequence.withAudioFrom(Collections.singletonList(audio))
            ).build();

            export.transformer = new Transformer.Builder(getContext())
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(new Transformer.Listener() {
                    @Override
                    public void onCompleted(Composition composition, ExportResult result) {
                        activeExport = null;
                        execute(() -> finishExport(call, export));
                    }

                    @Override
                    public void onError(Composition composition, ExportResult result, ExportException error) {
                        activeExport = null;
                        execute(export::clean);
                        call.reject("Could not encode the MP4.", error);
                    }
                })
                .build();
            export.transformer.start(composition, export.output.getAbsolutePath());
        } catch (RuntimeException error) {
            activeExport = null;
            execute(export::clean);
            call.reject("Could not start the video encoder.", error);
        }
    }

    private void finishExport(PluginCall call, VideoExport export) {
        try {
            if (export.output.length() == 0 || export.output.length() > MAX_MP4_BYTES) {
                throw new IOException("Unexpected MP4 size.");
            }
            int durationMs = inspectMp4(export.output);
            byte[] video = Files.readAllBytes(export.output.toPath());
            requireMp4Header(video);
            JSObject result = new JSObject();
            result.put("video", Base64.encodeToString(video, Base64.NO_WRAP));
            result.put("durationMs", durationMs);
            call.resolve(result);
        } catch (Exception error) {
            call.reject("Could not verify the MP4.", error);
        } finally {
            export.clean();
        }
    }

    @PluginMethod
    public void saveVideo(PluginCall call) {
        Uri uri = null;
        var resolver = getContext().getContentResolver();
        try {
            byte[] video = readVideo(call);
            String name = newVideoName();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Video.Media.MIME_TYPE, MP4_MIME);
            values.put(MediaStore.Video.Media.RELATIVE_PATH, GALLERY_PATH);
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
            uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
            if (uri == null) throw new IOException("Could not create the gallery entry.");
            writeVideo(uri, video);
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (resolver.update(uri, ready, null, null) != 1) throw new IOException("Could not publish the video.");
            resolveSavedVideo(call, uri, name);
        } catch (Exception error) {
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (RuntimeException cleanupError) {
                    error.addSuppressed(cleanupError);
                }
            }
            call.reject("Could not save the video to the gallery.", error);
        }
    }

    @PluginMethod
    public void stageVideoForPicker(PluginCall call) {
        String token = UUID.randomUUID().toString();
        File staged = stagedVideo(token);
        try {
            Files.write(staged.toPath(), readVideo(call));
            JSObject response = new JSObject();
            response.put("token", token);
            call.resolve(response);
        } catch (Exception error) {
            staged.delete();
            call.reject("Could not prepare the video for saving.", error);
        }
    }

    @PluginMethod
    public void saveVideoAs(PluginCall call) {
        File staged = stagedVideo(call.getString("token"));
        if (staged == null || !staged.isFile()) {
            call.reject("The video is no longer available.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(MP4_MIME)
            .putExtra(Intent.EXTRA_TITLE, newVideoName());
        getBridge().executeOnMainThread(() -> {
            try {
                // Capacitor saves this call's options as activity state. The token keeps MP4 bytes out of that state.
                startActivityForResult(call, intent, "onVideoLocationSelected");
            } catch (RuntimeException error) {
                execute(staged::delete);
                call.reject("Could not open the save dialog.", error);
            }
        });
    }

    @ActivityCallback
    private void onVideoLocationSelected(PluginCall call, ActivityResult result) {
        if (call == null) return;
        File staged = stagedVideo(call.getString("token"));
        if (result.getResultCode() != Activity.RESULT_OK) {
            if (staged != null) execute(staged::delete);
            JSObject response = new JSObject();
            response.put("cancelled", true);
            call.resolve(response);
            return;
        }
        Intent data = result.getData();
        Uri uri = data == null ? null : data.getData();
        if (uri == null) {
            if (staged != null) execute(staged::delete);
            call.reject("No save destination was returned.");
            return;
        }

        execute(() -> {
            try {
                if (staged == null || !staged.isFile()) throw new IOException("The staged video is missing.");
                try (OutputStream stream = openVideoOutput(uri)) {
                    Files.copy(staged.toPath(), stream);
                }
                resolveSavedVideo(call, uri, documentName(uri));
            } catch (Exception error) {
                try {
                    DocumentsContract.deleteDocument(getContext().getContentResolver(), uri);
                } catch (Exception cleanupError) {
                    error.addSuppressed(cleanupError);
                }
                call.reject("Could not write the video to the chosen location.", error);
            } finally {
                if (staged != null) staged.delete();
            }
        });
    }

    private File stagedVideo(String token) {
        if (token == null) return null;
        try {
            return new File(getContext().getCacheDir(), "picker-video-" + UUID.fromString(token) + ".mp4");
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    private static String newVideoName() {
        return "StikSound-" + UUID.randomUUID().toString().substring(0, 8) + ".mp4";
    }

    private static byte[] readVideo(PluginCall call) throws IOException {
        byte[] video = decode(call.getString("video"), MAX_MP4_BYTES);
        requireMp4Header(video);
        return video;
    }

    private void writeVideo(Uri uri, byte[] video) throws IOException {
        try (OutputStream stream = openVideoOutput(uri)) {
            stream.write(video);
        }
    }

    private OutputStream openVideoOutput(Uri uri) throws IOException {
        OutputStream stream = getContext().getContentResolver().openOutputStream(uri, "w");
        if (stream == null) throw new IOException("Could not open the selected file.");
        return stream;
    }

    private String documentName(Uri uri) {
        try (var cursor = getContext().getContentResolver().query(
            uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(0);
            }
        } catch (RuntimeException ignored) {
            // Some providers only support access to the contents of the new file.
        }
        return null;
    }

    private void resolveSavedVideo(PluginCall call, Uri uri, String name) {
        savedVideo = uri;
        JSObject result = new JSObject();
        result.put("name", name);
        call.resolve(result);
    }

    @PluginMethod
    public void openSavedVideo(PluginCall call) {
        if (savedVideo == null) {
            call.reject("Save a video first.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(savedVideo, MP4_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            getActivity().startActivity(intent);
            call.resolve();
        } catch (RuntimeException error) {
            call.reject("Could not open the saved video.", error);
        }
    }

    @Override
    protected void handleOnDestroy() {
        closed = true;
        if (activeExport != null) {
            VideoExport export = activeExport;
            activeExport = null;
            export.transformer.cancel();
            export.clean();
        }
    }

    private static int inspectMp4(File file) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            boolean hasVideo = false;
            boolean hasAudio = false;
            for (int index = 0; index < extractor.getTrackCount(); index++) {
                MediaFormat format = extractor.getTrackFormat(index);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (MimeTypes.VIDEO_H264.equals(mime)) {
                    hasVideo = format.getInteger(MediaFormat.KEY_WIDTH) == 512
                        && format.getInteger(MediaFormat.KEY_HEIGHT) == 512;
                }
                if (MimeTypes.AUDIO_AAC.equals(mime)) {
                    extractor.selectTrack(index);
                    hasAudio = extractor.getSampleSize() > 0;
                    extractor.unselectTrack(index);
                }
            }
            if (!hasVideo || !hasAudio) throw new IOException("Expected 512 px H.264 video and AAC audio.");
        } finally {
            extractor.release();
        }
        try (MediaMetadataRetriever metadata = new MediaMetadataRetriever()) {
            metadata.setDataSource(file.getAbsolutePath());
            return Integer.parseInt(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        }
    }

    private static byte[] decode(String input, int maxBytes) throws IOException {
        if (input == null || input.length() > 4 * ((maxBytes + 2) / 3)) {
            throw new IOException("Missing or oversized media.");
        }
        byte[] bytes = Base64.decode(input, Base64.NO_WRAP);
        if (bytes.length == 0 || bytes.length > maxBytes) throw new IOException("Invalid media length.");
        return bytes;
    }

    private static void requireMp4Header(byte[] bytes) throws IOException {
        if (bytes.length < 16 || bytes[4] != 'f' || bytes[5] != 't' || bytes[6] != 'y' || bytes[7] != 'p') {
            throw new IOException("Expected an MP4 container.");
        }
    }

    private static final class VideoExport {
        final File directory;
        final File image;
        final File audio;
        final File output;
        Transformer transformer;

        VideoExport(File directory) {
            this.directory = directory;
            image = new File(directory, "image.png");
            audio = new File(directory, "audio.wav");
            output = new File(directory, "output.mp4");
        }

        void clean() {
            image.delete();
            audio.delete();
            output.delete();
            directory.delete();
        }
    }
}
