package ru.eljah.ushu.server;

import com.google.gson.Gson;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.*;
import java.util.function.BinaryOperator;

/** Permanent achievements plus a rolling journal. Evicting an entry never removes a record. */
record Progress(long revision, int checkpoint, Set<String> missions, Map<String, Integer> records,
                List<Event> history, List<Device> devices) {
    static final Set<String> MISSIONS = Set.of(
            "journey", "bends", "flood", "mill", "day1", "day2", "day3", "practice", "local");
    static final Gson JSON = new Gson();
    static final int MAX_RECORDS = 128;
    static final int MAX_HISTORY = 100, MAX_DEVICES = 12;
    static final Progress EMPTY = new Progress(0, 0, Set.of(), Map.of(), List.of(), List.of());

    private static boolean marker(int m) { return m >= 0 && m <= 50400 && m % 600 == 0; }
    private static boolean validTime(long ms) { return ms >= 1 && ms <= 4_102_444_800_000L; }
    private interface Item { String id(); }

    record Event(String id, long at, int checkpoint, String mission, int millis) implements Item {
        Event {
            if (id == null || !id.matches("[a-f0-9]{32}") || !validTime(at) || !marker(checkpoint)
                    || millis < 0 || mission == null || (mission.isEmpty()
                    ? checkpoint == 0 || millis != 0 : !MISSIONS.contains(mission)))
                throw new IllegalArgumentException();
        }
    }

    record Device(String id, String platform, String browser, long first, long last) implements Item {
        private static final Set<String> PLATFORMS = Set.of("android", "ios", "windows", "mac", "linux", "other");
        private static final Set<String> BROWSERS = Set.of("chrome", "firefox", "safari", "edge", "opera", "other");

        Device {
            if (id == null || !id.matches("[a-f0-9]{32}") || platform == null || !PLATFORMS.contains(platform)
                    || browser == null || !BROWSERS.contains(browser) || !validTime(first) || !validTime(last) || first > last)
                throw new IllegalArgumentException();
        }

        Device merge(Device update) {
            Device recent = last >= update.last ? this : update;
            return new Device(id, recent.platform, recent.browser, Math.min(first, update.first), recent.last);
        }
    }

    Progress {
        if (!marker(checkpoint) || history.size() > MAX_HISTORY || devices.size() > MAX_DEVICES
                || revision < 0 || !MISSIONS.containsAll(missions) || records.size() > MAX_RECORDS)
            throw new IllegalArgumentException();
        for (var e : records.entrySet())
            if (!e.getKey().matches("[a-zA-Z0-9][a-zA-Z0-9._:-]{0,79}")
                    || e.getKey().equals("constructor") || e.getKey().equals("prototype")
                    || e.getValue() < 1)
                throw new IllegalArgumentException();
        missions = Collections.unmodifiableSet(new TreeSet<>(missions));
        records = Collections.unmodifiableMap(new TreeMap<>(records));
        history = List.copyOf(history);
        devices = List.copyOf(devices);
    }

    // Reject duplicates, quoted numbers and unexpected fields, including uid and raw user agent.
    static Progress parse(String json) {
        try (JsonReader in = new JsonReader(new StringReader(json))) {
            in.setStrictness(Strictness.STRICT);
            Set<String> seen = new HashSet<>(), missions = new TreeSet<>();
            Map<String, Integer> records = new TreeMap<>();
            List<Event> history = List.of();
            List<Device> devices = List.of();
            long revision = -1;
            int checkpoint = 0;
            in.beginObject();
            while (in.hasNext()) {
                switch (field(in, seen)) {
                    case "revision" -> revision = number(in);
                    case "checkpoint" -> checkpoint = Math.toIntExact(number(in));
                    case "missions" -> {
                        in.beginArray();
                        while (in.hasNext()) {
                            if (in.peek() != JsonToken.STRING || !missions.add(in.nextString()))
                                throw new IllegalArgumentException();
                        }
                        in.endArray();
                    }
                    case "records" -> {
                        in.beginObject();
                        while (in.hasNext()) {
                            if (records.put(in.nextName(), Math.toIntExact(number(in))) != null)
                                throw new IllegalArgumentException();
                        }
                        in.endObject();
                    }
                    case "history" -> history = items(in, MAX_HISTORY, Progress::event);
                    case "devices" -> devices = items(in, MAX_DEVICES, Progress::device);
                    default -> throw new IllegalArgumentException();
                }
            }
            in.endObject();
            if (in.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException();
            return new Progress(revision, checkpoint, missions, records, history, devices);
        } catch (IOException | ArithmeticException | IllegalStateException ex) {
            throw new IllegalArgumentException(ex);
        }
    }

    private static String field(JsonReader in, Set<String> seen) throws IOException {
        String key = in.nextName();
        if (!seen.add(key)) throw new IllegalArgumentException();
        return key;
    }

    private static String text(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.STRING) throw new IllegalArgumentException();
        return in.nextString();
    }

    private static long number(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.NUMBER) throw new IllegalArgumentException();
        return Long.parseLong(in.nextString());
    }

    private interface Decoder<T> { T read(JsonReader in) throws IOException; }

    private static <T extends Item> List<T> items(JsonReader in, int limit, Decoder<T> decoder) throws IOException {
        List<T> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        in.beginArray();
        while (in.hasNext()) {
            if (result.size() == limit) throw new IllegalArgumentException();
            in.beginObject();
            T item = decoder.read(in);
            in.endObject();
            if (!ids.add(item.id())) throw new IllegalArgumentException();
            result.add(item);
        }
        in.endArray();
        return result;
    }

    private static Event event(JsonReader in) throws IOException {
        Set<String> seen = new HashSet<>();
        String id = null, mission = null;
        long at = 0;
        int checkpoint = -1, millis = -1;
        while (in.hasNext()) {
            switch (field(in, seen)) {
                case "id" -> id = text(in);
                case "at" -> at = number(in);
                case "checkpoint" -> checkpoint = Math.toIntExact(number(in));
                case "mission" -> mission = text(in);
                case "millis" -> millis = Math.toIntExact(number(in));
                default -> throw new IllegalArgumentException();
            }
        }
        return new Event(id, at, checkpoint, mission, millis);
    }

    private static Device device(JsonReader in) throws IOException {
        Set<String> seen = new HashSet<>();
        String id = null, platform = null, browser = null;
        long first = 0, last = 0;
        while (in.hasNext()) {
            switch (field(in, seen)) {
                case "id" -> id = text(in);
                case "platform" -> platform = text(in);
                case "browser" -> browser = text(in);
                case "first" -> first = number(in);
                case "last" -> last = number(in);
                default -> throw new IllegalArgumentException();
            }
        }
        return new Device(id, platform, browser, first, last);
    }

    private static <T extends Item> List<T> combine(List<T> current, List<T> incoming, int limit,
                                                    Comparator<T> order, BinaryOperator<T> merge) {
        if (incoming.isEmpty()) return current;
        Map<String, T> unique = new HashMap<>();
        for (T item : current) unique.put(item.id(), item);
        for (T item : incoming) unique.merge(item.id(), item, merge);
        return unique.values().stream().sorted(order.thenComparing(Item::id)).limit(limit).toList();
    }

    record Reply(int status, Progress value) {}

    Reply merge(Progress proposal) {
        if (revision != proposal.revision) return new Reply(409, this);
        Set<String> completed = new TreeSet<>(missions);
        completed.addAll(proposal.missions);
        Map<String, Integer> best = new TreeMap<>(records);
        proposal.records.forEach((id, ms) -> best.merge(id, ms, Math::min));
        if (best.size() > MAX_RECORDS) return new Reply(400, this);
        int marker = Math.max(checkpoint, proposal.checkpoint);
        List<Event> events = combine(history, proposal.history, MAX_HISTORY,
                Comparator.comparingLong(Event::at).reversed(), (original, retry) -> original);
        List<Device> sources = combine(devices, proposal.devices, MAX_DEVICES,
                Comparator.comparingLong(Device::last).reversed(), Device::merge);
        if (marker == checkpoint && completed.equals(missions) && best.equals(records)
                && events.equals(history) && sources.equals(devices))
            return new Reply(200, this);
        return new Reply(200, new Progress(revision + 1, marker, completed, best, events, sources));
    }

    interface Store {
        // Local denial only. Never admit, reserve or look up a user before authentication.
        default void checkPaused(boolean save) throws Exception {}
        Progress load(String uid) throws Exception;
        Reply save(String uid, Progress proposed) throws Exception;
    }
}
