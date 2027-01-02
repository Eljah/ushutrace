package ru.eljah.ushu.voice;

import com.badlogic.gdx.Gdx;
import static ru.eljah.ushu.Language.t;
import static ru.eljah.ushu.Language.spokenName;
import com.badlogic.gdx.Preferences;
import java.util.Arrays;

/**
 * Offline phrase recognition. Game-thread API.
 * IDs 0..17 pair six seats and three groups with a forward stroke or a brace.
 * ID 18 is "тарак", 19..27 are backstrokes, 28..30 address stern paddlers.
 * The game always uses the built-in dictionary. Legacy template tools have
 * their own mode and never override the network's answer.
 */
public final class Voice {
    public static final int DUCK=18, REVERSE=19, RUDDER=28, COUNT=31;
    private Features features;
    private final Microphone mic;
    private PhraseEngine engine;
    private final PhraseChoice choice = new PhraseChoice();
    private int mode;
    private PhraseEngine.Callback pending;
    private boolean duckAtSubmission;
    private double[] result;
    private double strokeSpeed = 1, phraseSeconds, phraseDbfs;
    private long deadline;
    private static final String LOAD_ERROR = "Не удалось загрузить модель";
    private static final String LOADING = "Загружаю модель…";
    private static final String DECODING = "Распознаю…";
    private static final String AUDIO_GAP = "Звук прервался. Повтори команду";

    public void useEngine(PhraseEngine engine, int savedMode) {
        dispose();
        this.engine = engine;
        // Saved mode 0 used to open personal recordings.
        mode = engine == null ? 0 : savedMode == 18 ? 18 : 6;
        choice.map(this);
    }

    /** Warm the local decoder without opening the mic or asking for permission. */
    public void preload() {
        if (engine == null) return;
        try {
            engine.start();
        } catch (RuntimeException ignored) {
            // Keep the rest of the game usable. A click on Voice retries loading.
            engine.stop();
        }
    }

    public void mode(int value) {
        if (value != 0 && value != 6 && value != 18) throw new IllegalArgumentException();
        stop();
        mode = engine == null ? 0 : value;
    }
    public boolean hasEngine() { return engine != null; }
    public int mode() { return mode; }
    public boolean available() { return mode != 0 || count() > 0; }
    public int candidate() { return choice.best; }
    public int runnerUp() { return choice.second; }
    public boolean accepted() { return choice.accepted; }
    public double cost(int command) { return choice.cost(command); }
    private final String[] names = {"1", "2", "3", "4", "5", "6", "суллар", "уңнар", "барыгыз"};
    private final byte[][] templates = new byte[COUNT][];
    private final short[] block = new short[Endpoint.SAMPLES];
    private final Preferences prefs;
    private Stream stream;
    private int training = -1, ticks, clearGapAt;
    private String status = "Микрофон выключен";

    public Voice(Microphone microphone) {
        this(microphone, preferences());
    }

    /** The game never opens, imports or modifies stored personal recordings. */
    public Voice(Microphone microphone, PhraseEngine engine, int savedMode) {
        this(microphone, null);
        useEngine(engine, savedMode);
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
        load(12, REVERSE);
        load(REVERSE + 6, COUNT);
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
        load(REVERSE, REVERSE + 6);
        choice.map(this);
        for (int i = 0; i < 6; i++)
            for (int j = 0; j < 6; j++)
                if (before[j].equals(crew[i])) {
                    System.arraycopy(old, 2*j, templates, 2*i, 2);
                    templates[REVERSE + i] = old[REVERSE + j];
                }
    }

    private void load(int from, int to) {
        for (int i = from; i < to; i++) {
            templates[i] = null;
            if (prefs == null) continue;
            try {
                String key = templateKey(i);
                // Older versions used the previous spelling as the storage key.
                // An explicit empty value means the player cleared the template.
                if (i / 2 == 7 && !prefs.contains(key)) key = "уңлар" + action(i);
                templates[i] = Features.decode(prefs.getString(key, ""));
            } catch (RuntimeException ignored) {
                status = "Память образцов недоступна";
            }
        }
    }

    public static boolean brace(int command) { return command >= 0 && command < DUCK && (command & 1) != 0; }
    public static boolean reverse(int command) { return command >= REVERSE && command < RUDDER; }
    public static boolean rudder(int command) { return command >= RUDDER && command < COUNT; }
    /** Seats 0..5, port 6, starboard 7, all 8. Duck has no paddle target. */
    public static int target(int command) {
        if (reverse(command)) return command - REVERSE;
        if (rudder(command)) return 6 + command - RUDDER;
        return command >= 0 && command < DUCK ? command / 2 : -1;
    }

