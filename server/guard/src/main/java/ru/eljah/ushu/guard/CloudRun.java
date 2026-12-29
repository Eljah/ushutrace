package ru.eljah.ushu.guard;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;

import static ru.eljah.ushu.guard.BudgetGuard.JSON;
import static ru.eljah.ushu.guard.BudgetGuard.string;

/** A single, fixed target. No IAM changes, billing, database or delete calls. */
final class CloudRun {
    static final String SERVICE = "projects/ushutrace/locations/europe-west1/services/ushutrace";
    static final String RUNTIME = "ushu-progress@ushutrace.iam.gserviceaccount.com";
    private static final String MASK = "?updateMask=scaling.scalingMode,scaling.manualInstanceCount";
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(3)).build();
    private final String metadata;
    private final String service;

    CloudRun() {
        this("http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token",
                "https://run.googleapis.com/v2/" + SERVICE);
    }

    // Alternate URLs only for loopback tests. No user-controlled configuration.
    CloudRun(String metadata, String service) {
        this.metadata = metadata;
        this.service = service;
    }

    static final class Failure extends IOException {
        Failure(String message) { super(message); }
    }

    private JsonObject send(HttpRequest.Builder builder, String step) throws IOException, InterruptedException {
        var response = client.send(builder.timeout(Duration.ofSeconds(6)).build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new Failure(step + " HTTP " + response.statusCode());
        return JSON.fromJson(response.body(), JsonObject.class);
    }

    private String bearer() throws IOException, InterruptedException {
        var token = send(HttpRequest.newBuilder(URI.create(metadata)).header("Metadata-Flavor", "Google"), "metadata");
        return "Bearer " + string(token, "access_token");
    }

    private HttpRequest.Builder api(String auth, String suffix) {
        return HttpRequest.newBuilder(URI.create(service + suffix))
                .header("Authorization", auth).header("Content-Type", "application/json");
    }

    private JsonObject describe(String auth) throws IOException, InterruptedException {
        JsonObject data = send(api(auth, ""), "read service");
        String name = string(data, "name");
        if (!(SERVICE.equals(name) || SERVICE.replace("/ushutrace/", "/349405259296/").equals(name))
                || !"progress".equals(string(data.getAsJsonObject("labels"), "ushu-module"))
                || !RUNTIME.equals(string(data.getAsJsonObject("template"), "serviceAccount")))
            throw new Failure("unexpected target");
        return data;
    }

    void checkAccess() throws IOException, InterruptedException {
        String auth = bearer();
        JsonObject before = describe(auth);
        var body = HttpRequest.BodyPublishers.ofString("{\"permissions\":[\"run.services.update\"]}");
        var result = send(api(auth, ":testIamPermissions").POST(body), "test permissions");
        if (!result.has("permissions") || !result.getAsJsonArray("permissions").contains(
                new com.google.gson.JsonPrimitive("run.services.update")))
            throw new Failure("missing run.services.update");
        patch(auth, before, true);
    }

    private static boolean paused(JsonObject data) {
        JsonObject scaling = data.getAsJsonObject("scaling");
        // Protobuf JSON can omit numeric fields set to their default value.
        return scaling != null && scaling.has("scalingMode") && "MANUAL".equals(string(scaling, "scalingMode"))
                && (!scaling.has("manualInstanceCount") || scaling.get("manualInstanceCount").getAsInt() == 0)
                && (!data.has("reconciling") || !data.get("reconciling").getAsBoolean())
                && (!data.has("terminalCondition") ||
                    "CONDITION_SUCCEEDED".equals(string(data.getAsJsonObject("terminalCondition"), "state")));
    }

    void pause() throws IOException, InterruptedException {
        String auth = bearer();
        JsonObject before = describe(auth);
        if (paused(before)) return;
        if (before.has("reconciling") && before.get("reconciling").getAsBoolean())
            throw new Failure("target reconciling");
        patch(auth, before, false);
        // PATCH is asynchronous. Check observed service state before acknowledging delivery.
        for (int delay : new int[] {0, 1, 2, 4}) {
            if (delay > 0) Thread.sleep(1000L * delay);
            if (paused(describe(auth))) return;
        }
        throw new Failure("scale not confirmed");
    }

    private void patch(String auth, JsonObject before, boolean validateOnly) throws IOException, InterruptedException {
        String etag = string(before, "etag");
        if (etag.isBlank()) throw new Failure("missing target version");
        String body = JSON.toJson(Map.of("etag", etag,
                "scaling", Map.of("scalingMode", "MANUAL", "manualInstanceCount", 0)));
        var operation = send(api(auth, MASK + (validateOnly ? "&validateOnly=true" : "")).method("PATCH", HttpRequest.BodyPublishers.ofString(body)), "scale");
        if (operation == null || operation.has("error")) throw new Failure("scale operation failed");
    }
}
