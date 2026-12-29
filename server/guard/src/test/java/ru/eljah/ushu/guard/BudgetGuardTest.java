package ru.eljah.ushu.guard;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;
import static ru.eljah.ushu.guard.BudgetGuard.*;

public class BudgetGuardTest {
    private static final String ACCOUNT = "A00000-B00000-C00000";
    private static final String BUDGET = "00000000-1111-2222-3333-000000000000";
    private static final String SUB = "projects/ushutrace/subscriptions/test-subscription";
    private static final String DATE = "2026-07-01T07:00:00Z";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-08-01T06:59:59Z"), ZoneOffset.UTC);
    private final Config config = new Config(ACCOUNT, BUDGET, SUB, BigDecimal.ZERO);
    private final AtomicInteger patches = new AtomicInteger(), dryRuns = new AtomicInteger(), tokens = new AtomicInteger();
    private final HttpClient client = HttpClient.newHttpClient();
    private HttpServer cloud, server;
    private volatile String account = CloudRun.RUNTIME, label = "progress";
    private volatile boolean off, failed, reject, busy, omitted, staleRead;
    private String base;

    private static byte[] push(String cost, String start) {
        String payload = "{\"costAmount\":" + cost + ",\"currencyCode\":\"USD\",\"costIntervalStart\":\"" +
                start + "\",\"budgetAmount\":0,\"forecastThresholdExceeded\":1.1}";
        Map<String,String> attributes = Map.of("budgetId", BUDGET, "billingAccountId", ACCOUNT, "schemaVersion", "1.0");
        return JSON.toJson(Map.of("subscription", SUB, "message", Map.of(
                "attributes", attributes, "data", Base64.getEncoder().encodeToString(payload.getBytes(UTF_8))))).getBytes(UTF_8);
    }

