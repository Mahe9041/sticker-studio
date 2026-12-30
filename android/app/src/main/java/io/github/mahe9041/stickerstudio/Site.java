package io.github.mahe9041.stickerstudio;

import java.util.Locale;
import java.util.regex.Pattern;

/** Which bundled file answers which address, and what may be saved to Downloads. */
final class Site {
    /** Google keeps this name for apps that show their own files; no website can ever live here. */
    static final String HOST = "appassets.androidplatform.net";
    static final String HOME = "https://" + HOST + "/";
    static final String APP_SCRIPT = "/__app.js";
    private static final Pattern PART = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]*");
    private static final Pattern SAVE_AS = Pattern.compile("(webp|png|jpg|jpeg|gif|mp4|zip)");

    private Site() { }

    static boolean ours(String scheme, String host, int port) {
        return "https".equals(scheme) && HOST.equals(host) && port == -1;
    }

    static boolean ours(String url) {
        return url != null && (url.startsWith(HOME) || url.equals("https://" + HOST));
    }

    /** Path inside assets/, or null. The service worker is refused: the files are on the phone already, a second copy is waste. */
    static String asset(String path) {
        if (path == null || path.isEmpty() || path.equals("/")) return "www/index.html";
        if (path.charAt(0) != '/' || path.equals("/sw.js")) return null;
        for (String part : path.substring(1).split("/", -1)) if (!PART.matcher(part).matches()) return null;
        return "www" + path;
    }

    static String mime(String path) {
        switch (ending(path)) {
            case "html": return "text/html";
            case "js": case "mjs": return "text/javascript";
            case "css": return "text/css";
            case "json": return "application/json";
            case "webmanifest": return "application/manifest+json";
            case "wasm": return "application/wasm";
            case "svg": return "image/svg+xml";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "webp": return "image/webp";
            case "gif": return "image/gif";
            case "mp4": return "video/mp4";
            case "zip": return "application/zip";
            case "woff2": return "font/woff2";
            case "txt": return "text/plain";
            default: return "application/octet-stream";
        }
    }

    static String charset(String mime) {
        return mime.startsWith("text/") || mime.contains("json") || mime.contains("svg") ? "utf-8" : null;
    }

    /** A safe file name for Downloads, or null. The page's text is never used as a path. */
    static String saveName(String name) {
        if (name == null || !SAVE_AS.matcher(ending(name)).matches()) return null;
        String stem = name.substring(0, name.lastIndexOf('.')).replaceAll("[^\\p{L}\\p{M}\\p{N}_-]+", "-").replaceAll("^-+|-+$", "");
        if (stem.length() > 60) stem = stem.substring(0, Character.isHighSurrogate(stem.charAt(59)) ? 59 : 60);
        return (stem.isEmpty() ? "sticker" : stem) + "." + ending(name);
    }

    private static String ending(String path) {
        return path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
