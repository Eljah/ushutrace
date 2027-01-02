package ru.eljah.ushu.voice;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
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
    private final java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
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
                reads.incrementAndGet();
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
        // Golden scores from the frozen GRUs plus the action layer, including the partial final hop.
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
            -8.643192, -10.352809, -4.577019, -6.300422, -6.529735, -7.920891,
            -10.901926, -13.400821, -5.929489, -9.870928, -7.947732, -11.458596,
            -5.583627, -9.706923, -11.490961, -12.200327, -1.635782, -4.170060,
            -10.252976, -11.838772, -7.062991, -8.648027, -3.202672, -5.187123,
            -2.955692, -6.046118, -8.995981, -6.051370, -6.304504, -10.490026,
            -6.694892, -8.097309, -7.714626, -11.020262, -3.087812, -9.008062,
            -7.365314, -3.191744, -1.558753, -1.205535, -2.053951, -3.574438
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
        assertEquals(PhraseEngine.CLASSES, result.length);
        for (double x : result) assertEquals(-1e9, x, 0);
    }

    @Test public void cancellationKeepsLoadedWeightsAndDiscardsPostedResults() throws InterruptedException {
        engine.start();
        engine.start();
        engine.submit(new short[16000],16000,callback);
        Runnable stale=delivery();
        engine.cancel();
        assertTrue(engine.ready());
        engine.start();
        stale.run();
        assertNull(result);
        engine.submit(new short[16000],16000,callback);
        delivery().run();
        assertNotNull(result);
        assertFalse(error);
        assertEquals(7,reads.get());
    }

    @Test public void missingAssetsFailAndRestartRecovers() throws InterruptedException {
        Files working = Gdx.files;
        CountDownLatch queued = new CountDownLatch(1);
        Gdx.files = (Files) Proxy.newProxyInstance(Files.class.getClassLoader(), new Class<?>[]{Files.class},
            (proxy, method, args) -> {
                // Exercise the queued job failure even if the loading thread starts first.
                if (!queued.await(5,TimeUnit.SECONDS)) throw new AssertionError("No job submitted");
                throw new IllegalStateException("Unreadable model");
            });
        engine.start();
        engine.submit(new short[16000], 16000, callback);
        queued.countDown();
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
