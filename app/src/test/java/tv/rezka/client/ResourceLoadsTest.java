package tv.rezka.client;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public class ResourceLoadsTest {
    private final List<String> log = new ArrayList<>();
    private long now;
    private final ResourceLoads loads = new ResourceLoads(() -> now, log::add);

    @Test public void describesTypeAndHostWithoutTheAddress() {
        assertEquals("плейлист · media.invalid",
                ResourceLoads.describe("https://media.invalid/secret/token.mp4:hls:manifest.m3u8?key=1", "файл"));
        assertEquals("сегмент видео · media.invalid", ResourceLoads.describe("https://media.invalid/1.TS", "файл"));
        assertEquals("запрос данных · site.invalid",
                ResourceLoads.describe("https://site.invalid/ajax/", ResourceLoads.initiator("fetch")));
        assertEquals("файл", ResourceLoads.describe("https://site.invalid/a b|c", "файл"));
    }

    private void start(Object key, String label) { loads.started(key, label, now); }

    private void end(Object key, String label, long since, long bytes) {
        loads.finished(key, label, since, now - since, bytes);
    }

    @Test public void listsWaitingRequestsBeforeResults() {
        start("a", "скрипт");
        start("b", "плейлист");
        now = 1500;
        end("a", "скрипт", 0, 2048);
        assertEquals("Загружено: 1 · ожидают: 1 · ошибок: 0\n→ плейлист · 1,5 с\n✓ скрипт · 1500 мс · 2 КБ", loads.text());
        assertEquals(Arrays.asList("→ скрипт", "→ плейлист", "✓ скрипт · 1500 мс · 2 КБ"), log);
    }

    @Test public void keepsFailureWhenThePageReportsItsTime() {
        start("a", "плейлист");
        now = 90;
        loads.failed("a", "плейлист", "HTTP 403");
        end("a", "плейлист", 0, 0);
        assertEquals("Загружено: 0 · ожидают: 0 · ошибок: 1\n✕ плейлист · HTTP 403", loads.text());
        start("a", "плейлист");
        now = 170;
        end("a", "плейлист", 90, 0);
        assertTrue(loads.text().contains("✓ плейлист · 80 мс"));
    }

    @Test public void matchesResultsToRequestsForTheSameFile() {
        start("a", "видеофайл");
        now = 1000;
        start("a", "видеофайл");
        now = 1200;
        // The first request ended before the second began, but its result came later.
        loads.finished("a", "видеофайл", 0, 300, 0);
        assertEquals("Загружено: 1 · ожидают: 1 · ошибок: 0\n→ видеофайл · 0,2 с\n✓ видеофайл · 300 мс", loads.text());
        // The same file from the browser's memory doesn't end the request either.
        loads.finished("a", "видеофайл", 500, 0, 0);
        assertTrue(loads.text().contains("→ видеофайл · 0,2 с"));
    }

    @Test public void listsPlayerAndVideoRequestsFirst() {
        start("video", "видеофайл · a");
        for (int i = 0; i < 10; i++) start("file" + i, "файл " + i);
        start(1L, "плейлист · b");
        assertTrue(loads.text().contains("\n→ плейлист · b · 0,0 с\n→ видеофайл · a · 0,0 с\n→ файл 9 · 0,0 с\n→ файл 8 ·"));
    }

    @Test public void removesResultsBeforeWaitingRequests() {
        start("stuck", "плейлист");
        for (int i = 0; i < 1000; i++) {
            start("file" + i, "файл");
            end("file" + i, "файл", now, 0);
        }
        assertTrue(loads.text().startsWith("Загружено: 1000 · ожидают: 1 · ошибок: 0\n→ плейлист"));
    }

    @Test public void closingThePlayerKeepsPageRequests() {
        start("a", "скрипт");
        start(1L, "плейлист");
        loads.dropOwnPlayer();
        assertEquals("Загружено: 0 · ожидают: 1 · ошибок: 0\n→ скрипт · 0,0 с", loads.text());
    }

    @Test public void ignoresResultsOfRequestsMadeBeforeClearing() {
        start("a", "файл");
        now = 500;
        int generation = loads.generation();
        loads.clear(now);
        assertNotEquals(generation, loads.generation());
        now = 700;
        end("a", "файл", 0, 0);
        loads.started("b", "файл", 499);
        assertEquals("Загружено: 0 · ожидают: 0 · ошибок: 0", loads.text());
        end("c", "файл", 600, 0);
        assertTrue(loads.text().startsWith("Загружено: 1 "));
    }

    @Test public void staysBounded() {
        for (int i = 0; i < 1000; i++) start("" + i, "файл");
        assertTrue(loads.text().startsWith("Загружено: 0 · ожидают: 200 · "));
        assertEquals(5, loads.text().split("\n").length);
    }
}