    private static String action(int i) { return reverse(i) ? " артка" : brace(i) ? " табан" : " алга"; }
    private String templateKey(int i) { return i == DUCK ? "Иелегез!" : label(i); }
    /** The spoken dictionary stays in Tatar regardless of the UI language. */
    public String label(int i) {
        if (i == DUCK) return "тарак";
        int group = target(i);
        if (rudder(i)) return group == 8 ? "руль" : names[group] + " руль";
        return (group < 6 ? spokenName(names[group]) : names[group]) + action(i);
    }
    public String displayPhrase(int i) {
        if (i == DUCK || rudder(i)) return label(i);
        int group = target(i);
        return (group < 6 ? t(names[group]) : names[group]) + action(i);
    }
    public boolean trained(int i) { return templates[i] != null; }
    public int count() {
        int count = 0;
        for (byte[] template : templates) if (template != null) count++;
        return count;
    }
    public boolean active() { return stream != null; }
    public boolean listening() { return active() && training < 0; }
    public int training() { return training; }
    public String addressee(int group) {
        return t(group<6?names[group]:group==6?"Слева":group==7?"Справа":"Все гребцы");
    }
    public String meaning(int i) {
        if(i==DUCK)return t("Расчёска!");
        int group=target(i);
        if(rudder(i))return t(group==6?"Руль слева":group==7?"Руль справа":"Руль с обоих бортов");
        return addressee(group)+t(brace(i)?" · табан":reverse(i)?" назад":" вперёд");
    }
    public String displayStatus() {
        if(status.startsWith("Записано ")||status.startsWith("Скажите «")){
            for(int i=0;i<COUNT;i++){
                if(status.equals("Записано "+label(i)))return t("Записано ")+displayPhrase(i);
                if(status.equals("Скажите «"+label(i)+"»"))return t("Скажите «")+displayPhrase(i)+"»";
            }
        }
        if(choice.best>=0)return meaning(choice.best);
        if(mode==0&&stream!=null&&training<0){
            for(int i=0;i<COUNT;i++)if(status.equals(label(i)))return meaning(i);
        }
        return t(status);
    }
    public String status() { return status; }
    public float level() { return active() ? stream.vad.level : 0; }
    /** Normalized pace control of the last command, from 0.65 to 1.35. */
    public double strokeSpeed() { return strokeSpeed; }
    /** Detected speech span including the pause between words, zero before the first command. */
    public double phraseSeconds() { return phraseSeconds; }
    /** Background-corrected RMS level in dBFS, before clipping to the control range. */
    public double phraseDbfs() { return phraseDbfs; }

    private int deliver(int command) {
        if (command >= 0) {
            // While waiting for an asynchronous answer update() does not feed
            // subsequent audio to the detector. These measurements still belong
            // to the command being delivered, even if the microphone queued more.
            strokeSpeed = stream.vad.strokeSpeed;
            phraseSeconds = stream.vad.phraseSeconds;
            phraseDbfs = stream.vad.phraseDbfs;
        }
        return command;
    }

