package io.github.mahe9041.stickerstudio;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Random;

public class PicturesTest {
    static byte[] file(String name) {
        try (InputStream in = PicturesTest.class.getResourceAsStream("/" + name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int n = in.read(part); n >= 0; n = in.read(part)) out.write(part, 0, n);
            return out.toByteArray();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static String refusal(byte[] b, boolean animated) {
        return assertThrows(PackException.class, () -> Pictures.checkSticker(b, animated, "Sticker 1")).getMessage();
    }

    /** A WebP that is valid but has a junk chunk at the end, to reach an exact size. */
    static byte[] padded(byte[] webp, int size) {
        byte[] b = Arrays.copyOf(webp, size);
        int extra = size - webp.length - 8;
        System.arraycopy(new byte[] {'J', 'U', 'N', 'K', (byte) extra, (byte) (extra >> 8), (byte) (extra >> 16), 0}, 0, b, webp.length, 8);
        int riff = size - 8;
        for (int i = 0; i < 4; i++) b[4 + i] = (byte) (riff >> 8 * i);
        return b;
    }

    @Test
    public void takesRealFiles() throws PackException {
        for (String f : new String[] {"still.webp", "lossless.webp", "plain.webp"}) Pictures.checkSticker(file(f), false, f);
        Pictures.checkSticker(file("moving.webp"), true, "moving");
        Pictures.checkTray(file("tray.png"));
    }

    @Test
    public void neverMixesStillAndMoving() {
        assertTrue(refusal(file("still.webp"), true).contains("does not move"));
        assertTrue(refusal(file("moving.webp"), false).contains("moves"));
    }

    @Test
    public void refusesWrongSizesAndTimes() {
        assertTrue(refusal(file("small.webp"), false).contains("500 by 500"));
        assertTrue(refusal(file("slow.webp"), true).contains("10 seconds"));
        assertThrows(PackException.class, () -> Pictures.checkTray(file("tray-small.png")));
        byte[] quick = file("moving.webp");
        for (int i = 12; i < quick.length - 20; i++) {
            if (quick[i] == 'A' && quick[i + 1] == 'N' && quick[i + 2] == 'M' && quick[i + 3] == 'F') quick[i + 20] = 7;
        }
        assertTrue(refusal(quick, true).contains("shorter than 8 ms"));
    }

    @Test
    public void limitsAreExact() throws PackException {
        Pictures.checkSticker(padded(file("still.webp"), 100 * 1024), false, "s");
        assertTrue(refusal(padded(file("still.webp"), 100 * 1024 + 2), false).contains("limit is 100 KB"));
        Pictures.checkSticker(padded(file("moving.webp"), 500 * 1024), true, "s");
        assertTrue(refusal(padded(file("moving.webp"), 500 * 1024 + 2), true).contains("limit is 500 KB"));
        assertThrows(PackException.class, () -> Pictures.checkTray(new byte[50 * 1024 + 1]));
    }

    @Test
    public void refusesOtherFiles() {
        assertTrue(refusal(new byte[0], false).contains("not a WebP"));
        assertTrue(refusal(file("tray.png"), false).contains("not a WebP"));
        assertThrows(PackException.class, () -> Pictures.checkTray(file("still.webp")));
        byte[] longer = Arrays.copyOf(file("still.webp"), file("still.webp").length + 2);
        assertTrue(refusal(longer, false).contains("damaged"));
    }

    /** Whatever arrives, the answer is "fine" or a PackException, never a crash. */
    @Test
    public void survivesDamage() {
        Random r = new Random(7);
        int refused = 0;
        for (String f : new String[] {"still.webp", "plain.webp", "lossless.webp", "moving.webp", "tray.png"}) {
            byte[] good = file(f);
            for (int n = 0; n < good.length; n += 1 + good.length / 400) {
                byte[] cut = Arrays.copyOf(good, n);
                assertThrows(f + " cut at " + n, PackException.class, () -> check(f, cut));
            }
            for (int i = 0; i < 4000; i++) {
                byte[] b = good.clone();
                for (int k = 0; k < 4; k++) b[r.nextInt(Math.min(b.length, 120))] = (byte) r.nextInt();
                try {
                    check(f, b);
                } catch (PackException e) {
                    refused++;
                }
            }
        }
        assertTrue(refused > 0);
    }

    private static void check(String f, byte[] b) throws PackException {
        if (f.endsWith("png")) Pictures.checkTray(b);
        else Pictures.checkSticker(b, f.startsWith("moving"), f);
    }
}
