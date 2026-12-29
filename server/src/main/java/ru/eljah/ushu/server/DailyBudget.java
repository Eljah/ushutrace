package ru.eljah.ushu.server;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.TransactionOptions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Application admission budget, shared by all revisions and instances via Firestore. */
final class DailyBudget {
    static final int SAVE_ATTEMPTS = 2;
    private static final int RESERVE_ATTEMPTS = 3;
    private static final int BATCH = 64;
    private static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");
    // Leave room for denied reservations on cold starts and failed transactions.
    // The SDK, other services and unrelated clients can perform additional billable work.
    private static final int READ_MARGIN = 1_000;
    private static final int MAX_REQUESTS = 30_000;
    private static final int MAX_READS = 30_000 - READ_MARGIN;
    private static final int MAX_WRITES = 10_000;

    static final class Exhausted extends Exception {
        final long retrySeconds;
        Exhausted(Instant now, LocalDate day) {
            super("Daily progress budget exhausted");
            retrySeconds = Math.max(1, day.plusDays(1).atStartOfDay(PACIFIC).toEpochSecond() - now.getEpochSecond());
        }
    }

    // We charge the maximum number of transaction callbacks, even on a no-op save.
    // Each transaction can commit at most one write. A lease is never refunded.
    record Usage(int requests, int reads, int writes) {
        Usage {
            if (requests < 0 || reads < 0 || writes < 0) throw new IllegalStateException("Negative usage");
        }

        int grant(boolean save) {
            int available = Math.min(BATCH, MAX_REQUESTS - requests);
            available = Math.min(available, (MAX_READS - reads - RESERVE_ATTEMPTS) / (save ? SAVE_ATTEMPTS : 1));
            // Even a GET reservation must be able to update the shared counter.
            int slots = MAX_WRITES - writes - 1;
            if (slots < 0) return 0;
            return Math.max(0, save ? Math.min(available, slots) : available);
        }

        Usage add(boolean save, int count) {
            return new Usage(requests + count, reads + RESERVE_ATTEMPTS + count * (save ? SAVE_ATTEMPTS : 1),
                    writes + 1 + (save ? count : 0));
        }

        static Usage from(DocumentSnapshot doc) {
            if (!doc.exists()) return new Usage(0, 0, 0);
            return new Usage(counter(doc, "requests"), counter(doc, "reads"), counter(doc, "writes"));
        }

        private static int counter(DocumentSnapshot doc, String field) {
            if (doc.get(field) instanceof Long n) return Math.toIntExact(n);
            throw new IllegalStateException("Missing or invalid budget counter");
        }
    }

    private final Firestore db;
    private final Clock clock;
    private LocalDate day;
    private int loads, saves; // -1 caches a denial until the next Pacific day.
    private Instant retryAt = Instant.MIN;

    DailyBudget(Firestore db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    synchronized void checkPaused(boolean save) throws Exhausted {
        Instant now = clock.instant();
        if (LocalDate.ofInstant(now, PACIFIC).equals(day)) available(save, now);
    }

    private int available(boolean save, Instant now) throws Exhausted {
        int remaining = save ? saves : loads;
        if (remaining < 0) throw new Exhausted(now, day);
        if (remaining == 0 && now.isBefore(retryAt))
            throw new IllegalStateException("Budget check in cooldown");
        return remaining;
    }

    synchronized void admit(boolean save) throws Exception {
        while (true) {
            Instant now = clock.instant();
            LocalDate today = LocalDate.ofInstant(now, PACIFIC);
            if (!today.equals(day)) {
                day = today;
                loads = saves = 0;
                retryAt = Instant.MIN;
            }
            if (available(save, now) > 0) {
                if (save) saves--; else loads--;
                return;
            }
            // Fail closed on a timeout or bad counter. Do not read the ledger on every retry.
            retryAt = now.plusSeconds(900);
            int count = reserve(today, save);
            retryAt = Instant.MIN;
            if (save) saves = count == 0 ? -1 : count;
            else loads = count == 0 ? -1 : count;
            // Recheck the date before using a lease, including transactions spanning midnight.
        }
    }

    private int reserve(LocalDate today, boolean save) throws Exception {
        var doc = db.collection("ushuDailyBudget").document(today.toString());
        return db.runTransaction(tx -> {
            Usage current = Usage.from(tx.get(doc).get(5, TimeUnit.SECONDS));
            int count = current.grant(save);
            if (count > 0) {
                Usage next = current.add(save, count);
                tx.set(doc, Map.of("requests", next.requests, "reads", next.reads, "writes", next.writes));
            }
            return count;
        }, TransactionOptions.createReadWriteOptionsBuilder().setNumberOfAttempts(RESERVE_ATTEMPTS).build())
                .get(12, TimeUnit.SECONDS);
    }
}
