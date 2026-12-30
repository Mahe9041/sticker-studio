package io.github.mahe9041.stickerstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class SiteTest {
    @Test
    public void onlyOurOrigin() {
        assertTrue(Site.ours("https", Site.HOST, -1));
        assertFalse(Site.ours("http", Site.HOST, -1));
        assertFalse(Site.ours("https", Site.HOST, 8443));
        assertFalse(Site.ours("https", "evil." + Site.HOST, -1));
        assertTrue(Site.ours(Site.HOME + "#1.te"));
        assertFalse(Site.ours("https://" + Site.HOST + ".evil.example/"));
        assertFalse(Site.ours("https://" + Site.HOST + "@evil.example/"));
        assertFalse(Site.ours("data:text/html,x"));
        assertFalse(Site.ours(null));
    }

    @Test
    public void pathsStayInsideTheSite() {
        assertEquals("www/index.html", Site.asset("/"));
        assertEquals("www/mp/1-2-p1/face_detection/a.binarypb", Site.asset("/mp/1-2-p1/face_detection/a.binarypb"));
        for (String p : new String[] {"/../x", "/a/../../x", "/a//b", "/.x", "/a\\b", "/a%2e", "x", "/sw.js", "/a/", "/a\u0000"}) assertNull(p, Site.asset(p));
    }

    @Test
    public void types() {
        assertEquals("application/wasm", Site.mime("a/b.wasm"));
        assertEquals("text/javascript", Site.mime("a/b.js"));
        assertEquals("application/octet-stream", Site.mime("a/b.tflite"));
        assertEquals("application/octet-stream", Site.mime("LICENSE"));
        assertNull(Site.charset("application/wasm"));
        assertEquals("utf-8", Site.charset("text/html"));
    }

    @Test
    public void saveNames() {
        assertEquals("sticker-1-late.webp", Site.saveName("sticker-1-late.webp"));
        assertEquals("etc-x.png", Site.saveName("../../etc/x.PNG"));
        assertEquals("sticker.zip", Site.saveName("...zip"));
        assertEquals("a-b-c.mp4", Site.saveName("a:b\u0000/c.mp4"));
        assertEquals("\u0C2E\u0C3E\u0C2E.png", Site.saveName("\u0C2E\u0C3E\u0C2E.png"));
        for (String bad : new String[] {null, "", "x", "x.apk", "x.png.html", "x."}) assertNull(bad, Site.saveName(bad));
        assertTrue(Site.saveName("y".repeat(500) + ".png").length() <= 64);
    }

    @Test
    public void whatsAppsAddresses() {
        assertEquals(Route.Kind.ALL_PACKS, Route.of(Arrays.asList("metadata")).kind);
        assertEquals("a", Route.of(Arrays.asList("metadata", "a")).id);
        assertEquals(Route.Kind.STICKERS, Route.of(Arrays.asList("stickers", "a")).kind);
        assertEquals("01.webp", Route.of(Arrays.asList("stickers_asset", "a", "01.webp")).file);
        for (String p : new String[] {"", "stickers", "stickers_asset/a", "metadata/a/b", "stickers_asset/a/b/c", "x"}) {
            assertEquals(p, Route.Kind.UNKNOWN, Route.of(Arrays.asList(p.split("/"))).kind);
        }
    }
}
