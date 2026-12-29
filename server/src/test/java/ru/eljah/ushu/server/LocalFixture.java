package ru.eljah.ushu.server;

import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Test-only fixture. It has no cloud clients and listens only on loopback. */
public final class LocalFixture {
    static final class Memory implements Progress.Store {
        private final Map<String,Progress> entries = new HashMap<>();
        public synchronized Progress load(String uid) {
            return entries.getOrDefault(uid, Progress.EMPTY);
        }
        public synchronized Progress.Reply save(String uid, Progress proposal) {
            Progress.Reply result = load(uid).merge(proposal);
            entries.put(uid, result.value());
            return result;
        }
    }

    static final ProgressHttp.FirebaseConfig CONFIG =
            new ProgressHttp.FirebaseConfig("test-key", "1:349405259296:web:test");
    static final ProgressHttp.Identity TEST = token ->
            token.equals("test-alex") || token.equals("test-ilya") ? token.substring(5) : null;

    public static void main(String[] args) throws Exception {
        new ProgressHttp(Set.of("http://127.0.0.1:8989", "https://eljah.github.io"), TEST, new Memory(), CONFIG)
                .start(new InetSocketAddress("127.0.0.1", 8787));
        System.out.println("Local test fixture ready");
    }
}
