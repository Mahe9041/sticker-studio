package io.github.mahe9041.stickerstudio;

import static io.github.mahe9041.stickerstudio.PicturesTest.file;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

public class PackTest {
    private static final String SMILE = "\uD83D\uDE00";
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private PackStore store;
    private long clock = 1000;

    @Before
    public void setUp() {
        store = new PackStore(new File(temp.getRoot(), "packs"));
    }

    private static PackDraft draft(String id, int count, int sent) throws PackException {
        PackDraft d = new PackDraft(id, "Late again", "Ravi", false, count);
        d.add(id, "tray.png", file("tray.png"), "", "");
        for (int i = 1; i <= sent; i++) d.add(id, "sticker-" + i + "-x.webp", file(i == 1 ? "lossless.webp" : "still.webp"), SMILE + ",\u2764\uFE0F", "alt " + i);
        return d;
    }

    private Pack save(String id) throws Exception {
        PackDraft d = draft(id, 3, 3);
        d.finish(id);
        return store.save(d, clock++, x -> false);
    }

    private static String problem(PackDraft d) {
        return assertThrows(PackException.class, () -> d.finish("a")).getMessage();
    }

    @Test
    public void refusesBadStarts() {
        for (String id : new String[] {null, "", "../x", "a/b", "a b", "a.b", "a\n", "\u0C30", "x".repeat(65)}) {
            assertThrows(String.valueOf(id), PackException.class, () -> new PackDraft(id, "n", "p", false, 3));
        }
        for (int n : new int[] {-1, 0, 2, 31}) assertThrows(PackException.class, () -> new PackDraft("a", "n", "p", false, n));
        for (String t : new String[] {null, "", "  ", "a\u0000b", "a\nb", "x".repeat(129)}) {
            assertThrows(PackException.class, () -> new PackDraft("a", t, "p", false, 3));
            assertThrows(PackException.class, () -> new PackDraft("a", "n", t, false, 3));
        }
    }

    @Test
    public void refusesBadFiles() throws PackException {
        assertTrue(problem(draft("a", 4, 3)).contains("3 of 4"));
        assertTrue(problem(draft("a", 3, 4)).contains("More pictures"));
        for (String name : new String[] {null, "", "../../x.webp", "a/b.webp", "x.png", "info", ".webp", "a.webp\n"}) {
            PackDraft d = draft("a", 3, 2);
            d.add("a", name, file("still.webp"), SMILE, "");
            assertTrue(String.valueOf(name), problem(d).contains("name"));
        }
        PackDraft twice = draft("a", 3, 2);
        twice.add("a", "STICKER-1-x.webp", file("still.webp"), SMILE, "");
        assertTrue(problem(twice).contains("same name"));
        PackDraft other = draft("a", 3, 2);
        other.add("b", "z.webp", file("still.webp"), SMILE, "");
        assertTrue(problem(other).contains("another pack"));
        PackDraft notBase64 = draft("a", 3, 2);
        notBase64.add("a", "z.webp", null, SMILE, "");
        assertTrue(problem(notBase64).contains("damaged"));
        PackDraft noTray = new PackDraft("a", "n", "p", false, 3);
        assertTrue(problem(noTray).contains("missing"));
    }

    @Test
    public void emojis() throws PackException {
        for (String bad : new String[] {null, "", ",", "a", SMILE + ",", SMILE + "," + SMILE + "," + SMILE + "," + SMILE, "7", "<b>" + SMILE, SMILE + " "}) {
            PackDraft d = draft("a", 3, 2);
            d.add("a", "z.webp", file("still.webp"), bad, "");
            assertTrue(String.valueOf(bad), problem(d).contains("emojis"));
        }
        PackDraft d = draft("a", 3, 2);
        d.add("a", "z.webp", file("still.webp"), "1\uFE0F\u20E3,\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", "");
        d.finish("a");
    }

    @Test
    public void longAltTextIsCutBetweenLetters() throws PackException {
        PackDraft d = draft("a", 3, 2);
        d.add("a", "z.webp", file("still.webp"), SMILE, "x".repeat(124) + SMILE + "tail");
        d.finish("a");
        assertEquals("x".repeat(124), d.pack.stickers.get(2).alt);
    }

    @Test
    public void keepsAndUpdates() throws Exception {
        assertEquals(1, save("one").version);
        Pack p = store.get("one");
        assertEquals("Late again", p.name);
        assertEquals("02.webp", p.stickers.get(1).file);
        assertEquals(SMILE + ",\u2764\uFE0F", p.stickers.get(1).emojis);
        assertArrayEquals(file("lossless.webp"), Files.readAllBytes(store.file("one", "01.webp").toPath()));
        File before = store.file("one", "01.webp");
        assertEquals(2, save("one").version);
        assertTrue("old pictures are removed", !before.exists());
        assertNotNull(store.file("one", "tray.png"));
        assertEquals(1, store.all().size());
    }

    @Test
    public void onlyListedFilesCanBeRead() throws Exception {
        save("one");
        for (String f : new String[] {"04.webp", "../info", "info", "", "..", "1/01.webp"}) assertNull(f, store.file("one", f));
        for (String id : new String[] {"two", "..", "", null, "one/1"}) assertNull(store.file(id, "01.webp"));
    }

    @Test
    public void aBrokenPackIsHidden() throws Exception {
        save("one");
        save("two");
        for (File dir : new File(temp.getRoot(), "packs").listFiles()) {
            if (new String(Files.readAllBytes(new File(dir, "info").toPath()), "ISO-8859-1").contains("one")) Files.write(new File(dir, "info").toPath(), new byte[] {0, 0, 0, 1, 9});
        }
        List<Pack> left = store.all();
        assertEquals(1, left.size());
        assertEquals("two", left.get(0).id);
        assertEquals(1, save("one").version);
    }

    @Test
    public void tenPacksOldestUnusedMakesRoom() throws Exception {
        for (int i = 0; i < 10; i++) save("p" + i);
        PackDraft next = draft("new", 3, 3);
        store.save(next, clock++, id -> id.equals("p0"));
        assertNotNull(store.get("p0"));
        assertNull(store.get("p1"));
        assertEquals(10, store.all().size());
        PackDraft more = draft("more", 3, 3);
        assertThrows(PackException.class, () -> store.save(more, clock++, id -> true));
        assertNull(store.get("more"));
        store.save(draft("p5", 3, 3), clock++, id -> true); // an update needs no room
    }

    @Test
    public void aFailedSaveKeepsTheOldPack() throws Exception {
        save("one");
        File dir = new File(temp.getRoot(), "packs").listFiles()[0];
        assertTrue(new File(dir, "info.new").mkdir()); // makes the last step fail
        assertThrows(IOException.class, () -> save("one"));
        assertEquals(1, store.get("one").version);
        assertNotNull(store.file("one", "03.webp"));
    }
}
