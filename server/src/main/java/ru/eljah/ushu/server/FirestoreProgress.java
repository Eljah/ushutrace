package ru.eljah.ushu.server;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.TransactionOptions;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class FirestoreProgress implements Progress.Store {
    private final Firestore db;
    private final DailyBudget budget;
    // Two tabs often post to the same document at once. Serialize local writers in a
    // bounded number of stripes. The Firestore transaction still protects other instances.
    private final Object[] writers = new Object[64];

    FirestoreProgress(Firestore db) { this(db, Clock.systemUTC()); }

    FirestoreProgress(Firestore db, Clock clock) {
        java.util.Arrays.setAll(writers, i -> new Object());
        this.db = db;
        this.budget = new DailyBudget(db, clock);
    }

    private DocumentReference document(String uid) {
        if (uid.contains("/") || uid.length() > 128 || uid.equals(".") || uid.equals(".."))
            throw new IllegalArgumentException("Invalid uid");
        return db.collection("ushuProgress").document(uid);
    }

    private static Progress read(DocumentSnapshot snapshot) {
        if (!snapshot.exists()) return Progress.EMPTY;
        var fields = snapshot.getData();
        if (!fields.keySet().containsAll(List.of("revision", "checkpoint", "missions", "records")))
            throw new IllegalStateException("Incomplete progress document");
        return Progress.parse(Progress.JSON.toJson(fields));
    }

    private static Map<String, Object> fields(Progress progress) {
        var data = new HashMap<String, Object>();
        data.put("revision", progress.revision());
        data.put("checkpoint", progress.checkpoint());
        data.put("missions", List.copyOf(progress.missions()));
        data.put("records", progress.records());
        // Keep the original four fields until the first actual journal update.
        if (!progress.history().isEmpty() || !progress.devices().isEmpty()) {
            data.put("history", progress.history().stream().map(e -> Map.of("id", e.id(), "at", e.at(),
                    "checkpoint", e.checkpoint(), "mission", e.mission(), "millis", e.millis())).toList());
            data.put("devices", progress.devices().stream().map(d -> Map.of("id", d.id(), "platform", d.platform(),
                    "browser", d.browser(), "first", d.first(), "last", d.last())).toList());
        }
        return data;
    }

    @Override public void checkPaused(boolean save) throws DailyBudget.Exhausted {
        budget.checkPaused(save);
    }

    @Override public Progress load(String uid) throws Exception {
        DocumentReference target = document(uid);
        budget.admit(false);
        return read(target.get().get(10, TimeUnit.SECONDS));
    }

    @Override public Progress.Reply save(String uid, Progress proposal) throws Exception {
        DocumentReference target = document(uid);
        synchronized (writers[Math.floorMod(uid.hashCode(), writers.length)]) {
            budget.admit(true);
            return commit(target, proposal);
        }
    }

    private Progress.Reply commit(DocumentReference target, Progress proposal) throws Exception {
        // Firestore reruns this entire callback on concurrent writes, including the revision check.
        return db.runTransaction(tx -> {
            Progress current = read(tx.get(target).get(10, TimeUnit.SECONDS));
            Progress.Reply reply = current.merge(proposal);
            Progress next = reply.value();
            if (next.revision() != current.revision()) tx.set(target, fields(next));
            return reply;
        }, TransactionOptions.createReadWriteOptionsBuilder().setNumberOfAttempts(DailyBudget.SAVE_ATTEMPTS).build())
                .get(20, TimeUnit.SECONDS);
    }
}
