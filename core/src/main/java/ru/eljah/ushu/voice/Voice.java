package ru.eljah.ushu.voice;

import com.badlogic.gdx.Gdx;
import static ru.eljah.ushu.Language.t;
import static ru.eljah.ushu.Language.spokenName;
import com.badlogic.gdx.Preferences;
import java.util.Arrays;

/**
 * Small-vocabulary, speaker-dependent, always offline. Game-thread API.
 * Target = command / 2 (six seats, left, right, all); odd means back paddle.
 */
public final class Voice {
    private static final int COUNT = 18;
    private final Features features = new Features();
    private final Microphone mic;
    private final String[] names = {"1", "2", "3", "4", "5", "6", "суллар", "уңнар", "барыгыз"};
    private final byte[][] templates = new byte[COUNT][];
    private final short[] block = new short[Endpoint.SAMPLES];
    private final Preferences prefs;
    private Stream stream;
    private int training = -1, ticks;
    private String status = "Микрофон выключен";

    public Voice(Microphone microphone) {
        this(microphone, preferences());
    }

    private static Preferences preferences() {
        try {
            return Gdx.app.getPreferences("ushut-voice-v1");
        } catch (RuntimeException e) {
            return null;
        }
    }

    Voice(Microphone microphone, Preferences prefs) {
        mic = microphone;
        this.prefs = prefs;
        load(12, COUNT);
    }

    /** Templates follow a name when a player changes seats. */
    public void setNames(String[] crew) {
        if (crew.length != 6) throw new IllegalArgumentException("Expected six names");
        boolean different = false;
        for (int i = 0; i < 6; i++) different |= !names[i].equals(crew[i]);
        if (!different) return;
        stop();
        byte[][] old = Arrays.copyOf(templates, templates.length);
        String[] before = Arrays.copyOf(names, names.length);
        System.arraycopy(crew, 0, names, 0, 6);
        load(0, 12);
        for (int i = 0; i < 6; i++)
            for (int j = 0; j < 6; j++)
                if (before[j].equals(crew[i]))
                    System.arraycopy(old, 2*j, templates, 2*i, 2);
    }

    private void load(int from, int to) {
        for (int i = from; i < to; i++) {
            templates[i] = null;
            if (prefs == null) continue;
            try {
                String key = label(i);
                // Older versions used the previous spelling as the storage key.
                // An explicit empty value means the player cleared the template.
                if (i / 2 == 7 && !prefs.contains(key)) key = "уңлар" + action(i);
                templates[i] = Features.decode(prefs.getString(key, ""));
            } catch (RuntimeException ignored) {
                status = "Память образцов недоступна";
            }
        }
    }

    private String action(int i) { return i%2==0?" алга":" табан"; }
    public String label(int i) { return (i<12?spokenName(names[i/2]):names[i/2])+action(i); }
    public String displayPhrase(int i) { return (i<12?t(names[i/2]):names[i/2])+action(i); }
    public boolean trained(int i) { return templates[i] != null; }
    public int count() {
        int count = 0;
        for (byte[] template : templates) if (template != null) count++;
        return count;
    }
    public boolean active() { return stream != null; }
    public boolean listening() { return active() && training < 0; }
    public int training() { return training; }
    /** Labels also serve as persistent template keys, so keep them in Tatar. */
    public String meaning(int i) {
        int group=i/2;
        return t(group<6?names[group]:group==6?"Слева":group==7?"Справа":"Все гребцы")
                +t(i%2==0?" вперёд":" назад");
    }
    public String displayStatus() {
        if(status.startsWith("Записано ")||status.startsWith("Скажите «")){
            for(int i=0;i<COUNT;i++){
                if(status.equals("Записано "+label(i)))return t("Записано ")+displayPhrase(i);
                if(status.equals("Скажите «"+label(i)+"»"))return t("Скажите «")+displayPhrase(i)+"»";
            }
        }
        if(stream!=null&&training<0&&status.indexOf(' ')>0){
            for(int i=0;i<COUNT;i++)if(status.equals(label(i)))return meaning(i);
        }
        return t(status);
    }
    public String status() { return status; }
    public float level() { return active() ? stream.vad.level : 0; }

