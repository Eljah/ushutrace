package ru.eljah.ushu.server;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class FirestoreProgress implements Progress.Store {
    private final Firestore db;

    FirestoreProgress(Firestore db) { this.db = db; }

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

    @Override public Progress load(String uid) throws Exception {
        return read(document(uid).get().get(10, TimeUnit.SECONDS));
    }

    @Override public Progress.Reply save(String uid, Progress proposal) throws Exception {
        DocumentReference target = document(uid);
        // Firestore reruns this entire callback on concurrent writes, including the revision check.
        return db.runTransaction(tx -> {
            Progress current = read(tx.get(target).get(10, TimeUnit.SECONDS));
            Progress.Reply reply = current.merge(proposal);
            Progress next = reply.value();
            if (next.revision() != current.revision())
                tx.set(target, Map.of("revision", next.revision(), "checkpoint", next.checkpoint(),
                        "missions", List.copyOf(next.missions()), "records", next.records()));
            return reply;
        }).get(20, TimeUnit.SECONDS);
    }
}
