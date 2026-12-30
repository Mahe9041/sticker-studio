package io.github.mahe9041.stickerstudio;

import java.util.List;

/** The four addresses WhatsApp asks for. */
final class Route {
    enum Kind { ALL_PACKS, ONE_PACK, STICKERS, FILE, UNKNOWN }

    final Kind kind;
    final String id;
    final String file;

    private Route(Kind kind, String id, String file) {
        this.kind = kind;
        this.id = id;
        this.file = file;
    }

    static Route of(List<String> path) {
        int n = path.size();
        String first = n == 0 ? "" : path.get(0);
        if (n == 1 && first.equals("metadata")) return new Route(Kind.ALL_PACKS, null, null);
        if (n == 2 && first.equals("metadata")) return new Route(Kind.ONE_PACK, path.get(1), null);
        if (n == 2 && first.equals("stickers")) return new Route(Kind.STICKERS, path.get(1), null);
        if (n == 3 && first.equals("stickers_asset")) return new Route(Kind.FILE, path.get(1), path.get(2));
        return new Route(Kind.UNKNOWN, null, null);
    }
}
