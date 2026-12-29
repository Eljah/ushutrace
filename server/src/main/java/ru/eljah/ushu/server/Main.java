package ru.eljah.ushu.server;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.cloud.FirestoreClient;

import java.net.InetSocketAddress;
import java.util.HashSet;
import java.util.Set;

public final class Main {
    public static void main(String[] args) throws Exception {
        var env = System.getenv();
        String project = env.get("GOOGLE_CLOUD_PROJECT");
        if (!"ushutrace".equals(project)) throw new IllegalStateException("Set GOOGLE_CLOUD_PROJECT");
        if (env.containsKey("FIREBASE_AUTH_EMULATOR_HOST") || env.containsKey("FIRESTORE_EMULATOR_HOST"))
            throw new IllegalStateException("Use the separate integration test entry point with emulators");
        Set<String> origins = new HashSet<>(Set.of("https://eljah.github.io"));
        String local = env.get("USHU_LOCAL_ORIGIN");
        if (local != null) {
            if (env.containsKey("K_SERVICE") || !local.matches("http://(localhost|127\\.0\\.0\\.1):[0-9]{1,5}"))
                throw new IllegalArgumentException("Local origin allowed for development only");
            origins.add(local);
        }
        FirebaseApp app = FirebaseApp.initializeApp(FirebaseOptions.builder()
                .setProjectId(project).setCredentials(GoogleCredentials.getApplicationDefault())
                .setConnectTimeout(5000).setReadTimeout(8000).build());
        var api = new ProgressHttp(origins, new FirebaseIdentity(FirebaseAuth.getInstance(app)),
                new FirestoreProgress(FirestoreClient.getFirestore(app)),
                new ProgressHttp.FirebaseConfig(env.get("FIREBASE_WEB_API_KEY"), env.get("FIREBASE_WEB_APP_ID")));
        var server = api.start(new InetSocketAddress("0.0.0.0", Integer.parseInt(env.getOrDefault("PORT", "8080"))));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(5);
            app.delete();
        }));
    }
}
