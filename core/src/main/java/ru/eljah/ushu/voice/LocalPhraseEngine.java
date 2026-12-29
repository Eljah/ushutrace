package ru.eljah.ushu.voice;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;

import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;

/** One reusable offline worker per game on desktop, Android and iOS. */
public final class LocalPhraseEngine implements PhraseEngine {
    // Game-thread generation separates microphone sessions sharing the same worker.
    private Session current;
    private int generation;

    @Override public void start() {
        if (current != null && !current.failed) return;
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
        Job job = new Job(Arrays.copyOf(pcm, length), callback, generation);
        if (!session.enqueue(job)) {
            job.erase();
            session.post(job, null);
        }
    }

    @Override public void cancel() {
        generation++;
        if (current != null) current.clearPending();
    }

    @Override public void stop() {
        Session previous = current;
        current = null;
        if (previous != null) previous.close();
    }

    private static final class Job {
        final short[] pcm;
        final Callback callback;
        final int generation;

        Job(short[] pcm, Callback callback, int generation) {
            this.pcm = pcm;
            this.callback = callback;
            this.generation = generation;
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
            clearPending();
        }

        synchronized void clearPending() {
            Job pending = queue.poll();
            if (pending != null) pending.erase();
        }

        void post(Job job, final double[] scores) {
            if (closed) return;
            int token = job.generation;
            Callback callback = job.callback;
            app.postRunnable(() -> {
                if (current != this || generation != token) return;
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
                    post(task, scores);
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
                    post(pending, null);
                }
                if (task != null) post(task, null);
            } finally {
                if (task != null) task.erase();
            }
        }
    }
}
