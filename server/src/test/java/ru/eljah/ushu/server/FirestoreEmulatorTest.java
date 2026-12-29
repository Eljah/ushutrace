package ru.eljah.ushu.server;

import com.google.cloud.firestore.FirestoreOptions;
import org.junit.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

public class FirestoreEmulatorTest {
    private static FirestoreOptions emulator() {
        String host = System.getenv("FIRESTORE_EMULATOR_HOST");
        assumeTrue("Local Firestore emulator is optional", host != null);
        if (!host.matches("127\\.0\\.0\\.1:[0-9]{1,5}")) throw new IllegalArgumentException("Loopback required");
        return FirestoreOptions.newBuilder().setProjectId("demo-ushutrace")
                .setCredentials(LocalEmulators.credentials()).setHost(host).setEmulatorHost(host).build();
    }

    @Test public void firestoreTransactionsAndNewClient() throws Exception {
        var options = emulator();
        var prefix = UUID.randomUUID().toString();
        try (var db = options.getService()) {
            var server = new ProgressHttp(Set.of(ProgressHttpTest.ORIGIN), token -> prefix + LocalFixture.TEST.uid(token),
                    new FirestoreProgress(db), LocalFixture.CONFIG).start(new InetSocketAddress("127.0.0.1", 0));
            try {
                ProgressHttpTest.race(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/progress"));
            } finally { server.stop(0); }
        }
        try (var db = options.toBuilder().build().getService()) {
            var store = new FirestoreProgress(db);
            assertEquals(1200, store.load(prefix + "alex").checkpoint());
            assertEquals(Progress.EMPTY, store.load(prefix + "ilya"));
        }
    }

    @Test public void journalUpgradesAnExistingDocumentOnFirstChangeOnly() throws Exception {
        String user = UUID.randomUUID().toString();
        try (var db = emulator().getService()) {
            var doc = db.collection("ushuProgress").document(user);
            doc.set(Map.of("revision", 1, "checkpoint", 600, "missions", List.of("day1"),
                    "records", Map.of("mill", 500))).get();
            var a = new FirestoreProgress(db);
            var b = new FirestoreProgress(db);
            var original = doc.get().get().getUpdateTime();
            var legacy = a.load(user);
            assertEquals(List.of(), legacy.history());
            assertEquals(List.of(), legacy.devices());
            assertEquals(legacy, a.save(user, legacy).value());
            assertEquals(original, doc.get().get().getUpdateTime());
            var diary = Progress.parse(ProgressHttpTest.JOURNAL);
            var saved = a.save(user, diary);
            assertEquals(200, saved.status());
            assertEquals(6, doc.get().get().getData().size());
            assertEquals(saved.value(), b.load(user));
            assertEquals(409, b.save(user, legacy).status());
            var fromOldApp = b.save(user, Progress.parse("{\"revision\":2,\"checkpoint\":1200}"));
            assertEquals(200, fromOldApp.status());
            var actual = a.load(user);
            assertEquals(1200, actual.checkpoint());
            assertEquals(Map.of("mill", 500), actual.records());
            assertEquals(diary.history(), actual.history());
            assertEquals(diary.devices(), actual.devices());
            var written = doc.get().get().getUpdateTime();
            assertEquals(actual, a.save(user, actual).value());
            assertEquals(written, doc.get().get().getUpdateTime());

            // A partial or newer unknown schema must never be silently rewritten by a stale client.
            doc.update("records", com.google.cloud.firestore.FieldValue.delete()).get();
            var incomplete = doc.get().get();
            assertThrows(IllegalStateException.class, () -> a.load(user));
            assertThrows(java.util.concurrent.ExecutionException.class, () -> b.save(user, actual));
            assertEquals(incomplete.getUpdateTime(), doc.get().get().getUpdateTime());
            doc.update("records", Map.of("mill", 500), "futureField", true).get();
            var future = doc.get().get();
            assertThrows(IllegalArgumentException.class, () -> b.load(user));
            assertThrows(java.util.concurrent.ExecutionException.class, () -> a.save(user, actual));
            assertEquals(future.getUpdateTime(), doc.get().get().getUpdateTime());
        }
    }

    private static class TestClock extends java.time.Clock {
        private volatile java.time.Instant now = java.time.Instant.parse("2034-01-01T07:59:48Z");
        @Override public java.time.Instant instant() { return now; }
        @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
        @Override public java.time.Clock withZone(java.time.ZoneId zone) { return java.time.Clock.fixed(now, zone); }
    }

    @Test public void exhaustedReservationSharedAcrossServers() throws Exception {
        var options = emulator();
        var clock = new TestClock();
        String user = UUID.randomUUID().toString();
        try (var db = options.getService()) {
            var ledger = db.collection("ushuDailyBudget").document("2033-12-31");
            ledger.set(Map.of("requests", 0, "reads", 28_996, "writes", 0)).get();
            var a = new FirestoreProgress(db, clock);
            var b = new FirestoreProgress(db, clock);
            var authChecks = new AtomicInteger();
            ProgressHttp.Identity identity = token -> {
                authChecks.incrementAndGet();
                return LocalFixture.TEST.uid(token);
            };
            var first = new ProgressHttp(Set.of(ProgressHttpTest.ORIGIN), identity, a, LocalFixture.CONFIG)
                    .start(new InetSocketAddress("127.0.0.1", 0));
            var second = new ProgressHttp(Set.of(ProgressHttpTest.ORIGIN), LocalFixture.TEST, b, LocalFixture.CONFIG)
                    .start(new InetSocketAddress("127.0.0.1", 0));
            try {
                URI left = URI.create("http://127.0.0.1:" + first.getAddress().getPort() + "/v1/progress");
                URI right = URI.create("http://127.0.0.1:" + second.getAddress().getPort() + "/v1/progress");
                ProgressHttpTest.send(ProgressHttpTest.req(left, null, null), 401);
                ProgressHttpTest.send(ProgressHttpTest.req(right, ProgressHttpTest.A, "{}"), 400);
                assertEquals(Long.valueOf(0), ledger.get().get().getLong("requests"));
                var r1 = ProgressHttpTest.client.sendAsync(ProgressHttpTest.req(left, ProgressHttpTest.A, null),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                var r2 = ProgressHttpTest.client.sendAsync(ProgressHttpTest.req(right, ProgressHttpTest.A, null),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                assertEquals(Set.of(200, 429), Set.of(r1.get().statusCode(), r2.get().statusCode()));
                var snapshot = ledger.get().get();
                assertEquals(Long.valueOf(1), snapshot.getLong("requests"));
                assertEquals(Long.valueOf(29_000), snapshot.getLong("reads"));
                assertEquals(Long.valueOf(1), snapshot.getLong("writes"));
                var denied = ProgressHttpTest.send(ProgressHttpTest.req(left, ProgressHttpTest.A, ProgressHttpTest.FIRST), 429);
                assertEquals("12", denied.headers().firstValue("Retry-After").orElseThrow());
                assertEquals("Retry-After", denied.headers().firstValue("Access-Control-Expose-Headers").orElseThrow());
                ProgressHttpTest.send(ProgressHttpTest.req(right.resolve("/v1/health"), null, null), 204);
                ProgressHttpTest.send(ProgressHttpTest.req(left.resolve("config"), null, null), 200);
                int before = authChecks.get();
                ProgressHttpTest.send(ProgressHttpTest.req(left, null, ProgressHttpTest.FIRST), 401);
                ProgressHttpTest.send(ProgressHttpTest.req(left, "bad token", ProgressHttpTest.FIRST), 401);
                ProgressHttpTest.send(ProgressHttpTest.req(left, ProgressHttpTest.B, ProgressHttpTest.FIRST), 429);
                assertEquals(before, authChecks.get());
                // A denial is sticky even if an operator clears this day's ledger.
                ledger.delete().get();
                assertThrows(DailyBudget.Exhausted.class, () -> a.save(user, Progress.EMPTY));
                // A new day reopens admissions. An invalid ledger must fail closed.
                clock.now = clock.now.plusSeconds(12);
                var next = db.collection("ushuDailyBudget").document("2034-01-01");
                next.set(Map.of("writes", 1)).get();
                ProgressHttpTest.send(ProgressHttpTest.req(left, ProgressHttpTest.A, null), 503);
                next.delete().get();
                int failedChecks = authChecks.get();
                ProgressHttpTest.send(ProgressHttpTest.req(left, ProgressHttpTest.A, null), 503);
                assertEquals(failedChecks, authChecks.get());
                clock.now = clock.now.plusSeconds(901);
                ProgressHttpTest.send(ProgressHttpTest.req(left, "invalid", ProgressHttpTest.FIRST), 401);
                assertEquals(failedChecks + 1, authChecks.get());
                ProgressHttpTest.send(ProgressHttpTest.req(left, ProgressHttpTest.B, ProgressHttpTest.FIRST), 200);
                assertEquals(failedChecks + 2, authChecks.get());
                assertEquals(Progress.EMPTY, a.load(user));
                assertEquals(Long.valueOf(128), next.get().get().getLong("requests"));
                next.delete().get();
            } finally { first.stop(0); second.stop(0); }
        }
    }
}