    public void train(int i) { if (mode == 0) start(i); }
    public void listen() {
        if (!available()) {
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
        ticks = clearGapAt = 0;
        stream = new Stream(mode != 0);
        status = "Включаю микрофон…";
        try {
            // Request the mic during the player's click, without waiting for downloads.
            mic.start(stream);
        } catch (RuntimeException e) {
            stop();
            status = "Нет доступа к микрофону";
            return;
        }
        if (mode != 0 && stream.error == null) {
            deadline = com.badlogic.gdx.utils.TimeUtils.millis() + 30000;
            try {
                engine.start();
            } catch (RuntimeException e) {
                stream.error = LOAD_ERROR;
            }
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
        if (engine != null) engine.cancel();
        result = null;
        strokeSpeed = 1;
        phraseSeconds = phraseDbfs = 0;
        deadline = 0;
        pending = null;
        choice.clear();
        training = -1;
        status = "Микрофон выключен";
    }

    public void dispose() {
        stop();
        if (engine != null) engine.stop();
    }

    public void clear(int i) {
        stop();
        templates[i] = null;
        status = "Образец удалён";
        if (prefs != null) {
            try {
                // Overwrite explicitly. GWT can otherwise skip a removed key
                // when it compacts the localStorage key list during flush().
                prefs.putString(templateKey(i), "");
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
            prefs.putString(templateKey(i), Features.encode(value));
            prefs.flush();
            status = "Записано " + label(i);
        } catch (RuntimeException ignored) {
            // Still usable until the app closes, even if storage is restricted.
        }
    }

    private void classify(final Stream session, int length) {
        choice.clear();
        deadline = com.badlogic.gdx.utils.TimeUtils.millis() + 5000;
        status = DECODING;
        try {
            pending = new PhraseEngine.Callback() {
                public void scores(double[] values) {
                    if (pending == this) {
                        if (values == null) failed();
                        else result = values;
                    }
                }
                public void failed() {
                    if (pending == this) session.error = LOAD_ERROR;
                }
            };
            engine.submit(session.vad.speech, length, pending);
        } catch (RuntimeException e) {
            session.error = LOAD_ERROR;
        } finally {
            Arrays.fill(session.vad.speech, (short)0);
        }
    }

    /** Call once per frame. Returns -1 or one recognized command. */
    public int update(){return update(false);}
    public int update(boolean allowDuck) {
        if (stream == null) return -1;
        String failure = stream.error;
        if (mode != 0 && failure == null) {
            boolean timeout = deadline != 0 && com.badlogic.gdx.utils.TimeUtils.millis() > deadline && result == null;
            // A delayed answer is discarded with the interrupted input below.
            if (engine.failed() || (timeout && !(stream.overrun && pending != null))) failure = LOAD_ERROR;
        }
        if (failure != null) {
            stop();
            if (engine != null && LOAD_ERROR.equals(failure)) engine.stop();
            status = failure;
            return -1;
        }
        if (stream.overrun) {
            recoverInput();
            return -1;
        }
        if (mode != 0) {
            if (!engine.ready()) {
                // Keep the first utterance if the player beat the background load.
                status = LOADING;
                return -1;
            }
            if (ticks >= 8 && LOADING.equals(status)) status = prompt();
            if (pending != null) {
                if (result == null) return -1;
                int command = choice.choose(result, mode);
                pending = null;
                result = null;
                deadline = 0;
                if (command < 0) {
                    // Malformed worker output cannot be used as a command.
                    dispose();
                    status = LOAD_ERROR;
                    return -1;
                }
                // Never remap "тарак" to the next-best stroke on open water.
                // A delayed answer must still belong to an active warning.
                if (command == DUCK && !(duckAtSubmission && allowDuck)) {
                    choice.clear();
                    status = prompt();
                    return -1;
                }
                status = label(command);
                return deliver(command);
            }
            deadline = 0;
        }
        while (stream.poll(block)) {
            if (++ticks == 8 || (AUDIO_GAP.equals(status) && ticks >= clearGapAt)) status = prompt();
            if (trainingExpired()) return -1;
            int n = stream.vad.accept(block);
            if (n == 0 || n == Endpoint.SHORT_NOISE) continue;
            if (mode != 0) {
                duckAtSubmission = allowDuck;
                classify(stream, n);
                return -1;
            }
            if (features == null) features = new Features();
            byte[] query=stream.vad.template(features,n);
            if (query == null) continue;
            if (training >= 0) {
                int i = training;
                stop();
                save(i, query);
                return -1;
            }
            int command=allowDuck&&trained(DUCK)&&matchesDuck(query)?DUCK:match(query);
            status=command<0?"Слушаю":label(command);
            return deliver(command);
        }
        return -1;
    }

    private void recoverInput() {
        // Do not steer from stale audio, even if recognition completed while
        // rendering was stalled. Keep the input device and the model open.
        boolean lost = pending != null;
        if (lost) {
            pending = null;
            result = null;
            deadline = 0;
            engine.cancel();
        }
        choice.clear();
        // Scan the backlog once on the game thread, without classifying it.
        // Four seconds of quiet should not prompt a player to repeat a call.
        while (stream.poll(block)) {
            ticks++;
            if (!lost && stream.vad.accept(block) > 0) lost = true;
        }
        if (stream.vad.interrupted()) lost = true;
        stream.resume();
        if (trainingExpired()) return;
        clearGapAt = lost ? ticks + 180 : 0;
        status = mode != 0 && !engine.ready() ? LOADING : prompt();
    }

    private boolean trainingExpired() {
        if (training < 0 || ticks <= 800) return false;
        stop();
        status = "Нет фразы. Попробуйте ещё раз";
        return true;
    }

    private String prompt() {
        if (ticks < clearGapAt) return AUDIO_GAP;
        return training < 0 ? "Слушаю" : "Скажите «" + label(training) + "»";
    }

    // Ordinary strokes retain nearest-neighbour matching. A single duck
    // template must not take every sound or a tie with an enrolled stroke.
    private boolean matchesDuck(byte[] query){
        byte[] reference=templates[DUCK];
        if(query.length*2<reference.length||query.length>reference.length*2)return false;
        double score=features.distance(query,reference);
        if(score>4)return false;
        for(int i=0;i<COUNT;i++)if(i!=DUCK&&templates[i]!=null&&
                score>=.80*features.distance(query,templates[i]))return false;
        return true;
    }

    private int match(byte[] query) {
        double best = Double.POSITIVE_INFINITY;
        int found = -1;
        for (int i = 0; i < COUNT; i++) {
            if (i == DUCK || templates[i] == null) continue;
            double d = features.distance(query, templates[i]);
            if (found < 0 || d < best) {
                best = d;
                found = i;
            }
        }
        return found;
    }

    /** A fresh listener per session isolates delayed callbacks from permission prompts and old devices. */
    private static final class Stream implements Microphone.Listener {
        private final Endpoint vad;
        Stream(boolean neural) { vad = new Endpoint(neural); }
        private final short[] queue = new short[64000];
        private int write, read, size;
        private volatile String error;
        private volatile boolean overrun;
        private boolean closed;

        @Override public synchronized void samples(short[] data, int n) {
            if (closed || error != null || overrun) return;
            if (queue.length-size < n) {
                overrun = true;
                n = queue.length-size;
            }
            int first = Math.min(queue.length-write, n);
            System.arraycopy(data, 0, queue, write, first);
            System.arraycopy(data, first, queue, 0, n-first);
            write = (write+n)%queue.length;
            size += n;
        }

        synchronized void resume() {
            Arrays.fill(queue, (short)0);
            read = write = size = 0;
            overrun = false;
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
