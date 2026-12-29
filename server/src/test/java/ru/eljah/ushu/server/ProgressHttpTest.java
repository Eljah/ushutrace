package ru.eljah.ushu.server;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.*;

public class ProgressHttpTest {
    static final String ORIGIN = "https://eljah.github.io";
    static final String A = "test-alex", B = "test-ilya";
    static final String FIRST = "{\"revision\":0,\"checkpoint\":600,\"missions\":[\"day1\"],\"records\":{\"mill\":500}}";
    static final String JOURNAL = """
            {"revision":1,
             "history":[{"id":"10000000000000000000000000000001","at":1798545600000,
                         "checkpoint":600,"mission":"","millis":0}],
             "devices":[{"id":"20000000000000000000000000000002","platform":"android","browser":"chrome",
                         "first":1798545600000,"last":1798545600000}]}
            """;
    static final HttpClient client = HttpClient.newHttpClient();
    private HttpServer server;
    private URI progress;

    @Before public void setup() throws Exception {
        server = new ProgressHttp(Set.of(ORIGIN), LocalFixture.TEST,
                new LocalFixture.Memory(), LocalFixture.CONFIG).start(new InetSocketAddress("127.0.0.1", 0));
        progress = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/progress");
    }

    @After public void stop() { server.stop(0); }

    static HttpRequest.Builder builder(URI uri, String token) {
        var builder = HttpRequest.newBuilder(uri).header("Origin", ORIGIN);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return builder;
    }