    public void train(int i) { start(i); }
    public void listen() {
        if (count() == 0) {
            stop();
            status = "Сначала запишите команду";
        } else {
            start(-1);
        }
    }

    private void start(int target) {
        stop();
        if (mic == null) {
            status = "Микрофон недоступен";
            return;
        }
        training = target;
        ticks = 0;
        stream = new Stream();
        status = "Включаю микрофон…";
        try {
            mic.start(stream);
        } catch (RuntimeException e) {
            stop();
            status = "Нет доступа к микрофону";
        }
    }

    public void stop() {
        if (stream != null) {
            stream.close();
            stream = null;
            Arrays.fill(block, (short)0);
            try {
                mic.stop();
            } catch (RuntimeException ignored) {
                // A disconnected device can already be closed.
            }
        }
        training = -1;
        status = "Микрофон выключен";
    }

    public void dispose() { stop(); }

    public void clear(int i) {
        stop();
        templates[i] = null;
        status = "Образец удалён";
        if (prefs != null) {
            try {
                // Overwrite explicitly. GWT can otherwise skip a removed key
                // when it compacts the localStorage key list during flush().
                prefs.putString(label(i), "");
                prefs.flush();
            } catch (RuntimeException ignored) {
                status = "Ошибка удаления из памяти";
            }
        }
    }

    private void save(int i, byte[] value) {
        templates[i] = value;
        status = "Образец до конца игры";
        if (prefs == null) return;
        try {
            prefs.putString(label(i), Features.encode(value));
            prefs.flush();
            status = "Записано " + label(i);
        } catch (RuntimeException ignored) {
            // Still usable until the app closes, even if storage is restricted.
        }
    }

    /** Call once per frame. Returns -1 or one recognized command. */
    public int update() {
        if (stream == null) return -1;
        String failure = stream.error;
        if (failure != null) {
            stop();
            status = failure;
            return -1;
        }
        while (stream.poll(block)) {
            if (++ticks == 8) status = training < 0 ? "Слушаю" : "Скажите «" + label(training) + "»";
            if (training >= 0 && ticks > 800) {
                stop();
                status = "Нет фразы. Попробуйте ещё раз";
                return -1;
            }
            int n = stream.vad.accept(block);
            if (n == 0) continue;
            if (n < 0) {
                status = "Повторите короткую команду";
                continue;
            }
            byte[] query = features.extract(stream.vad.speech, n);
            if (query == null) continue;
            if (training >= 0) {
                int i = training;
                stop();
                save(i, query);
                return -1;
            }
            int command = match(query);
            status = command < 0 ? "Не понял. Повторите" : label(command);
            return command;
        }
        return -1;
    }

    private int match(byte[] query) {
        double best = Double.POSITIVE_INFINITY, other = best;
        int found = -1;
        for (int i = 0; i < COUNT; i++) {
            if (templates[i] == null) continue;
            double d = features.distance(query, templates[i]);
            if (d < best) {
                other = best;
                best = d;
                found = i;
            } else if (d < other) other = d;
        }
        // Require both a small absolute distance and separation from the runner-up.
        return best < 3.8 && best < .84*other ? found : -1;
    }

    /** A fresh listener per session isolates delayed callbacks from permission prompts and old devices. */
    private static final class Stream implements Microphone.Listener {
        private final Endpoint vad = new Endpoint();
        private final short[] queue = new short[64000];
        private int write, read, size;
        private volatile String error;
        private boolean closed;

        @Override public synchronized void samples(short[] data, int n) {
            if (closed || error != null) return;
            if (queue.length-size < n) {
                error = "Микрофон не успевает. Повторите";
                return;
            }
            int first = Math.min(queue.length-write, n);
            System.arraycopy(data, 0, queue, write, first);
            System.arraycopy(data, first, queue, 0, n-first);
            write = (write+n)%queue.length;
            size += n;
        }

        synchronized boolean poll(short[] dst) {
            if (size < dst.length) return false;
            // The capacity is an exact multiple of the frame size.
            System.arraycopy(queue, read, dst, 0, dst.length);
            read = (read+dst.length)%queue.length;
            size -= dst.length;
            return true;
        }

        @Override public void error(String message) { error = message; }

        synchronized void close() {
            closed = true;
            vad.erase();
            Arrays.fill(queue, (short)0);
        }
    }
}
