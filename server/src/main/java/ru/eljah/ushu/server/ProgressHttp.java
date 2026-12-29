package ru.eljah.ushu.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;

final class ProgressHttp implements HttpHandler {
    interface Identity {
        String uid(String firebaseIdToken) throws Exception;
    }

    static final int MAX_BODY = 40 * 1024;
    record FirebaseConfig(String apiKey, String appId) {
        FirebaseConfig {
            if (apiKey == null || apiKey.isBlank() || appId == null || !appId.startsWith("1:349405259296:web:"))
                throw new IllegalArgumentException("Firebase web app for ushutrace required");
        }
        Map<String,?> publicConfig() {
            return Map.of("firebase", Map.of("apiKey", apiKey, "appId", appId,
                    "projectId", "ushutrace", "authDomain", "ushutrace.firebaseapp.com"));
        }
    }

    private final FirebaseConfig config;
    private final Set<String> origins;
    private final Identity identity;
    private final Progress.Store store;

    ProgressHttp(Set<String> origins, Identity identity, Progress.Store store, FirebaseConfig config) {
        this.config = config;
        this.origins = Set.copyOf(origins);
        this.identity = identity;
        this.store = store;
    }

    HttpServer start(InetSocketAddress address) throws IOException {
        HttpServer server = HttpServer.create(address, 32);
        server.createContext("/", this);
        server.setExecutor(new ThreadPoolExecutor(8, 8, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(32), job -> {
                    Thread t = new Thread(job, "ushu-http");
                    t.setDaemon(true);
                    return t;
                }, new ThreadPoolExecutor.CallerRunsPolicy()));
        server.start();
        return server;
    }

    @Override public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                serve(exchange);
            } catch (DailyBudget.Exhausted limit) {
                exchange.getResponseHeaders().set("Retry-After", Long.toString(limit.retrySeconds));
                exchange.getResponseHeaders().set("Access-Control-Expose-Headers", "Retry-After");
                reply(exchange, 429, null);
            } catch (Exception error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                // Never log Authorization, request data, UID, or SDK exception messages.
                System.err.println("Request failed (" + error.getClass().getSimpleName() + ")");
                if (exchange.getResponseCode() == -1) reply(exchange, 503, null);
            }
        }
    }

    private void serve(HttpExchange e) throws Exception {
        var req = e.getRequestHeaders();
        var headers = e.getResponseHeaders();
        headers.set("Cache-Control", "private, no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Vary", "Origin");
        String origin = req.getFirst("Origin");
        if (origin != null) {
            if (req.get("Origin").size() != 1 || !origins.contains(origin)) {
                reply(e, 403, null);
                return;
            }
            headers.set("Access-Control-Allow-Origin", origin);
        }
        String method = e.getRequestMethod();
        // The Cloud Run frontend can intercept /healthz before it reaches this handler.
        String path = e.getRequestURI().toString();
        if ((path.equals("/v1/health") || path.equals("/healthz")) && method.equals("GET")) {
            reply(e, 204, null);
            return;
        }
        if (path.equals("/v1/config") && method.equals("GET")) {
            headers.set("X-Ushu-Journal", "1");
            headers.set("Access-Control-Expose-Headers", "X-Ushu-Journal");
            reply(e, 200, config.publicConfig());
            return;
        }
        if (!path.equals("/v1/progress")) {
            reply(e, 404, null);
            return;
        }
        if (method.equals("OPTIONS")) {
            headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type");
            headers.set("Access-Control-Max-Age", "600");
            reply(e, 204, null);
            return;
        }
        if (!method.equals("POST") && !method.equals("GET")) {
            headers.set("Allow", "GET, POST, OPTIONS");
            reply(e, 405, null);
            return;
        }
        String auth = req.getFirst("Authorization");
        String uid = null;
        if (auth != null && req.get("Authorization").size() == 1 && auth.length() <= 8192
                && auth.regionMatches(true, 0, "Bearer ", 0, 7) && auth.length() > 7
                && auth.substring(7).chars().noneMatch(Character::isWhitespace)) {
            // A cached pause needs no Firebase revocation lookup. Every admitted request
            // still passes the normal identity check before it spends any budget.
            store.checkPaused(method.equals("POST"));
            uid = identity.uid(auth.substring(7));
        }
        if (uid == null || uid.isBlank()) {
            headers.set("WWW-Authenticate", "Bearer");
            reply(e, 401, null);
            return;
        }
        if (method.equals("GET")) {
            reply(e, 200, store.load(uid));
            return;
        }
        String type = req.getFirst("Content-Type");
        if (type == null || !type.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
            reply(e, 415, null);
            return;
        }
        byte[] body = e.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            reply(e, 413, null);
            return;
        }
        Progress data;
        try {
            data = Progress.parse(UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString());
        } catch (CharacterCodingException | IllegalArgumentException error) {
            reply(e, 400, null);
            return;
        }
        Progress.Reply result = store.save(uid, data);
        reply(e, result.status(), result.status() == 400 ? null : result.value());
    }

    private static void reply(HttpExchange e, int status, Object data) throws IOException {
        if (data == null) {
            e.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = Progress.JSON.toJson(data).getBytes(UTF_8);
        e.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        e.sendResponseHeaders(status, bytes.length);
        e.getResponseBody().write(bytes);
    }
}
