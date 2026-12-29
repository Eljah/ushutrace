package ru.eljah.ushu.server;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Random;

import static org.junit.Assert.*;

public class DailyBudgetTest {
    @Test public void mixedLeasesNeverExceedAdmissionLimits() {
        var rng = new Random(1L);
        for (int round = 0; round < 100; round++) {
            var usage = new DailyBudget.Usage(0, 0, 0);
            while (true) {
                boolean save = rng.nextInt(100) < round;
                int grant = usage.grant(save);
                if (grant == 0) {
                    save = !save;
                    grant = usage.grant(save);
                }
                if (grant == 0) break;
                assertTrue(grant <= 64);
                usage = usage.add(save, grant);
                assertTrue(usage.requests() <= 30_000);
                assertTrue(usage.reads() <= 29_000);
                assertTrue(usage.writes() <= 10_000);
            }
            assertEquals(0, usage.grant(false));
            assertEquals(0, usage.grant(true));
        }
    }

    @Test public void partialBatchAndBookkeepingCosts() {
        assertEquals(1, new DailyBudget.Usage(29_999, 0, 0).grant(false));
        assertEquals(0, new DailyBudget.Usage(30_000, 0, 0).grant(true));
        assertEquals(0, new DailyBudget.Usage(0, 28_997, 0).grant(false));
        assertEquals(0, new DailyBudget.Usage(0, 28_996, 0).grant(true));
        assertEquals(1, new DailyBudget.Usage(0, 28_996, 0).grant(false));
        assertEquals(0, new DailyBudget.Usage(0, 0, 9_999).grant(true));
        assertEquals(1, new DailyBudget.Usage(0, 0, 9_998).grant(true));
        assertEquals(0, new DailyBudget.Usage(0, 0, 10_000).grant(false));
        assertEquals(new DailyBudget.Usage(4, 11, 5), new DailyBudget.Usage(0, 0, 0).add(true, 4));
        assertThrows(IllegalStateException.class, () -> new DailyBudget.Usage(1, -1, 1));
    }

    @Test public void pacificDayLengthAccountsForDstChanges() {
        assertEquals(23 * 3600, new DailyBudget.Exhausted(
                Instant.parse("2026-03-08T08:00:00Z"), LocalDate.parse("2026-03-08")).retrySeconds);
        assertEquals(25 * 3600, new DailyBudget.Exhausted(
                Instant.parse("2026-11-01T07:00:00Z"), LocalDate.parse("2026-11-01")).retrySeconds);
    }
}
