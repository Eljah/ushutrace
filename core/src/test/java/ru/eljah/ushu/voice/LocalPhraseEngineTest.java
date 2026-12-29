package ru.eljah.ushu.voice;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalPhraseEngineTest {
    private final Files originalFiles = Gdx.files;
    private final Application originalApp = Gdx.app;
    private final Thread game = Thread.currentThread();
    private final LocalPhraseEngine engine = new LocalPhraseEngine();
    private final BlockingQueue<Runnable> posted = new LinkedBlockingQueue<>();
    private boolean error;
    private double[] result;

    private final PhraseEngine.Callback callback = new PhraseEngine.Callback() {
        @Override public void scores(double[] values) { result = values; }
        @Override public void failed() { error = true; }
    };

    @Before public void platform() {
        Gdx.files = (Files) Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> {
                if (!method.getName().equals("internal")) throw new AssertionError(method);
                assertNotSame(game, Thread.currentThread());
                return new FileHandle("src/main/resources/" + args[0]);
            });
        Gdx.app = (Application) Proxy.newProxyInstance(Application.class.getClassLoader(), new Class<?>[]{Application.class},
            (proxy, method, args) -> {
                if (!method.getName().equals("postRunnable")) throw new AssertionError(method);
                assertNotSame(game, Thread.currentThread());
                posted.add((Runnable) args[0]);
                return null;
            });
    }

    @After public void cleanup() {
        engine.stop();
        Gdx.files = originalFiles;
        Gdx.app = originalApp;
    }

    private Runnable delivery() throws InterruptedException {
        Runnable next = posted.poll(10, TimeUnit.SECONDS);
        assertNotNull("Expected a result on the game thread", next);
        return next;
    }

    @Test public void matchesLabScoresOnFixedSignalAndCopiesInput() throws InterruptedException {
        // Fixed PCM ramp with leading/trailing silence and a partial last hop.
        // Golden scores from voice-lab PhraseTable in fused mode with all 26 calls.
        short[] input = new short[18000];
        for (int i = 702; i < 14117; i++)
            input[i] = (short) ((i * (i < 5000 ? 293 : 411)) % 24000 - 12000);
        Arrays.fill(input, 16423, input.length, (short) 32767);
        engine.start();
        engine.submit(input, 16423, callback);
        Arrays.fill(input, (short) 0);
        Runnable done = delivery();
        assertTrue(engine.ready());
        assertNull(result);
        done.run();
        assertFalse(error);
        assertArrayEquals(new double[]{
            -18.789353, -20.313742, -15.626009, -17.637795, -12.201514, -14.737463,
            -20.231749, -23.106430, -18.146284, -20.841629, -17.337831, -20.436685,
            -13.423115, -16.156083, -15.785282, -17.521614, -10.719012, -11.715670,
            -19.923497, -22.697004, -14.776659, -16.525365, -17.231681, -19.027545,
            -10.705325, -13.782857
        }, result, 1e-3);
    }

    @Test public void staleDeliveryCannotReachNextSession() throws InterruptedException {
        engine.start();
        engine.submit(new short[16000], 16000, callback);
        Runnable stale = delivery();
        engine.stop();
        assertFalse(engine.ready());
        engine.start();
        stale.run();
        assertNull(result);
        assertFalse(error);
        engine.submit(new short[16000], 16000, callback);
        delivery().run();
        assertFalse(error);
        assertEquals(26, result.length);
        for (double x : result) assertEquals(-1e9, x, 0);
    }

    @Test public void missingAssetsFailAndRestartRecovers() throws InterruptedException {
        Files working = Gdx.files;
        Gdx.files = (Files) Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> { throw new IllegalStateException("Unreadable model"); });
        engine.start();
        engine.submit(new short[16000], 16000, callback);
        delivery().run();
        assertTrue(error);
        assertTrue(engine.failed());
        assertFalse(engine.ready());
        Gdx.files = working;
        error = false;
        engine.start();
        engine.submit(new short[16000], 16000, callback);
        delivery().run();
        assertFalse(error);
        assertFalse(engine.failed());
        assertTrue(engine.ready());
    }
}
