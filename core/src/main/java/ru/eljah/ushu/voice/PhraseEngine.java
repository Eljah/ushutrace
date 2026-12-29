package ru.eljah.ushu.voice;

/**
 * Asynchronous offline inference. Call on the game thread. Implementations copy the
 * samples before returning and post results back to the game thread. One job at a time.
 */
public interface PhraseEngine {
    interface Callback {
        void scores(double[] scores);
        void failed();
    }
    void start();
    boolean ready();
    boolean failed();
    void submit(short[] pcm, int length, Callback callback);
    void stop();

    /** Canonical order from the frozen whole model. The last address is experimental. */
    static String phrase(int index) {
        String[] addresses = {"ләйсән","булат","аня","егор","илдар","зилә","глеб","аида","гөлназ",
                "суллар","уңнар","барыгыз","бергә"};
        return addresses[index / 2] + ((index & 1) == 0 ? " алга" : " табан");
    }
}
