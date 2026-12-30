package io.github.mahe9041.stickerstudio;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The pack the page is sending, held in memory until it is complete (at most 30 x 500 KB).
 * Every value from the page is checked here. The first problem is remembered and told at the end, so one commit gives one answer.
 */
final class PackDraft {
    static final int MIN = 3;
    static final int MAX = 30;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_-]{1,64}\\.webp");
    private static final int TEXT_MAX = 128;
    private static final int ALT_STILL = 125;
    private static final int ALT_MOVING = 255;

    final Pack pack;
    final List<byte[]> files = new ArrayList<>();
    byte[] tray;
    private final int count;
    private final Set<String> names = new HashSet<>();
    private String problem;

    PackDraft(String id, String name, String publisher, boolean animated, int count) throws PackException {
        if (!goodId(id)) throw new PackException("The pack id is not allowed.");
        if (count < MIN || count > MAX) throw new PackException("A pack needs 3 to 30 stickers.");
        this.pack = new Pack(id, text(name, "pack name"), text(publisher, "maker's name"), animated);
        this.count = count;
    }

    static boolean goodId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** `bytes` is null when the text was not base64. */
    void add(String packId, String name, byte[] bytes, String emojis, String alt) {
        if (problem != null) return;
        try {
            if (!pack.id.equals(packId)) throw new PackException("A picture came for another pack.");
            if (bytes == null) throw new PackException("A picture arrived damaged.");
            if (Pack.TRAY.equals(name)) {
                if (tray != null) throw new PackException("The pack picture came twice.");
                Pictures.checkTray(bytes);
                tray = bytes;
                return;
            }
            if (name == null || !FILE.matcher(name).matches()) throw new PackException("A picture has a name that is not allowed.");
            if (!names.add(name.toLowerCase(Locale.ROOT))) throw new PackException("Two pictures have the same name.");
            if (files.size() >= count) throw new PackException("More pictures came than the pack said.");
            int n = files.size() + 1;
            Pictures.checkSticker(bytes, pack.animated, "Sticker " + n);
            pack.stickers.add(new Pack.Sticker(String.format(Locale.ROOT, "%02d.webp", n), emojis(emojis, n), alt(alt)));
            files.add(bytes);
        } catch (PackException e) {
            problem = e.getMessage();
        }
    }

    void finish(String packId) throws PackException {
        if (!pack.id.equals(packId)) throw new PackException("This pack was not started.");
        if (problem != null) throw new PackException(problem);
        if (tray == null) throw new PackException("The pack picture is missing.");
        if (files.size() != count) throw new PackException("Only " + files.size() + " of " + count + " stickers arrived.");
    }

    private static String text(String s, String what) throws PackException {
        String t = s == null ? "" : s.trim();
        if (t.isEmpty()) throw new PackException("The " + what + " is empty.");
        if (t.length() > TEXT_MAX) throw new PackException("The " + what + " is too long.");
        for (int i = 0; i < t.length(); i++) if (Character.isISOControl(t.charAt(i))) throw new PackException("The " + what + " has a character that is not allowed.");
        return t;
    }

    /** One to three, split by commas. Letters are refused; keycaps such as 1 + U+20E3 are fine. */
    private static String emojis(String s, int n) throws PackException {
        PackException bad = new PackException("Sticker " + n + " needs 1 to 3 emojis.");
        if (s == null || s.length() > 100) throw bad;
        StringBuilder out = new StringBuilder();
        String[] all = s.split(",", -1);
        if (all.length > 3) throw bad;
        for (String e : all) {
            boolean picture = false;
            for (int i = 0; i < e.length(); i++) {
                char c = e.charAt(i);
                if (Character.isSurrogate(c) || c >= 0x2000 || c == 0xa9 || c == 0xae) picture = true;
                else if (!(c >= '0' && c <= '9' || c == '#' || c == '*')) throw bad;
            }
            if (!picture) throw bad;
            if (out.length() > 0) out.append(',');
            out.append(e);
        }
        return out.toString();
    }

    /** Text for screen readers. Too long is cut rather than refused, because the sticker itself is fine. */
    private String alt(String s) {
        String t = s == null ? "" : s.replaceAll("\\p{Cntrl}+", " ").trim();
        int max = pack.animated ? ALT_MOVING : ALT_STILL;
        if (t.length() <= max) return t;
        return t.substring(0, Character.isHighSurrogate(t.charAt(max - 1)) ? max - 1 : max);
    }
}
