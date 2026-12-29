package ru.eljah.ushu.guard;

import com.google.gson.*;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.*;
import java.util.Base64;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Private Cloud Run service. Cloud Run IAM authenticates the Pub/Sub push caller.
 * Only the dedicated Cloud Billing topic may feed the configured subscription.
 */
public final class BudgetGuard {
    static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final int MAX_BODY = 64 * 1024;
    private static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");
    private final Config config;
    private final Clock clock;
    private final CloudRun target;

    record Config(String account, String budget, String subscription, BigDecimal limit) {
        Config {
            if (!account.matches("[A-Z0-9]{6}(-[A-Z0-9]{6}){2}") ||
                !budget.matches("[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}") ||
                !subscription.matches("projects/ushutrace/subscriptions/[a-zA-Z][a-zA-Z0-9._~+%-]{2,254}") ||
                limit.signum() < 0) throw new IllegalArgumentException("Invalid guard settings");
        }

        static Config from(Map<String, String> env) {
            return new Config(env.getOrDefault("GUARD_BILLING_ACCOUNT", ""),
                    env.getOrDefault("GUARD_BUDGET_ID", ""),
                    env.getOrDefault("GUARD_SUBSCRIPTION", ""),
                    new BigDecimal(env.getOrDefault("GUARD_LIMIT", "0")));
        }
    }

    BudgetGuard(Config config, Clock clock, CloudRun target) {
        this.config = config;
        this.clock = clock;
        this.target = target;
    }

    static String string(JsonObject object, String key) {
        JsonPrimitive value = object.getAsJsonPrimitive(key);
        if (value == null || !value.isString()) throw new IllegalArgumentException();
        return value.getAsString();
    }

    enum Action { IGNORE, BELOW_LIMIT, PAUSE }

    Action decide(byte[] input) {
        if (input.length > MAX_BODY) return Action.IGNORE;
        try {
            JsonObject envelope = JSON.fromJson(new String(input, UTF_8), JsonObject.class);
            if (!config.subscription.equals(string(envelope, "subscription"))) return Action.IGNORE;
            JsonObject message = envelope.getAsJsonObject("message");
            JsonObject attributes = message.getAsJsonObject("attributes");
            if (!config.account.equals(string(attributes, "billingAccountId")) ||
                !config.budget.equals(string(attributes, "budgetId")) ||
                !"1.0".equals(string(attributes, "schemaVersion"))) return Action.IGNORE;

            byte[] decoded = Base64.getDecoder().decode(string(message, "data"));
            JsonObject payload = JSON.fromJson(new String(decoded, UTF_8), JsonObject.class);
            Instant start = Instant.parse(string(payload, "costIntervalStart"));
            // Pub/Sub delivers duplicates and out-of-order messages, including at month boundaries.
            Instant currentMonth = LocalDate.now(clock.withZone(PACIFIC)).withDayOfMonth(1)
                    .atStartOfDay(PACIFIC).toInstant();
            if (!currentMonth.equals(start)) return Action.IGNORE;
            JsonPrimitive cost = payload.getAsJsonPrimitive("costAmount");
            if (!cost.isNumber()) return Action.IGNORE;
            return cost.getAsBigDecimal().compareTo(config.limit) > 0 ? Action.PAUSE : Action.BELOW_LIMIT;
        } catch (RuntimeException invalid) {
            return Action.IGNORE;
        }
    }

    // A probe may only identify a successful zero-cost delivery. A positive cost always
    // follows the normal pause path even if the message carries an extra probe field.
    static String probeId(byte[] input) {
        try {
            JsonObject message = JSON.fromJson(new String(input, UTF_8), JsonObject.class).getAsJsonObject("message");
            byte[] bytes = Base64.getDecoder().decode(string(message, "data"));
            JsonObject data = JSON.fromJson(new String(bytes, UTF_8), JsonObject.class);
            if (!data.has("ushuProbe") || data.get("costAmount").getAsBigDecimal().signum() != 0) return null;
            String id = string(data, "ushuProbe");
            return id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}") ? id : null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private int respond(HttpExchange exchange) throws IOException, InterruptedException {
        String path = exchange.getRequestURI().toString();
        if ("GET".equals(exchange.getRequestMethod())) {
            if ("/v1/health".equals(path)) return 204;
            if ("/v1/check".equals(path)) {
                target.checkAccess();
                return 204;
            }
        }
        if (!"POST".equals(exchange.getRequestMethod()) || !"/budget".equals(path)) return 404;
        byte[] input = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        Action action = decide(input);
        if (action == Action.IGNORE) {
            // ACK permanent errors. No redelivery loop for poison messages.
            System.err.println("Ignored malformed, unrelated or out-of-period notification");
            return 200;
        }
        if (action == Action.PAUSE) {
            target.pause();
            System.out.println("Budget exceeded. Confirmed manual scaling to zero for ushutrace.");
        } else {
            // Lower costs or a later month must never restart a service automatically.
            String probe = probeId(input);
            if (probe == null) System.out.println("Accepted notification within limit");
            else System.out.println("UshuTrace push check " + probe);
        }
        return 204;
    }

    HttpServer start(InetSocketAddress address) throws IOException {
        HttpServer server = HttpServer.create(address, 8);
        // A single dispatcher serializes deliveries within the container.
        server.createContext("/", exchange -> {
            try (exchange) {
                int status;
                try {
                    status = respond(exchange);
                } catch (Exception e) {
                    if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                    // Never log request bodies, account identifiers, credentials or error payloads.
                    System.err.println("Guard operation failed: " +
                            (e instanceof CloudRun.Failure ? e.getMessage() : e.getClass().getSimpleName()));
                    status = 503; // Let Pub/Sub retry a transient or IAM failure.
                }
                exchange.getResponseHeaders().set("Cache-Control", "no-store");
                exchange.sendResponseHeaders(status, -1);
            }
        });
        server.start();
        return server;
    }

    public static void main(String[] args) throws IOException {
        var env = System.getenv();
        new BudgetGuard(Config.from(env), Clock.systemUTC(), new CloudRun())
                .start(new InetSocketAddress("0.0.0.0", Integer.parseInt(env.getOrDefault("PORT", "8080"))));
    }
}