    @Before public void setup() throws IOException {
        var address = new InetSocketAddress("127.0.0.1", 0);
        cloud = HttpServer.create(address, 0);
        cloud.createContext("/", exchange -> {
            try (exchange) {
                String uri = exchange.getRequestURI().toString();
                String verb = exchange.getRequestMethod();
                var headers = exchange.getRequestHeaders();
                Object data;
                int status = 200;
                if (uri.equals("/token")) {
                    assertEquals("GET", verb);
                    assertEquals("Google", headers.getFirst("Metadata-Flavor"));
                    tokens.incrementAndGet();
                    data = Map.of("access_token", "local-only");
                } else {
                    assertEquals("Bearer local-only", headers.getFirst("Authorization"));
                    if (uri.equals("/service") && verb.equals("GET")) {
                        Map<String,?> scaling = off && !staleRead ?
                                (omitted ? Map.of("scalingMode", "MANUAL") :
                                        Map.of("scalingMode", "MANUAL", "manualInstanceCount", 0)) :
                                Map.of("scalingMode", "AUTOMATIC");
                        if (off) staleRead = false;
                        data = Map.of("name", CloudRun.SERVICE, "labels", Map.of("ushu-module", label),
                                "template", Map.of("serviceAccount", account), "scaling", scaling,
                                "etag", "test-version", "reconciling", busy,
                                "terminalCondition", Map.of("state", "CONDITION_SUCCEEDED"));
                    } else if (uri.equals("/service:testIamPermissions") && verb.equals("POST")) {
                        data = Map.of("permissions", List.of("run.services.update"));
                    } else {
                        boolean dry = uri.endsWith("&validateOnly=true");
                        assertEquals("PATCH", verb);
                        assertEquals("/service?updateMask=scaling.scalingMode,scaling.manualInstanceCount" +
                                (dry ? "&validateOnly=true" : ""), uri);
                        JsonObject patch = JSON.fromJson(new String(exchange.getRequestBody().readAllBytes(), UTF_8), JsonObject.class);
                        assertEquals(JSON.toJsonTree(Map.of("scaling", Map.of("scalingMode", "MANUAL",
                                "manualInstanceCount", 0), "etag", "test-version")), patch);
                        if (dry) dryRuns.incrementAndGet();
                        else {
                            patches.incrementAndGet();
                            off = !failed && !reject;
                        }
                        if (reject) status = 403;
                        data = failed ? Map.of("error", Map.of("code", 7)) : Map.of("name", "operations/1");
                    }
                }
                byte[] result = JSON.toJson(data).getBytes(UTF_8);
                exchange.sendResponseHeaders(status, result.length);
                exchange.getResponseBody().write(result);
            }
        });
        cloud.start();
        String root = "http://127.0.0.1:" + cloud.getAddress().getPort();
        server = new BudgetGuard(config, CLOCK, new CloudRun(root + "/token", root + "/service")).start(address);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @After public void close() {
        server.stop(0);
        cloud.stop(0);
    }

    private int request(String path, byte[] body) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(8));
        if (body != null) req.POST(HttpRequest.BodyPublishers.ofByteArray(body));
        return client.send(req.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test public void healthAndPermissionsCheckNeverStop() throws Exception {
        assertEquals(204, request("/v1/health", null));
        assertEquals(404, request("/budget", null));
        assertEquals(0, tokens.get());
        assertEquals(204, request("/v1/check", null));
        assertEquals(1, dryRuns.get());
        reject = true;
        assertEquals(503, request("/v1/check", null));
        assertFalse(off);
        assertEquals(0, patches.get());
    }

    @Test public void exactScopeAndPoisonDelivery() throws Exception {
        String valid = new String(push("9", DATE), UTF_8);
        for (String input : List.of(valid.replace(BUDGET, BUDGET + "0"), valid.replace(ACCOUNT, "other"),
                valid.replace(SUB, SUB + "-other"), valid.replace("1.0", "2.0"), "{}", "bad", "a".repeat(65537))) {
            assertEquals(200, request("/budget", input.getBytes(UTF_8)));
        }
        for (String invalid : List.of("true", "null", "\"Infinity\"", "\"99\"", "[]", "NaN")) {
            assertEquals(200, request("/budget", push(invalid, DATE)));
        }
        assertEquals(0, tokens.get());
    }

    @Test public void currentPacificPeriodAndActualCostsOnly() throws Exception {
        for (String start : List.of("2026-06-01T07:00:00Z", "2026-08-01T07:00:00Z", "2026-07-02T07:00:00Z"))
            assertEquals(200, request("/budget", push("1", start)));
        assertEquals(204, request("/budget", push("-1", DATE)));
        assertEquals(204, request("/budget", push("0", DATE)));
        assertEquals(0, tokens.get());
    }

    @Test public void positiveFractionPausesOnceNoAutoResume() throws Exception {
        staleRead = true;
        assertEquals(204, request("/budget", push("0.0000001", DATE)));
        assertTrue(off);
        omitted = true;
        assertEquals(204, request("/budget", push("0.0000001", DATE)));
        assertEquals(204, request("/budget", push("0", DATE)));
        assertEquals(1, patches.get());
        assertTrue(off);
    }

    @Test public void errorsRequestRedelivery() throws Exception {
        reject = true;
        assertEquals(503, request("/budget", push("1", DATE)));
        reject = false;
        failed = true;
        assertEquals(503, request("/budget", push("1", DATE)));
        failed = false;
        assertEquals(204, request("/budget", push("1", DATE)));
        assertEquals(3, patches.get());
        assertTrue(off);
    }

    @Test public void refusesForeignServiceAndPendingChanges() throws Exception {
        label = "other";
        assertEquals(503, request("/budget", push("1", DATE)));
        label = "progress";
        account = "other";
        assertEquals(503, request("/budget", push("1", DATE)));
        account = CloudRun.RUNTIME;
        busy = true;
        assertEquals(503, request("/budget", push("1", DATE)));
        assertEquals(0, patches.get());
    }

    @Test public void probeAcknowledgementRequiresZeroAndSafeId() throws Exception {
        JsonObject body = JSON.fromJson(new String(push("0", DATE), UTF_8), JsonObject.class);
        JsonObject msg = body.getAsJsonObject("message");
        for (String id : List.of(BUDGET, "untrusted\nline")) {
            for (int amount : List.of(0, 1)) {
                byte[] data = JSON.toJson(Map.of("costIntervalStart", DATE,
                        "costAmount", amount, "ushuProbe", id)).getBytes(UTF_8);
                msg.addProperty("data", Base64.getEncoder().encodeToString(data));
                byte[] input = JSON.toJson(body).getBytes(UTF_8);
                assertEquals(amount == 0 && id.equals(BUDGET) ? BUDGET : null, probeId(input));
                assertEquals(204, request("/budget", input));
                if (amount == 1) assertTrue(off);
            }
        }
        assertEquals(1, patches.get());
    }

    @Test public void configAndExactDecimalLimit() {
        assertThrows(IllegalArgumentException.class, () -> Config.from(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Config(ACCOUNT, BUDGET, SUB, new BigDecimal("-1")));
        var guard = new BudgetGuard(new Config(ACCOUNT, BUDGET, SUB, new BigDecimal("0.10")), CLOCK, null);
        assertEquals(Action.BELOW_LIMIT, guard.decide(push("0.1", DATE)));
        assertEquals(Action.PAUSE, guard.decide(push("0.100000000000000001", DATE)));
    }
}
