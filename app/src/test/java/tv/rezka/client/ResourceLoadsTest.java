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

    @Test public void listsWaitingRequestsBeforeResults() {
        loads.started("a", "скрипт");
        loads.started("b", "плейлист");
        now = 1500;
        loads.finished("a", "скрипт", 120, 2048);
        assertEquals("Загружено: 1 · ожидают: 1 · ошибок: 0\n→ плейлист · 1,5 с\n✓ скрипт · 120 мс · 2 КБ", loads.text());
        assertEquals(Arrays.asList("→ скрипт", "→ плейлист", "✓ скрипт · 120 мс · 2 КБ"), log);
    }

    @Test public void keepsFailureWhenThePageReportsItsTime() {
        loads.started("a", "плейлист");
        loads.failed("a", "плейлист", "HTTP 403");
        loads.finished("a", "плейлист", 90, 0);
        assertEquals("Загружено: 0 · ожидают: 0 · ошибок: 1\n✕ плейлист · HTTP 403", loads.text());
        loads.started("a", "плейлист");
        loads.finished("a", "плейлист", 80, 0);
        assertTrue(loads.text().contains("✓ плейлист · 80 мс"));
    }

    @Test public void staysBounded() {
        for (int i = 0; i < 1000; i++) loads.started(i, "файл");
        assertTrue(loads.text().startsWith("Загружено: 0 · ожидают: 200 · "));
        assertEquals(5, loads.text().split("\n").length);
        loads.clear();
        assertEquals("Загружено: 0 · ожидают: 0 · ошибок: 0", loads.text());
    }
}
