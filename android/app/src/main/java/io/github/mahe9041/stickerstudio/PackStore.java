package io.github.mahe9041.stickerstudio;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Packs in the app's private folder: {root}/{hash of the id}/info and {root}/{hash}/{version}/01.webp.
 * The info file is swapped in last, so WhatsApp sees the old pack or the new one, never half of each.
 */
final class PackStore {
    /** Meta's rule: one app offers at most ten packs. */
    static final int MAX_PACKS = 10;
    private static final int FORMAT = 1;
    /** The page's thread and WhatsApp's requests arrive together, through separate PackStore objects. */
    private static final Object LOCK = new Object();
    private final File root;

    interface InUse {
        boolean test(String packId);
    }

    PackStore(File root) {
        this.root = root;
    }

    /** Oldest first. A pack that cannot be read is left out. */
    List<Pack> all() {
        synchronized (LOCK) {
            List<Pack> out = new ArrayList<>();
            for (File dir : list(root)) {
                try {
                    out.add(read(dir));
                } catch (IOException e) {
                    // half written or damaged: WhatsApp must not see it
                }
            }
            Collections.sort(out, (a, b) -> Long.compare(a.savedAt, b.savedAt));
            return out;
        }
    }

    Pack get(String id) {
        if (!PackDraft.goodId(id)) return null;
        synchronized (LOCK) {
            try {
                Pack p = read(folder(id));
                return p.id.equals(id) ? p : null;
            } catch (IOException e) {
                return null;
            }
        }
    }

    /** The file, only if the pack itself lists it. */
    File file(String id, String name) {
        Pack p = get(id);
        if (p == null || !p.has(name)) return null;
        File f = new File(new File(folder(id), String.valueOf(p.version)), name);
        return f.isFile() ? f : null;
    }

    /**
     * Writes a finished draft. When ten packs are kept already, the oldest one that WhatsApp does not use makes room.
     * `inUse` may be slow (it asks WhatsApp), so it runs outside the lock.
     */
    Pack save(PackDraft draft, long now, InUse inUse) throws IOException, PackException {
        Pack p = draft.pack;
        Pack old = get(p.id);
        if (old == null) makeRoom(inUse);
        synchronized (LOCK) {
            p.version = old == null ? 1 : old.version + 1;
            p.savedAt = now;
            File dir = folder(p.id);
            File files = new File(dir, String.valueOf(p.version));
            delete(files);
            if (!files.mkdirs()) throw new IOException("no room for the pack");
            write(new File(files, Pack.TRAY), draft.tray);
            for (int i = 0; i < draft.files.size(); i++) write(new File(files, p.stickers.get(i).file), draft.files.get(i));
            File next = new File(dir, "info.new");
            write(next, info(p));
            if (!next.renameTo(new File(dir, "info"))) throw new IOException("the pack could not be kept");
            for (File f : list(dir)) if (f.isDirectory() && !f.equals(files)) delete(f);
            return p;
        }
    }

    private void makeRoom(InUse inUse) throws PackException {
        List<Pack> packs = all();
        int extra = packs.size() - MAX_PACKS + 1;
        for (Pack p : packs) {
            if (extra <= 0) return;
            if (inUse.test(p.id)) continue;
            synchronized (LOCK) {
                delete(folder(p.id));
            }
            extra--;
        }
        if (extra > 0) throw new PackException("WhatsApp takes 10 packs from one app. Remove one of your Sticker Studio packs in WhatsApp first.");
    }

    private File folder(String id) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(id.getBytes("UTF-8"));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 16; i++) s.append(Character.forDigit(h[i] >> 4 & 15, 16)).append(Character.forDigit(h[i] & 15, 16));
            return new File(root, s.toString());
        } catch (NoSuchAlgorithmException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] info(Pack p) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(FORMAT);
        out.writeUTF(p.id);
        out.writeUTF(p.name);
        out.writeUTF(p.publisher);
        out.writeBoolean(p.animated);
        out.writeInt(p.version);
        out.writeLong(p.savedAt);
        out.writeInt(p.stickers.size());
        for (Pack.Sticker s : p.stickers) {
            out.writeUTF(s.file);
            out.writeUTF(s.emojis);
            out.writeUTF(s.alt);
        }
        return bytes.toByteArray();
    }

    private static Pack read(File dir) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir, "info"))))) {
            if (in.readInt() != FORMAT) throw new IOException("unknown format");
            Pack p = new Pack(in.readUTF(), in.readUTF(), in.readUTF(), in.readBoolean());
            p.version = in.readInt();
            p.savedAt = in.readLong();
            int n = in.readInt();
            if (n < PackDraft.MIN || n > PackDraft.MAX) throw new IOException("bad count");
            for (int i = 0; i < n; i++) p.stickers.add(new Pack.Sticker(in.readUTF(), in.readUTF(), in.readUTF()));
            return p;
        }
    }

    private static void write(File f, byte[] b) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(b);
            out.getFD().sync();
        }
    }

    private static File[] list(File dir) {
        File[] all = dir.listFiles();
        return all == null ? new File[0] : all;
    }

    private static void delete(File f) {
        for (File c : list(f)) delete(c);
        // A file that stays behind is only wasted space; the next save tries again.
        boolean gone = f.delete() || !f.exists();
        if (!gone) f.deleteOnExit();
    }
}
