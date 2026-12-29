package tv.rezka.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class ProgressTest {
    private static final String TITLE = "/series/drama/77-sample-2024";

    @Test public void sharesAnEntryBetweenLinksToOneTitle() {
        assertEquals(TITLE, Progress.key("https://tv.example" + TITLE + ".html"));
        assertEquals(TITLE, Progress.key("https://mirror.example" + TITLE + "/8-track.html"));
        assertEquals(TITLE, Progress.key("https://tv.example" + TITLE + "/8-track/1-season/2-episode.html"));
        assertNotEquals(TITLE, Progress.key("https://tv.example/series/drama/78-sample-2024.html"));
        assertEquals("/test?a=1", Progress.key("https://tv.example/test?a=1"));
        assertEquals("", Progress.key("http://tv.example/test"));
    }

    @Test public void survivesRestart() {
        Progress saved = Progress.parse(new Progress("20///0", "2", "3/2", 754.5, 2700).json(1));
        assertEquals("20///0", saved.audio);
        assertEquals("2", saved.season);
        assertEquals("3/2", saved.episode);
        assertEquals(754500, saved.resumeAt());
        assertNull(Progress.parse(""));
        assertNull(Progress.parse("broken"));
    }

    @Test public void startsOverAfterTheCredits() {
        assertEquals(0, new Progress("", "", "", 7170, 7200).resumeAt());
        assertEquals(7000000, new Progress("", "", "", 7000, 7200).resumeAt());
        assertEquals(50000, new Progress("", "", "", 50, 60).resumeAt());
        assertEquals("unknown duration", 90000, new Progress("", "", "", 90, 0).resumeAt());
    }
}
