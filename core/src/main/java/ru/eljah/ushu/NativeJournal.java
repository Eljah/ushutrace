package ru.eljah.ushu;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;

/** Optional cache of recent events for installed apps. Achievements remain in Preferences. */
public final class NativeJournal implements Logbook.History {
    private static final int LIMIT = 100, MAGIC = 0x55534a01; // USJ, version 1
    private static final String NAME = "ushutrace-journal-v1.bin";
    // Stable file codes. Zero denotes a milestone without a completed mission.
    private static final String[] MISSIONS = {
        "", "day1", "day2", "day3", "mill", "journey", "bends", "flood", "practice", "local"
    };

    private static final class Entry {
        final long time;
        final int metres, mission, millis;
        final String date;
        Entry(long time, int metres, int mission, int millis, SimpleDateFormat format) {
            this.time = time;
            this.metres = metres;
            this.mission = mission;
            this.millis = millis;
            date = format.format(new Date(time));
        }
    }

    private final ArrayList<Entry> events = new ArrayList<>(LIMIT + 1);
    private final SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT);
    private final File directory;

    /** Pass a private cache directory, or null for memory only. No storage permission is needed. */
    public NativeJournal(File directory) {
        this.directory = directory;
        try {
            File file = target();
            if (file != null && file.isFile()) load(file);
        } catch (IOException | SecurityException ignored) {
            // A cache may be reclaimed even while the application is active.
        }
    }

    private static boolean valid(long time, int metres, int mission, int millis) {
        return time > 0 && time <= 4102444800000L && metres >= 0 && metres <= 50400 && metres % 600 == 0
            && mission >= 0 && mission < MISSIONS.length && millis >= 0
            && (mission != 0 || (metres > 0 && millis == 0));
    }

    @Override public void append(int metres, String mission, int millis) {
        int code = 0;
        while (code < MISSIONS.length && !MISSIONS[code].equals(mission)) code++;
        long now = System.currentTimeMillis();
        if (!valid(now, metres, code, millis)) return;
        events.add(0, new Entry(now, metres, code, millis, format));
        if (events.size() > LIMIT) events.remove(LIMIT);
        try {
            File file = target();
            if (file != null) save(file);
        } catch (IOException | SecurityException ignored) {
            // The in-memory log is still usable when the directory is read-only or full.
        }
    }

    @Override public int size() { return events.size(); }
    @Override public String date(int index) { return events.get(index).date; }
    @Override public int metres(int index) { return events.get(index).metres; }
    @Override public String mission(int index) { return MISSIONS[events.get(index).mission]; }
    @Override public int millis(int index) { return events.get(index).millis; }

    // Android API 24 has no java.nio.file.Files. Resolve system aliases such as /var on iOS
    // before testing the app directory itself. Also reject dangling links (exists() is false).
    private File target() throws IOException {
        if (directory == null) return null;
        File absolute = directory.getAbsoluteFile();
        File parent = absolute.getParentFile();
        if (parent == null) return null;
        File dir = new File(parent.getCanonicalFile(), absolute.getName());
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        if (!dir.equals(dir.getCanonicalFile())) return null;
        File file = new File(dir, NAME);
        if (!file.equals(file.getCanonicalFile())) return null;
        if (file.isFile()) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
                return in.readInt() == MAGIC ? file : null;
            }
        }
        String[] names = dir.list();
        if (names == null) return null;
        for (String name : names) if (NAME.equals(name)) return null;
        return file;
    }

    private void load(File file) throws IOException {
        CRC32 crc = new CRC32();
        try (DataInputStream in = new DataInputStream(new CheckedInputStream(
                new BufferedInputStream(new FileInputStream(file)), crc))) {
            if (in.readInt() != MAGIC) return;
            int count = in.readUnsignedByte();
            if (count > LIMIT) return;
            for (int i = 0; i < count; i++) {
                crc.reset();
                long at = in.readLong();
                int metres = in.readInt(), mission = in.readUnsignedByte(), millis = in.readInt();
                int expected = (int) crc.getValue();
                if (in.readInt() == expected && valid(at, metres, mission, millis))
                    events.add(new Entry(at, metres, mission, millis, format));
            }
        }
    }

    private void save(File file) throws IOException {
        File temp = File.createTempFile("ushu-", ".tmp", file.getParentFile());
        try {
            CRC32 crc = new CRC32();
            try (DataOutputStream out = new DataOutputStream(new CheckedOutputStream(
                    new BufferedOutputStream(new FileOutputStream(temp)), crc))) {
                out.writeInt(MAGIC);
                out.writeByte(events.size());
                for (Entry event : events) {
                    crc.reset();
                    out.writeLong(event.time);
                    out.writeInt(event.metres);
                    out.writeByte(event.mission);
                    out.writeInt(event.millis);
                    out.writeInt((int) crc.getValue());
                }
            }
            if (!file.equals(target()) || temp.renameTo(file)) return;
            // Windows renameTo may only move to an absent path. Keep the old file until
            // replacement succeeds and attempt to restore it if the second rename fails.
            if (!file.isFile() || !file.equals(target())) return;
            File backup = File.createTempFile("ushu-", ".bak", file.getParentFile());
            if (!backup.delete() || !file.renameTo(backup)) return;
            if (temp.renameTo(file)) backup.delete();
            else backup.renameTo(file);
        } finally {
            temp.delete();
        }
    }
}
