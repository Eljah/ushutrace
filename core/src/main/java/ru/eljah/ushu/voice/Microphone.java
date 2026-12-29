package ru.eljah.ushu.voice;

/** Platform input. Start only from an explicit player action, stop releases the device. */
public interface Microphone {
    interface Listener {
        /** Mono signed PCM16 at 16000 Hz. Data may be reused after this call. */
        void samples(short[] pcm, int length);
        /** Short, user-facing description. */
        void error(String message);
    }
    void start(Listener listener);
    void stop();

    /** Is game playback routed to headphones? Unknown output must return false. */
    default boolean headphones(){return false;}
}
