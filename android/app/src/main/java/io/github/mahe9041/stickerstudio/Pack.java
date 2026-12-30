package io.github.mahe9041.stickerstudio;

import java.util.ArrayList;
import java.util.List;

/** What a pack is, without its picture bytes. */
final class Pack {
    static final String TRAY = "tray.png";

    final String id;
    final String name;
    final String publisher;
    final boolean animated;
    final List<Sticker> stickers = new ArrayList<>();
    /** WhatsApp reads the pictures again when this number changes. Set by the store. */
    int version = 1;
    long savedAt;

    Pack(String id, String name, String publisher, boolean animated) {
        this.id = id;
        this.name = name;
        this.publisher = publisher;
        this.animated = animated;
    }

    static final class Sticker {
        /** Our own name, like 01.webp. Never the name the page sent. */
        final String file;
        final String emojis;
        final String alt;

        Sticker(String file, String emojis, String alt) {
            this.file = file;
            this.emojis = emojis;
            this.alt = alt;
        }
    }

    boolean has(String file) {
        if (TRAY.equals(file)) return true;
        for (Sticker s : stickers) if (s.file.equals(file)) return true;
        return false;
    }
}
