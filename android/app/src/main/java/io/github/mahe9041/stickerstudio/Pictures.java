package io.github.mahe9041.stickerstudio;

import java.util.zip.CRC32;

/** Reads just enough of a WebP or PNG file to know WhatsApp will take it. Nothing is decoded. */
final class Pictures {
    static final int SIDE = 512;
    static final int TRAY_SIDE = 96;
    static final int STILL_MAX = 100 * 1024;
    static final int MOVING_MAX = 500 * 1024;
    static final int TRAY_MAX = 50 * 1024;
    private static final int FRAME_MIN_MS = 8;
    private static final int TOTAL_MAX_MS = 10_000;

    private Pictures() { }

    static void checkSticker(byte[] b, boolean animated, String what) throws PackException {
        int max = animated ? MOVING_MAX : STILL_MAX;
        if (b.length > max) throw new PackException(what + " is " + (b.length + 1023) / 1024 + " KB. The limit is " + max / 1024 + " KB.");
        if (b.length < 20 || !tag(b, 0, "RIFF") || !tag(b, 8, "WEBP")) throw new PackException(what + " is not a WebP picture.");
        PackException broken = new PackException(what + " is a damaged WebP picture.");
        if (u32(b, 4) + 8 != b.length) throw broken;

        int[] size = null; // the canvas for VP8X files, otherwise the picture itself
        boolean extended = false;
        boolean moves = false;
        boolean anim = false;
        int pictures = 0;
        int frames = 0;
        long total = 0;
        int at = 12;
        while (at < b.length) {
            if (at + 8 > b.length) throw broken;
            long len = u32(b, at + 4);
            int body = at + 8;
            if (body + len > b.length) throw broken;
            int n = (int) len;
            if (tag(b, at, "VP8X")) {
                if (at != 12 || n < 10) throw broken;
                extended = true;
                moves = (b[body] & 0x02) != 0;
                size = new int[] {u24(b, body + 4) + 1, u24(b, body + 7) + 1};
            } else if (tag(b, at, "VP8 ") || tag(b, at, "VP8L")) {
                int[] own = pictureSize(b, at, body, n);
                if (own == null || ++pictures > 1) throw broken;
                if (!extended) size = own;
                else if (own[0] != size[0] || own[1] != size[1]) throw broken;
            } else if (tag(b, at, "ANIM")) {
                anim = true;
            } else if (tag(b, at, "ANMF")) {
                if (!extended || !anim || n < 24) throw broken;
                int x = 2 * u24(b, body);
                int y = 2 * u24(b, body + 3);
                int w = u24(b, body + 6) + 1;
                int h = u24(b, body + 9) + 1;
                int ms = u24(b, body + 12);
                if (x + w > size[0] || y + h > size[1] || !framePicture(b, body + 16, body + n, w, h)) throw broken;
                if (ms < FRAME_MIN_MS) throw new PackException(what + " has a frame shorter than " + FRAME_MIN_MS + " ms.");
                frames++;
                total += ms;
            }
            at = body + n + (n & 1);
        }
        if (at != b.length || size == null) throw broken;
        if (size[0] != SIDE || size[1] != SIDE) throw new PackException(what + " is " + size[0] + " by " + size[1] + ". It must be 512 by 512.");
        if (animated) {
            if (!moves || !anim || frames < 2 || pictures != 0) throw new PackException(what + " does not move, but the pack is a moving one.");
            if (total > TOTAL_MAX_MS) throw new PackException(what + " runs longer than 10 seconds.");
        } else {
            if (moves || anim || frames > 0) throw new PackException(what + " moves, but the pack is a still one.");
            if (pictures != 1) throw broken;
        }
    }

    static void checkTray(byte[] b) throws PackException {
        if (b.length > TRAY_MAX) throw new PackException("The pack picture is larger than 50 KB.");
        PackException broken = new PackException("The pack picture is not a good PNG.");
        byte[] sign = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
        if (b.length < 57) throw broken;
        for (int i = 0; i < sign.length; i++) if (b[i] != sign[i]) throw broken;
        int at = 8;
        boolean data = false;
        while (true) {
            if (at + 12 > b.length) throw broken;
            long len = be32(b, at);
            if (at + 12 + len > b.length) throw broken;
            int n = (int) len;
            CRC32 crc = new CRC32();
            crc.update(b, at + 4, n + 4);
            if (crc.getValue() != be32(b, at + 8 + n)) throw broken;
            if (at == 8) {
                if (!tag(b, 12, "IHDR") || n != 13) throw broken;
                if (be32(b, 16) != TRAY_SIDE || be32(b, 20) != TRAY_SIDE) throw new PackException("The pack picture must be 96 by 96.");
            }
            if (tag(b, at + 4, "acTL")) throw new PackException("The pack picture must not move.");
            if (tag(b, at + 4, "IDAT")) data = true;
            int next = at + 12 + n;
            if (tag(b, at + 4, "IEND")) {
                if (!data || next != b.length) throw broken;
                return;
            }
            at = next;
        }
    }

    /** The picture chunk inside one animation frame; an ALPH chunk may come first. */
    private static boolean framePicture(byte[] b, int from, int end, int w, int h) {
        int at = from;
        while (at + 8 <= end) {
            long len = u32(b, at + 4);
            if (at + 8 + len > end) return false;
            int n = (int) len;
            if (tag(b, at, "VP8 ") || tag(b, at, "VP8L")) {
                int[] own = pictureSize(b, at, at + 8, n);
                return own != null && own[0] == w && own[1] == h;
            }
            at += 8 + n + (n & 1);
        }
        return false;
    }

    private static int[] pictureSize(byte[] b, int at, int body, int n) {
        if (b[at + 3] == 'L') {
            if (n < 5 || b[body] != 0x2f) return null;
            long bits = u32(b, body + 1);
            return new int[] {(int) (bits & 0x3fff) + 1, (int) (bits >> 14 & 0x3fff) + 1};
        }
        // Lossy: a key frame has bit 0 clear, then the start code 9d 01 2a.
        if (n < 10 || (b[body] & 1) != 0 || (b[body + 3] & 0xff) != 0x9d || b[body + 4] != 0x01 || b[body + 5] != 0x2a) return null;
        return new int[] {(b[body + 6] & 0xff | (b[body + 7] & 0x3f) << 8), (b[body + 8] & 0xff | (b[body + 9] & 0x3f) << 8)};
    }

    private static boolean tag(byte[] b, int at, String s) {
        if (at + 4 > b.length) return false;
        for (int i = 0; i < 4; i++) if (b[at + i] != s.charAt(i)) return false;
        return true;
    }

    private static int u24(byte[] b, int at) {
        return b[at] & 0xff | (b[at + 1] & 0xff) << 8 | (b[at + 2] & 0xff) << 16;
    }

    private static long u32(byte[] b, int at) {
        return u24(b, at) | (b[at + 3] & 0xffL) << 24;
    }

    private static long be32(byte[] b, int at) {
        return (b[at] & 0xffL) << 24 | (b[at + 1] & 0xff) << 16 | (b[at + 2] & 0xff) << 8 | b[at + 3] & 0xff;
    }
}
