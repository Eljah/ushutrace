package ru.eljah.ushu.server;


import com.google.cloud.firestore.FirestoreOptions;
import org.junit.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

public class FirestoreEmulatorTest {
    @Test public void firestoreTransactionsAndNewClient() throws Exception {
        String host = System.getenv("FIRESTORE_EMULATOR_HOST");
        assumeTrue("Local Firestore emulator is optional", host != null);
        if (!host.matches("127\\.0\\.0\\.1:[0-9]{1,5}")) throw new IllegalArgumentException("Loopback required");
        var options = FirestoreOptions.newBuilder().setProjectId("demo-ushutrace")
                .setCredentials(LocalEmulators.credentials()).setHost(host).setEmulatorHost(host).build();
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
}
