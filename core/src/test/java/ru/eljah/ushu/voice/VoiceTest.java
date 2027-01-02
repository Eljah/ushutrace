package ru.eljah.ushu.voice;

import org.junit.Test;
import com.badlogic.gdx.Preferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class VoiceTest {
    private static final String[] TEAM = {"Ләйсән", "Булат", "Аня", "Егор", "Илдар", "Зилә"};

    private static final class Input implements Microphone {
        Listener receiver;
        @Override public void start(Listener listener) { receiver = listener; }
        @Override public void stop() { receiver = null; }
    }

    private final Input input = new Input();
    private final Voice voice = new Voice(input, null);

    @Test public void eachPaddlerAndGroupHasThreeDistinctPaddleCommands() {
        voice.setNames(TEAM);
        assertEquals(18, Voice.DUCK);
        assertEquals(19, Voice.REVERSE);
        assertEquals(28, Voice.RUDDER);
        assertEquals(31, Voice.COUNT);
        for (int group = 0; group < 9; group++) {
            int forward = group * 2, brace = forward + 1, reverse = Voice.REVERSE + group;
            for (int id : new int[]{forward, brace, reverse}) {
                assertEquals(group, Voice.target(id));
                assertEquals(id == brace, Voice.brace(id));
                assertEquals(id == reverse, Voice.reverse(id));
                assertFalse(Voice.rudder(id));
            }
            assertTrue(voice.label(forward).endsWith(" алга"));
            assertTrue(voice.label(brace).endsWith(" табан"));
            assertTrue(voice.label(reverse).endsWith(" артка"));
            assertNotEquals(voice.meaning(reverse), voice.meaning(brace));
        }
        assertEquals("барыгыз артка", voice.displayPhrase(Voice.REVERSE + 8));
        assertEquals("Все гребцы · табан", voice.meaning(17));
        assertEquals("Все гребцы назад", voice.meaning(Voice.REVERSE + 8));
        String[] rudder={"суллар руль","уңнар руль","руль"};
        for (int i=0; i<rudder.length; i++) {
            int id=Voice.RUDDER+i;
            assertEquals(rudder[i],voice.label(id));
            assertTrue(Voice.rudder(id));
            assertEquals(6+i,Voice.target(id));
            assertFalse(Voice.brace(id));
            assertFalse(Voice.reverse(id));
        }
        assertEquals("тарак", voice.label(Voice.DUCK));
        for (int id : new int[]{-1, Voice.DUCK, Voice.COUNT}) {
            assertEquals(-1, Voice.target(id));
            assertFalse(Voice.brace(id));
            assertFalse(Voice.reverse(id));
            assertFalse(Voice.rudder(id));
        }
    }

    // Two artificial modulated sounds, deliberately sent in blocks not aligned to VAD.
    private int play(int first, int second, int samples, double gain) {
        short[] data = new short[samples + 8000];
        for (int i = 0; i < samples; i++) {
            double t = i/(double)samples;
            double envelope = .6 - .4*Math.cos(8*Math.PI*t);
            double phase = 2*Math.PI*i*(t < .48 ? first : second)/16000;
            data[i+3200] = (short)(gain * envelope * (Math.sin(phase) + .3*Math.cos(2*phase)));
        }
        short[] chunk = new short[1177];
        for (int i = 0; i < data.length; i+=chunk.length) {
            int n = Math.min(chunk.length, data.length-i);
            System.arraycopy(data, i, chunk, 0, n);
            input.receiver.samples(chunk, n);
        }
        return voice.update();
    }

    @Test public void rightBankTemplatesSurviveSpellingChangeAndStayCleared() {
        Map<String, String> values = new HashMap<>();
        String template = Features.encode(new byte[13 * 16]);
        values.put("уңлар алга", template);
        values.put("уңлар табан", template);
        values.put("уңнар артка", template);
        values.put("Булат артка", template);
        values.put("Иелегез!", template);
        Preferences prefs = (Preferences) Proxy.newProxyInstance(
                Preferences.class.getClassLoader(), new Class<?>[]{Preferences.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "contains": return values.containsKey(args[0]);
                        case "getString": return values.getOrDefault(args[0], (String)args[1]);
                        case "putString": values.put((String)args[0], (String)args[1]); return proxy;
                        case "flush": return null;
                        default: throw new AssertionError(method);
                    }
                });
        Voice saved = new Voice(input, prefs);
        assertEquals("уңнар алга", saved.displayPhrase(14));
        assertEquals("уңнар табан", saved.label(15));
        assertTrue(saved.trained(14));
        assertTrue(saved.trained(15));
        assertTrue(saved.trained(Voice.REVERSE + 7));
        assertTrue(saved.trained(Voice.DUCK));
        assertEquals("тарак", saved.label(Voice.DUCK));
        saved.setNames(TEAM);
        assertTrue(saved.trained(Voice.REVERSE + 1));
        saved.clear(14);
        saved.clear(Voice.REVERSE + 1);
        Voice restored = new Voice(input, prefs);
        restored.setNames(TEAM);
        assertFalse(restored.trained(14));
        assertTrue(restored.trained(15));
        assertTrue(restored.trained(Voice.REVERSE + 7));
        assertFalse(restored.trained(Voice.REVERSE + 1));
        assertEquals(template,values.get("Иелегез!"));
        assertFalse(values.containsKey("тарак"));
    }

    @Test public void reverseAndBraceRecordingsFollowTheSamePersonAfterSwap() {
        voice.setNames(TEAM);
        voice.train(1);
        assertEquals(-1, play(610, 1450, 11200, 8000));
        voice.train(Voice.REVERSE);
        assertEquals(-1, play(2400, 410, 11200, 8000));
        voice.setNames(new String[]{"Булат", "Ләйсән", "Аня", "Егор", "Илдар", "Зилә"});
        assertFalse(voice.trained(Voice.REVERSE));
        assertEquals("Ләйсән артка", voice.label(Voice.REVERSE + 1));
        voice.listen();
        assertEquals(3, play(610, 1450, 11200, 8000));
        assertEquals(voice.meaning(3), voice.displayStatus());
        assertEquals(Voice.REVERSE + 1, play(2400, 410, 11200, 8000));
        assertEquals(voice.meaning(Voice.REVERSE + 1), voice.displayStatus());
    }

    @Test public void trainsOnlyOnRequestAndFollowsNameAfterSwap() {
        voice.setNames(TEAM);
        assertEquals("уңнар алга", voice.label(14));
        assertEquals("суллар табан", voice.label(13));
        assertEquals("барыгыз табан", voice.label(17));
        assertEquals("Ләйсән алга", voice.label(0));
        voice.listen();
        assertFalse(voice.active());
        assertNull(input.receiver);
        voice.train(0);
        assertEquals(-1, play(610, 1450, 11200, 8000));
        assertTrue(voice.trained(0));
        assertNull(input.receiver);
        voice.train(13);
        assertEquals(-1, play(2400, 410, 11200, 8000));
        voice.setNames(new String[]{"Булат", "Ләйсән", "Аня", "Егор", "Илдар", "Зилә"});
        assertEquals(2, voice.count());
        assertFalse(voice.trained(0));
        assertTrue(voice.trained(2));
        voice.listen();
        assertEquals(2, play(610, 1450, 11800, 5300));
        assertEquals(13, play(2400, 410, 11200, 8000));
        assertEquals(-1, voice.update());
        int nearest=play(1000, 3800, 11200, 8000);
        assertTrue(nearest==2 || nearest==13);
        voice.clear(2);
        assertFalse(voice.active());
        assertEquals(1, voice.count());
    }

    @Test public void tiesResolveToFirstTrainedCommandAndStaleCallbacksAreIgnored() {
        voice.train(12);
        Microphone.Listener late = input.receiver;
        play(400, 910, 9600, 5000);
        voice.train(14);
        play(400, 910, 9600, 5000);
        voice.listen();
        late.error("stale");
        late.samples(new short[1024], 1024);
        assertEquals(12, play(400, 910, 9600, 5000));
        assertTrue(voice.listening());
        input.receiver.error("Нет доступа");
        assertEquals(-1, voice.update());
        assertFalse(voice.active());
        assertEquals("Нет доступа", voice.status());
    }

    @Test public void silenceAndClicksNeverCreateTemplates() {
        voice.train(12);
        assertEquals(-1, play(410, 1700, 1280, 5000));
        short[] silence = new short[16000];
        for (int i = 0; i < 9 && voice.active(); i++) {
            input.receiver.samples(silence, silence.length);
            assertEquals(-1, voice.update());
        }
        assertEquals(0, voice.count());
        assertFalse(voice.active());
    }

    @Test public void boundedTemplatesSurvivePreferenceEncoding() {
        Features features = new Features();
        byte[] data = new byte[13*74];
        for (int i = 0; i < data.length; i++) data[i] = (byte)(i*19);
        assertArrayEquals(data, Features.decode(Features.encode(data)));
        assertNull(Features.decode("????"));
        assertNull(Features.decode("aA=="));
        assertEquals(0, features.distance(data, data), 1e-6);
        double cost=features.distance(data, new byte[13*32]);
        assertTrue(Double.isFinite(cost));
        // Even a very different speaking rate must use the best trained command.
        assertTrue(Double.isFinite(features.distance(new byte[13*12], new byte[13*255])));
        assertEquals(cost, features.distance(data, new byte[13*32]), 1e-9);
    }

    @Test public void everySpokenPhraseUpdatesTemplateStrokeDynamics() {
        voice.train(12);
        play(610, 1450, 11200, 8000);
        assertEquals(0, voice.phraseSeconds(), 0);
        assertEquals(1, voice.strokeSpeed(), 0);
        voice.listen();
        assertEquals(12, play(610, 1450, 11200, 2000));
        double quiet = voice.strokeSpeed();
        assertTrue(quiet < 1);
        assertEquals(.7, voice.phraseSeconds(), 1e-9);
        assertEquals(12, play(2400, 410, 9920, 12000));
        assertTrue(voice.strokeSpeed()>quiet);
        assertEquals(.62, voice.phraseSeconds(), 1e-9);
        assertEquals(12, play(610, 1450, 11840, 12000));
        assertTrue(voice.strokeSpeed() > 1);
        assertEquals(.74, voice.phraseSeconds(), 1e-9);
        voice.stop();
        assertEquals(0, voice.phraseSeconds(), 0);
        assertEquals(1, voice.strokeSpeed(), 0);
    }
}
