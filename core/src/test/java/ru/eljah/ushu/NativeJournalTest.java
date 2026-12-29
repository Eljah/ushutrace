package ru.eljah.ushu;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeNoException;

public class NativeJournalTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static File cache(File dir) {
        return new File(dir, "ushutrace-journal-v1.bin");
    }

    @Test public void latestHundredSurviveRestartInOrder() throws Exception {
        File dir = new File(temporary.getRoot(), "app");
        NativeJournal journal = new NativeJournal(dir);
        for (int i = 1; i <= 102; i++) journal.append(0, "bends", i);
        journal.append(50400, "", 0);
        journal.append(0, "day2", 0);
        assertEquals(100, journal.size());
        NativeJournal reopened = new NativeJournal(dir);
        assertEquals(100, reopened.size());
        assertEquals("day2", reopened.mission(0));
        assertEquals(journal.date(0), reopened.date(0));
        assertTrue(reopened.date(0).matches("\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}"));
        assertEquals(50400, reopened.metres(1));
        assertEquals("", reopened.mission(1));
        for (int i = 2; i < 100; i++) {
            assertEquals("bends", reopened.mission(i));
            assertEquals(104 - i, reopened.millis(i));
        }
        assertEquals(1, dir.list().length);
        assertTrue(cache(dir).length() < 2200);
    }

    @Test public void corruptAndMissingCacheAreOptional() throws Exception {
        File dir = temporary.newFolder();
        NativeJournal journal = new NativeJournal(dir);
        journal.append(600, "", 0);
        journal.append(0, "mill", 44555);
        byte[] bytes = Files.readAllBytes(cache(dir).toPath());
        bytes[12] ^= 1;
        Files.write(cache(dir).toPath(), bytes);
        NativeJournal partial = new NativeJournal(dir);
        assertEquals(1, partial.size());
        assertEquals(600, partial.metres(0));
        assertTrue(cache(dir).delete());
        assertEquals(0, new NativeJournal(dir).size());
        partial.append(1200, "", 0);
        assertEquals(2, new NativeJournal(dir).size());
        Files.write(cache(dir).toPath(), new byte[]{1, 2});
        assertEquals(0, new NativeJournal(dir).size());
    }

    @Test public void invalidEventsAndUnavailableStorage() throws Exception {
        File blocked = temporary.newFile();
        for (File dir : new File[]{blocked, null}) {
            NativeJournal memory = new NativeJournal(dir);
            memory.append(0, null, 0);
            memory.append(0, "wrong", 100);
            memory.append(0, "", 0);
            memory.append(120, "", 0);
            memory.append(51000, "", 0);
            memory.append(600, "", 5);
            memory.append(0, "flood", -1);
            assertEquals(0, memory.size());
            memory.append(0, "journey", Integer.MAX_VALUE);
            assertEquals(Integer.MAX_VALUE, memory.millis(0));
        }
        assertTrue(blocked.isFile());
    }

    @Test public void unknownFileIsNotOverwritten() throws Exception {
        File dir = temporary.newFolder();
        byte[] content = {1, 2, 3, 4, 5};
        Files.write(cache(dir).toPath(), content);
        NativeJournal journal = new NativeJournal(dir);
        journal.append(600, "", 0);
        assertEquals(1, journal.size());
        assertArrayEquals(content, Files.readAllBytes(cache(dir).toPath()));
    }

    @Test public void linksToOtherFilesOrDirectoriesAreLeftAlone() throws Exception {
        File dir = temporary.newFolder();
        File elsewhere = temporary.newFolder();
        new NativeJournal(elsewhere).append(0, "journey", 55);
        byte[] content = Files.readAllBytes(cache(elsewhere).toPath());
        File link = cache(dir);
        try {
            Files.createSymbolicLink(link.toPath(), cache(elsewhere).toPath());
        } catch (IOException | UnsupportedOperationException | SecurityException unsupported) {
            assumeNoException(unsupported);
        }
        NativeJournal memory = new NativeJournal(dir);
        assertEquals(0, memory.size());
        memory.append(1200, "", 0);
        assertTrue(Files.isSymbolicLink(link.toPath()));
        File dirLink = new File(temporary.getRoot(), "alias");
        Files.createSymbolicLink(dirLink.toPath(), elsewhere.toPath());
        new NativeJournal(dirLink).append(600, "", 0);
        assertArrayEquals(content, Files.readAllBytes(cache(elsewhere).toPath()));
        assertTrue(cache(elsewhere).delete());
        memory.append(1800, "", 0);
        assertTrue(Files.isSymbolicLink(link.toPath()));
        assertFalse(cache(elsewhere).exists());
    }
}