    static HttpRequest req(URI uri, String who, String data) {
        var builder = builder(uri, who);
        if (data != null) builder.header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(data));
        return builder.build();
    }

    static HttpResponse<String> send(HttpRequest request, int expected) throws Exception {
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(response.body(), expected, response.statusCode());
        return response;
    }

    static Progress run(URI uri, String who, String data, int code) throws Exception {
        return Progress.parse(send(req(uri, who, data), code).body());
    }

    @Test public void firebaseProviderPolicy() {
        assertTrue(FirebaseIdentity.accepts(Map.of("sign_in_provider", "google.com")));
        assertTrue(FirebaseIdentity.accepts(Map.of("sign_in_provider", "password")));
        assertFalse(FirebaseIdentity.accepts(Map.of("sign_in_provider", "anonymous")));
        assertFalse(FirebaseIdentity.accepts(Map.of("sign_in_provider", "custom")));
        assertFalse(FirebaseIdentity.accepts(Map.of()));
        assertFalse(FirebaseIdentity.accepts(null));
    }

    @Test public void configAndCors() throws Exception {
        var response = send(req(progress.resolve("config"), null, null), 200);
        assertEquals("1", response.headers().firstValue("X-Ushu-Journal").orElseThrow());
        assertEquals("X-Ushu-Journal", response.headers().firstValue("Access-Control-Expose-Headers").orElseThrow());
        assertEquals("private, no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        var config = JsonParser.parseString(response.body()).getAsJsonObject();
        assertEquals(Set.of("firebase"), config.keySet());
        assertEquals(Set.of("apiKey", "appId", "projectId", "authDomain"), config.getAsJsonObject("firebase").keySet());
        send(req(progress.resolve("/healthz"), null, null), 204);
        send(req(progress.resolve("/v1/health"), null, null), 204);
        send(req(progress.resolve("/v1/health"), null, FIRST), 404);
        var cors = send(builder(progress, null).method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build(), 204);
        assertEquals(ORIGIN, cors.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
        assertTrue(cors.headers().firstValue("Access-Control-Allow-Headers").orElseThrow().contains("Authorization"));
        var denied = send(builder(progress, A).setHeader("Origin", ORIGIN + ".invalid").build(), 403);
        assertFalse(denied.headers().firstValue("Access-Control-Allow-Origin").isPresent());
    }

    @Test public void isolationAndNoUserSelectedInRequest() throws Exception {
        send(req(progress, null, null), 401);
        send(req(progress, "bad", FIRST), 401);
        send(req(progress.resolve("/v1/progress?uid=alex"), B, null), 404);
        send(req(progress, B, "{\"uid\":\"alex\",\"revision\":0}"), 400);
        send(req(progress, A, FIRST), 200);
        assertEquals(Progress.EMPTY, run(progress, B, null, 200));
        assertEquals(600, run(progress, A, null, 200).checkpoint());
    }

    @Test public void schemaAndSize() throws Exception {
        for (String data : List.of("{}", "{", "null", "[]", "{\"revision\":\"0\"}", "{\"revision\":0,\"revision\":0}",
                "{\"revision\":0,\"extra\":true}", "{\"revision\":0,\"checkpoint\":1}",
                "{\"revision\":0,\"checkpoint\":51000}", "{\"revision\":0,\"checkpoint\":-600}",
                "{\"revision\":0,\"checkpoint\":600.1}", "{\"revision\":0,\"records\":{\"x\":-1}}",
                "{\"revision\":0,\"records\":{\"a/b\":123}}", "{\"revision\":0,\"missions\":[\"fake\"]}",
                "{\"revision\":0} true", "{\"revision\":0,\"records\":{\"__proto__\":123}}"))
            send(req(progress, A, data), 400);
        send(req(progress, A, " ".repeat(ProgressHttp.MAX_BODY + 1)), 413);
        send(builder(progress, A).POST(HttpRequest.BodyPublishers.ofString(FIRST)).build(), 415);
        send(builder(progress, A).DELETE().build(), 405);
        assertEquals(Progress.EMPTY, run(progress, A, null, 200));
    }

    @Test public void mergingAndLostResponse() throws Exception {
        Progress first = run(progress, A, FIRST, 200);
        assertEquals(1, first.revision());
        assertEquals(first, run(progress, A, FIRST, 409));
        assertEquals(first, run(progress, A, "{\"revision\":1,\"checkpoint\":0,\"records\":{\"mill\":750}}", 200));
        var second = run(progress, A, "{\"revision\":1,\"checkpoint\":50400,\"missions\":[\"mill\"],\"records\":{\"mill\":400}}", 200);
        assertEquals(2, second.revision());
        assertEquals(50400, second.checkpoint());
        assertEquals(Set.of("day1","mill"), second.missions());
        assertEquals(Map.of("mill",400), second.records());
    }

    @Test public void journalAndLegacyClients() throws Exception {
        var blank = JsonParser.parseString(send(req(progress, A, null), 200).body()).getAsJsonObject();
        assertTrue(blank.getAsJsonArray("history").isEmpty());
        assertTrue(blank.getAsJsonArray("devices").isEmpty());
        run(progress, A, FIRST, 200);
        Progress saved = run(progress, A, JOURNAL, 200);
        assertEquals(2, saved.revision());
        assertEquals(saved, run(progress, A, JOURNAL, 409));
        assertEquals(saved, run(progress, A, Progress.JSON.toJson(saved), 200));
        assertEquals(Progress.EMPTY, run(progress, B, null, 200));
        var late = JOURNAL.replace("\"revision\":1", "\"revision\":2")
                .replace("\"first\":1798545600000", "\"first\":1").replace("600,", "1200,");
        var earlier = run(progress, A, late, 200);
        assertEquals(saved.history(), earlier.history());
        var recent = late.replace("\"revision\":2", "\"revision\":3")
                .replace("\"last\":1798545600000", "\"last\":1798545900000")
                .replace("chrome", "firefox").replace("\"first\":1", "\"first\":2");
        var updated = run(progress, A, recent, 200);
        assertEquals(List.of(new Progress.Device(saved.devices().get(0).id(), "android", "firefox", 1, 1798545900000L)),
                updated.devices());
        var legacy = run(progress, A, "{\"revision\":4,\"missions\":[\"day2\"]}", 200);
        assertEquals(updated.devices(), legacy.devices());
        assertEquals(updated.history(), legacy.history());
        assertEquals(Set.of("day1", "day2"), legacy.missions());
    }

    @Test public void journalRejectsExtraDataInvalidTypesAndDuplicates() throws Exception {
        String event = Progress.JSON.toJson(Progress.parse(JOURNAL).history().get(0));
        for (String json : List.of(
                JOURNAL.replace("\"at\":", "\"at\":1,\"at\":"),
                JOURNAL.replace("\"at\":1798545600000", "\"at\":\"1798545600000\""),
                JOURNAL.replace("1798545600000", "4102444800001"),
                JOURNAL.replace("600,", "0,"),
                JOURNAL.replace("\"millis\":0", "\"millis\":30"),
                JOURNAL.replace("\"mission\":\"\"", "\"mission\":\"other\""),
                JOURNAL.replace("android", "unknown"),
                JOURNAL.replace("\"browser\":", "\"userAgent\":\"raw\",\"browser\":"),
                JOURNAL.replace("\"last\":1798545600000", "\"last\":10"),
                JOURNAL.replace("20000000000000000000000000000002", "ABC"),
                JOURNAL.replace("\"browser\":\"chrome\",", ""),
                "{\"revision\":0,\"history\":[" + event + "," + event + "]}"))
            send(req(progress, A, json), 400);
        assertEquals(Progress.EMPTY, run(progress, A, null, 200));
    }

    @Test public void boundedJournalFitsOneRequestAndMergesDeterministically() throws Exception {
        var events = new ArrayList<Progress.Event>();
        var devices = new ArrayList<Progress.Device>();
        var records = new HashMap<String,Integer>();
        for (int i = 128; i > 0; --i) {
            String id = "%032x".formatted(i);
            records.put(id.repeat(2) + "0".repeat(16), Integer.MAX_VALUE);
            if (i <= 100) events.add(new Progress.Event(id, 1798545600000L, 50400, "practice", Integer.MAX_VALUE));
            if (i <= 12) devices.add(new Progress.Device(id, "windows", "firefox", 1798545600000L, 1798545600000L));
        }
        String full = Progress.JSON.toJson(new Progress(0, 50400, Progress.MISSIONS, records, events, devices));
        assertTrue(full.length() > 16 * 1024 && full.length() < ProgressHttp.MAX_BODY);
        var ordered = run(progress, A, full, 200);
        assertEquals(events.get(99), ordered.history().get(0));
        assertEquals(devices.get(11), ordered.devices().get(0));
        var added = run(progress, A, JOURNAL.replace("1798545600000", "1798545600001"), 200);
        assertEquals(100, added.history().size());
        assertEquals(12, added.devices().size());
        assertEquals(1798545600001L, added.history().get(0).at());
        assertEquals(1798545600001L, added.devices().get(0).last());
        assertFalse(added.history().contains(events.get(0)));
        assertFalse(added.devices().contains(devices.get(0)));
        assertEquals(added, run(progress, A, full.replace("\"revision\":0", "\"revision\":2"), 200));
        String excessive = full.replace("\"history\":[", "\"history\":[" +
                Progress.JSON.toJson(added.history().get(0)) + ",");
        send(req(progress, A, excessive), 400);
    }

    @Test public void twoWriters() throws Exception { race(progress); }

    static void race(URI progress) throws Exception {
        String other = "{\"revision\":0,\"checkpoint\":1200,\"missions\":[\"day2\"],\"records\":{\"mill\":650}}";
        var left = client.sendAsync(req(progress, A, FIRST), HttpResponse.BodyHandlers.ofString());
        var right = client.sendAsync(req(progress, A, other), HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(left, right).get();
        assertEquals(Set.of(200,409), Set.of(left.get().statusCode(),right.get().statusCode()));
        assertEquals(Progress.parse(left.get().body()), Progress.parse(right.get().body()));
        String retry = (left.get().statusCode() == 409 ? FIRST : other).replace("revision\":0", "revision\":1");
        var merged = run(progress, A, retry, 200);
        assertEquals(1200, merged.checkpoint());
        assertEquals(Set.of("day1", "day2"), merged.missions());
        assertEquals(Map.of("mill", 500), merged.records());
        assertEquals(merged, run(progress, A, null, 200));
    }
}
