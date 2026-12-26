package ru.eljah.ushu.hydro;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class MorphTest {
    private static final int N = 81, M = 17, CENTRE = (N / 2) * M + M / 2;
    private final double[] s = new double[N], b = new double[N], k = new double[N], z = new double[N];
    private final double[] left = new double[N], right = new double[N], q = new double[N];

    public MorphTest() {
        for (int i = 0; i < N; i++) {
            s[i] = 5*i;
            z[i] = 125-.00065*s[i];
            b[i] = 16;
            q[i] = 13;
            left[i] = right[i] = Double.NaN;
        }
    }

    private List<Morph.Frame> simulate(int epochs, double[] wood) {
        List<Morph.Frame> frames = new ArrayList<>();
        Morph.run(s, b, k, z, left, right, q, M, epochs, wood, frames::add);
        assertEquals(epochs+1, frames.size());
        return frames;
    }

    private void bends() {
        for (int i = 0; i < N; i++) {
            k[i] = .022*Math.sin(.03*s[i]);
            b[i] += 2*Math.cos(.04*s[i]);
            left[i] = 4+3*Math.cos(.01*s[i]);
            right[i] = 3;
            q[i] = 7+.01*s[i];
        }
    }

    @Test public void checkWaterAndSolidVolumesAfterEveryEpoch() {
        bends();
        var frames = simulate(8, null);
        for (int epoch = 0; epoch < frames.size(); epoch++) {
            var f = frames.get(epoch);
            assertEquals(epoch, f.epoch());
            assertEquals(epoch*1800, f.seconds(), 0);
            assertEquals(z[N-1], f.surface()[N-1], 0);
            assertTrue(f.maxHeadError() < 1e-9);
            assertTrue(f.maxFroude() < 1);
            assertTrue(f.maxFluxError() < 1e-10);
            assertEquals(0, f.limitedTransfers());
            double delta = 0;
            for (int i = 0; i < N; i++) {
                double flux = 0;
                double ds = (i == 0 || i == N-1) ? 2.5 : 5.0;
                for (int j = 0; j < M; j++) {
                    int p = i*M+j;
                    double h = f.depth()[p];
                    assertEquals(Math.max(0, f.surface()[i]-f.bed()[p]), h, 1e-12);
                    assertTrue(f.along()[p] >= 0);
                    assertTrue(Double.isFinite(f.cross()[p]));
                    flux += f.along()[p]*h*b[i]/M;
                    double y = b[i]*((j+.5)/M-.5);
                    double area = ds*b[i]/M*(1-k[i]*y);
                    delta += area*(1-Morph.POROSITY)*(f.bed()[p]-frames.get(0).bed()[p]);
                }
                assertEquals(q[i], flux, 1e-10);
            }
            assertEquals(f.inM3()-f.outM3(), delta, 1e-8);
            assertEquals(f.depositedM3()-f.erodedM3(), delta, 1e-8);
            assertEquals(0, f.residualM3(), 1e-8);
        }
        assertTrue(frames.get(8).erodedM3() > 0);
        assertTrue(frames.get(8).depositedM3() > 0);
        assertNotSame(frames.get(0).bed(), frames.get(8).bed());
    }

    @Test public void mirroredRiverReversesCrossVelocity() {
        bends();
        var a = simulate(3, null).get(3);
        for (int i = 0; i < N; i++) {
            k[i] = -k[i];
            double tmp = left[i];
            left[i] = right[i];
            right[i] = tmp;
        }
        var mirror = simulate(3, null).get(3);
        double fastest = 0;
        for (int i = 0; i < N; i++) {
            for (int j = 0; j < M; j++) {
                int p = i*M+j, rev = i*M+M-1-j;
                assertEquals(a.depth()[p], mirror.depth()[rev], 1e-8);
                assertEquals(a.along()[p], mirror.along()[rev], 1e-8);
                assertEquals(a.cross()[p], -mirror.cross()[rev], 1e-8);
                fastest = Math.max(fastest, Math.abs(a.cross()[p]));
            }
        }
        assertTrue(fastest > .01);
    }

    @Test public void rightBendScoursLeftBank() {
        Arrays.fill(k, .021);
        var frames = simulate(8, null);
        var start = frames.get(0);
        var end = frames.get(8);
        int a = CENTRE-5, b = CENTRE+5;
        assertEquals(start.depth()[a], start.depth()[b], 1e-12);
        assertTrue(start.along()[a] > start.along()[b]);
        assertTrue(end.depth()[a] > end.depth()[b]+.02);
    }

    @Test public void reliefAffectsTheCorrespondingMargin() {
        Arrays.fill(left, 12);
        var f = simulate(0, null).get(0);
        assertTrue(f.depth()[CENTRE-8] > f.depth()[CENTRE+8]);
    }

    @Test public void stillSandAtLowFlowAndSymmetryOnStraightReach() {
        Arrays.fill(q, .03);
        var frames = simulate(3, null);
        var end = frames.get(3);
        assertArrayEquals(frames.get(0).bed(), end.bed(), 0);
        assertEquals(0, end.inM3(), 0);
        assertEquals(0, end.erodedM3(), 0);
        for (int j = 0; j <= M/2; j++) {
            assertEquals(end.along()[CENTRE-j], end.along()[CENTRE+j], 1e-10);
            assertEquals(0, end.cross()[CENTRE-j], 1e-10);
        }
    }

    @Test public void mapObstructionDivertsFlowAndChangesBedWithoutContaminatingGame() {
        double[] wood = new double[N*M];
        Arrays.fill(wood, CENTRE-2, CENTRE+3, .7);
        var atlas = simulate(1, wood);
        var game = simulate(1, null);
        var open = game.get(0);
        var blocked = atlas.get(0);
        assertArrayEquals(open.bed(), blocked.bed(), 0);
        assertTrue(blocked.along()[CENTRE] < open.along()[CENTRE]*.7);
        assertTrue(blocked.along()[CENTRE-4] > open.along()[CENTRE-4]);
        assertTrue(blocked.surface()[N/2-1] > open.surface()[N/2-1]);
        assertTrue(Math.abs(atlas.get(1).bed()[CENTRE]-game.get(1).bed()[CENTRE]) > 1e-5);
        assertArrayEquals(game.get(1).depth(), simulate(1, null).get(1).depth(), 0);
    }

    @Test public void timeStepRefinement() {
        bends();
        var regular = simulate(8, null).get(8);
        Morph.runSteps(s, b, k, z, left, right, q, M, 8, null, 2*Morph.SUBSTEPS, frame -> {
            if (frame.epoch() == 8) {
                assertArrayEquals(regular.depth(), frame.depth(), .001);
                assertArrayEquals(regular.along(), frame.along(), .001);
                assertArrayEquals(regular.cross(), frame.cross(), .001);
            }
        });
    }

    @Test public void rejectsCorruptInput() {
        double[] blocked = new double[N*M];
        blocked[2] = Double.NaN;
        assertThrows(IllegalArgumentException.class, () -> simulate(1, blocked));
        assertThrows(IllegalArgumentException.class, () -> simulate(1, new double[N]));
        b[2] = 0;
        assertThrows(IllegalArgumentException.class, () -> simulate(1, null));
        b[2] = 16;
        s[1] = 0;
        assertThrows(IllegalArgumentException.class, () -> simulate(1, null));
    }
}
