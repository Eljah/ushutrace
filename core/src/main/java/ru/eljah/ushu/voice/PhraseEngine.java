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
    /** Prepare the model once. Repeated calls while loading or ready are inexpensive. */
    void start();
    boolean ready();
    boolean failed();
    void submit(short[] pcm, int length, Callback callback);
    /** Discard pending results without unloading the weights. */
    void cancel();
    /** Release the worker and model on disposal or after a fault. */
    void stop();

    int CLASSES = 42;

    /** The first 26 labels retain the frozen GRU order, including experimental «бергә». */
    static String phrase(int index) {
        String[] addresses = {"ләйсән","булат","аня","егор","илдар","зилә","глеб","аида","гөлназ",
                "суллар","уңнар","барыгыз","бергә"};
        if (index >= 38) return new String[]{"суллар руль", "уңнар руль", "руль", "тарак"}[index - 38];
        if (index >= 26) return addresses[index - 26] + " артка";
        return addresses[index / 2] + ((index & 1) == 0 ? " алга" : " табан");
    }
}
