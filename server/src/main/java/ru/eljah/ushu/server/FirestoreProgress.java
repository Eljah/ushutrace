package ru.eljah.ushu.server;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.TransactionOptions;

import java.time.Clock;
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
        var progress = Progress.parse(Progress.JSON.toJson(snapshot.getData()));
        if (snapshot.getData().size() != 4) throw new IllegalStateException("Incomplete progress document");
        return progress;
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
            if (next.revision() != current.revision())
                tx.set(target, Map.of("revision", next.revision(), "checkpoint", next.checkpoint(),
                        "missions", List.copyOf(next.missions()), "records", next.records()));
            return reply;
        }, TransactionOptions.createReadWriteOptionsBuilder().setNumberOfAttempts(DailyBudget.SAVE_ATTEMPTS).build())
                .get(20, TimeUnit.SECONDS);
    }
}
