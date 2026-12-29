package ru.eljah.ushu.voice;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;

import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;

/** One offline worker per live microphone session on desktop, Android and iOS. */
public final class LocalPhraseEngine implements PhraseEngine {
    // Public methods and delivery run on the game thread. A session identity also guards
    // callbacks already posted when a permission dialog, pause or crew change stops us.
    private Session current;

    @Override public void start() {
        stop();
        current = new Session(Gdx.app, Gdx.files);
        current.worker.start();
    }

    @Override public boolean ready() {
        return current != null && current.ready && !current.failed;
    }

    @Override public boolean failed() {
        return current != null && current.failed;
    }

    @Override public void submit(short[] pcm, int length, Callback callback) {
        Session session = current;
        if (session == null) return;
        if (length < 0 || length > pcm.length) throw new IllegalArgumentException("PCM length");
        Job job = new Job(Arrays.copyOf(pcm, length), callback);
        if (!session.enqueue(job)) {
            job.erase();
            session.post(callback, null);
        }
    }

    @Override public void stop() {
        Session previous = current;
        current = null;
        if (previous != null) previous.close();
    }

    private static final class Job {
        final short[] pcm;
        final Callback callback;

        Job(short[] pcm, Callback callback) {
            this.pcm = pcm;
            this.callback = callback;
        }

        void erase() { Arrays.fill(pcm, (short) 0); }
    }

    private final class Session implements Runnable {
        final Application app;
        final Files files;
        final Thread worker;
        final ArrayBlockingQueue<Job> queue = new ArrayBlockingQueue<>(1);
        volatile boolean ready, failed, closed;

        Session(Application app, Files files) {
            this.app = app;
            this.files = files;
            worker = new Thread(this, "Ushut-voice");
            worker.setDaemon(true);
        }

        synchronized boolean enqueue(Job job) {
            return !failed && !closed && queue.offer(job);
        }

        synchronized void close() {
            closed = true;
            worker.interrupt();
            Job pending = queue.poll();
            if (pending != null) pending.erase();
        }

        void post(final Callback callback, final double[] scores) {
            if (closed) return;
            app.postRunnable(() -> {
                if (current != this) return;
                if (scores != null) callback.scores(scores);
                else callback.failed();
            });
        }

        @Override public void run() {
            Job task = null;
            try {
                LocalPhraseScorer scorer = new LocalPhraseScorer(files);
                ready = true;
                while (!closed) {
                    task = queue.take();
                    double[] scores = scorer.scores(task.pcm);
                    task.erase();
                    post(task.callback, scores);
                    task = null;
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException failure) {
                Job pending;
                synchronized (this) {
                    failed = true;
                    pending = queue.poll();
                }
                if (pending != null) {
                    pending.erase();
                    post(pending.callback, null);
                }
                if (task != null) post(task.callback, null);
            } finally {
                if (task != null) task.erase();
            }
        }
    }
}
