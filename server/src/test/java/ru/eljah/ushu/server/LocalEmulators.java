package ru.eljah.ushu.server;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;

import com.google.cloud.firestore.FirestoreOptions;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;

import java.net.InetSocketAddress;
import java.util.Date;
import java.util.Set;

/** Real Admin SDK connected exclusively to two loopback emulators for browser testing. */
public final class LocalEmulators {
    static GoogleCredentials credentials() {
        return GoogleCredentials.create(new AccessToken("owner", new Date(System.currentTimeMillis()+3600000)));
    }
    public static void main(String[] args) throws Exception {
        String dbHost = System.getenv("FIRESTORE_EMULATOR_HOST");
        if (!"127.0.0.1:9099".equals(System.getenv("FIREBASE_AUTH_EMULATOR_HOST"))
                || !"127.0.0.1:8686".equals(dbHost)) throw new IllegalStateException("Start local emulators");
        String project = "demo-ushutrace";
        var app = FirebaseApp.initializeApp(FirebaseOptions.builder().setProjectId(project)
                .setCredentials(credentials())
                .build());
        var db = FirestoreOptions.newBuilder().setProjectId(project).setHost(dbHost)
                .setCredentials(LocalEmulators.credentials()).setEmulatorHost(dbHost).build().getService();
        new ProgressHttp(Set.of("http://127.0.0.1:8989"), new FirebaseIdentity(FirebaseAuth.getInstance(app)),
                new FirestoreProgress(db), LocalFixture.CONFIG).start(new InetSocketAddress("127.0.0.1", 8787));
    }
}
