package app.stiksound.android;

import android.content.ContentValues;
import android.content.Intent;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import androidx.annotation.OptIn;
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
            byte[] video = decode(call.getString("video"), MAX_MP4_BYTES);
            requireMp4Header(video);
            String name = "StikSound-" + UUID.randomUUID().toString().substring(0, 8) + ".mp4";
            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            values.put(MediaStore.Video.Media.RELATIVE_PATH, GALLERY_PATH);
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
            uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
            if (uri == null) throw new IOException("Could not create the gallery entry.");
            try (OutputStream stream = resolver.openOutputStream(uri)) {
                if (stream == null) throw new IOException("Could not open the gallery entry.");
                stream.write(video);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (resolver.update(uri, ready, null, null) != 1) throw new IOException("Could not publish the video.");
            savedVideo = uri;
            JSObject result = new JSObject();
            result.put("name", name);
            call.resolve(result);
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
    public void openSavedVideo(PluginCall call) {
        if (savedVideo == null) {
            call.reject("Save a video first.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(savedVideo, "video/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            getActivity().startActivity(intent);
            call.resolve();
        } catch (RuntimeException error) {
            call.reject("Could not open the gallery video.", error);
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
