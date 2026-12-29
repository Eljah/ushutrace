package ru.eljah.ushu.server;

import com.google.gson.Gson;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.*;

/** Only cumulative facts. A client cannot replace a farther marker or a faster run. */
record Progress(long revision, int checkpoint, Set<String> missions, Map<String, Integer> records) {
    static final Set<String> MISSIONS = Set.of(
            "journey", "bends", "flood", "mill", "day1", "day2", "day3", "practice", "local");
    static final Gson JSON = new Gson();
    static final int MAX_RECORDS = 128;
    static final Progress EMPTY = new Progress(0, 0, Set.of(), Map.of());

    Progress {
        if (checkpoint < 0 || checkpoint > 50400 || checkpoint % 600 != 0
                || revision < 0 || !MISSIONS.containsAll(missions) || records.size() > MAX_RECORDS)
            throw new IllegalArgumentException();
        for (var e : records.entrySet())
            if (!e.getKey().matches("[a-zA-Z0-9][a-zA-Z0-9._:-]{0,79}")
                    || e.getKey().equals("constructor") || e.getKey().equals("prototype")
                    || e.getValue() < 1)
                throw new IllegalArgumentException();
        missions = Collections.unmodifiableSet(new TreeSet<>(missions));
        records = Collections.unmodifiableMap(new TreeMap<>(records));
    }

    // Use an explicit, flat schema. Reject duplicates, quoted numbers and unexpected fields, including uid.
    static Progress parse(String json) {
        try (JsonReader in = new JsonReader(new StringReader(json))) {
            in.setStrictness(Strictness.STRICT);
            Set<String> seen = new HashSet<>(), missions = new TreeSet<>();
            Map<String, Integer> records = new TreeMap<>();
            long revision = -1;
            int checkpoint = 0;
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                if (!seen.add(key)) throw new IllegalArgumentException();
                switch (key) {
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
                    default -> throw new IllegalArgumentException();
                }
            }
            in.endObject();
            if (in.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException();
            return new Progress(revision, checkpoint, missions, records);
        } catch (IOException | ArithmeticException | IllegalStateException ex) {
            throw new IllegalArgumentException(ex);
        }
    }

    private static long number(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.NUMBER) throw new IllegalArgumentException();
        return Long.parseLong(in.nextString());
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
        if (marker == checkpoint && completed.equals(missions) && best.equals(records))
            return new Reply(200, this);
        return new Reply(200, new Progress(revision + 1, marker, completed, best));
    }

    interface Store {
        // Local denial only. Never admit, reserve or look up a user before authentication.
        default void checkPaused(boolean save) throws Exception {}
        Progress load(String uid) throws Exception;
        Reply save(String uid, Progress proposed) throws Exception;
    }
}
