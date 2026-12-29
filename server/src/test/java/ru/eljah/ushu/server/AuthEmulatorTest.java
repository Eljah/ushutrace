package ru.eljah.ushu.server;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;

import com.google.cloud.firestore.FirestoreOptions;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.gson.JsonParser;
import org.junit.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Date;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Exercise the actual Firebase Admin SDK and Firestore over both local emulator APIs. */
public class AuthEmulatorTest {
    private static String token(String host, String action, Map<String, Object> data) throws Exception {
        URI url = URI.create("http://" + host + "/identitytoolkit.googleapis.com/v1/accounts:" + action + "?key=demo");
        var request = HttpRequest.newBuilder(url).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Progress.JSON.toJson(data))).build();
        var reply = ProgressHttpTest.client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, reply.statusCode());
        return JsonParser.parseString(reply.body()).getAsJsonObject().get("idToken").getAsString();
    }

    @Test public void registerSaveSignBackInAndDisable() throws Exception {
        String host = System.getenv("FIREBASE_AUTH_EMULATOR_HOST");
        String dbHost = System.getenv("FIRESTORE_EMULATOR_HOST");
        assumeTrue("Optional local Firebase Auth and Firestore emulators", host != null && dbHost != null);
        for (String local : new String[]{host, dbHost})
            assertTrue("Only local emulators", local.matches("127\\.0\\.0\\.1:[0-9]{1,5}"));
        String project = "demo-ushutrace";
        var app = FirebaseApp.initializeApp(FirebaseOptions.builder().setProjectId(project)
                .setCredentials(GoogleCredentials.create(new AccessToken("owner", new Date(System.currentTimeMillis()+600000))))
                .build(), "test");
        var auth = FirebaseAuth.getInstance(app);
        var identity = new FirebaseIdentity(auth);
        try (var db = FirestoreOptions.newBuilder().setProjectId(project).setHost(dbHost)
                .setCredentials(LocalEmulators.credentials()).setEmulatorHost(dbHost).build().getService()) {
            var server = new ProgressHttp(Set.of(ProgressHttpTest.ORIGIN), identity,
                    new FirestoreProgress(db), LocalFixture.CONFIG).start(new InetSocketAddress("127.0.0.1", 0));
            try {
                URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/progress");
                Map<String,Object> user = Map.of("email", UUID.randomUUID() + "@example.invalid",
                        "password", UUID.randomUUID().toString(), "returnSecureToken", true);
                String first = token(host, "signUp", user);
                Progress saved = ProgressHttpTest.run(uri, first, ProgressHttpTest.FIRST, 200);
                String signedIn = token(host, "signInWithPassword", user);
                assertEquals(saved, ProgressHttpTest.run(uri, signedIn, null, 200));
                String anonymous = token(host, "signUp", Map.of("returnSecureToken", true));
                ProgressHttpTest.send(ProgressHttpTest.req(uri, anonymous, null), 401);
                auth.updateUser(new com.google.firebase.auth.UserRecord.UpdateRequest(identity.uid(signedIn)).setDisabled(true));
                ProgressHttpTest.send(ProgressHttpTest.req(uri, signedIn, null), 401);
            } finally { server.stop(0); }
        } finally { app.delete(); }
    }
}
