package app.stiksound.android;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public final class YoutubeLinkTest {
    private static final String VIDEO_ID = "BaW_jenozKc";
    private static final String CANONICAL = "https://www.youtube.com/watch?v=" + VIDEO_ID;

    @Test
    public void canonicalizesWatchShortsAndSharedLinks() {
        assertEquals(CANONICAL, YoutubeLink.canonicalize("https://m.youtube.com/watch?feature=share&v=" + VIDEO_ID));
        assertEquals(CANONICAL, YoutubeLink.canonicalize("https://youtube.com/shorts/" + VIDEO_ID + "?si=example"));
        assertEquals(CANONICAL, YoutubeLink.canonicalize("https://youtu.be/" + VIDEO_ID + "?t=7"));
    }

    @Test
    public void rejectsLinksThatDoNotIdentifyOneVideoOnYouTube() {
        assertThrows(IllegalArgumentException.class, () -> YoutubeLink.canonicalize("https://youtube.com.example.com/watch?v=" + VIDEO_ID));
        assertThrows(IllegalArgumentException.class, () -> YoutubeLink.canonicalize("https://other@youtube.com/watch?v=" + VIDEO_ID));
        assertThrows(IllegalArgumentException.class, () -> YoutubeLink.canonicalize("https://youtube.com/playlist?list=PL123"));
        assertThrows(IllegalArgumentException.class, () -> YoutubeLink.canonicalize(CANONICAL + "&v=" + VIDEO_ID));
    }
}
