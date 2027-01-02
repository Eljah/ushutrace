package ru.eljah.ushu.web;

import com.google.gwt.core.client.JavaScriptObject;
import ru.eljah.ushu.voice.PhraseEngine;

/** Dedicated worker so the five GRU evaluations never run on the render thread. */
final class BrowserPhraseEngine implements PhraseEngine {
    private JavaScriptObject worker;
    private Callback callback;
    private boolean loaded, broken;
    private int sequence;

    public void start() {
        if (worker != null && !broken) return;
        stop();
        worker = open(PhraseEngine.CLASSES);
        if (worker == null) broken = true;
    }
    public boolean ready() { return loaded && !broken; }
    public boolean failed() { return broken; }

    public void submit(short[] pcm, int n, Callback callback) {
        if (!ready() || this.callback != null || n <= 0 || n > pcm.length)
            throw new IllegalStateException();
        this.callback = callback;
        send(worker, pcm, n, ++sequence);
    }

    public void cancel() {
        ++sequence;
        callback = null;
    }

    public void stop() {
        cancel();
        if (worker != null) terminate(worker);
        worker = null;
        broken = loaded = false;
    }

    private void receive(JavaScriptObject origin, int state, int id, JavaScriptObject data) {
        if (worker != origin) return;
        if (state == 1) { loaded = true; return; }
        if (id != 0 && id != sequence) return;
        Callback target = callback;
        callback = null;
        if (state < 0 || target == null) {
            broken = true;
            if (target != null) target.failed();
            return;
        }
        double[] scores = new double[PhraseEngine.CLASSES];
        copy(data, scores);
        target.scores(scores);
    }

    private native JavaScriptObject open(int classes) /*-{
        var owner = this;
        try {
            var w = new $wnd.Worker('voice/recognizer.js?v=fleet20');
            var deliver = $entry(function(state, id, data) {
                owner.@ru.eljah.ushu.web.BrowserPhraseEngine::receive(Lcom/google/gwt/core/client/JavaScriptObject;IILcom/google/gwt/core/client/JavaScriptObject;)(w,state,id,data);
            });
            w.onmessage = function(event) {
                var m = event.data || {};
                if (m.ready) deliver(1, 0, null);
                else if (m.scores && m.scores.length === classes) deliver(0, m.id, m.scores);
                else deliver(-1, m.id || 0, null);
            };
            w.onerror = w.onmessageerror = function() { deliver(-1, 0, null); };
            return w;
        } catch (e) { return null; }
    }-*/;

    private static native void send(JavaScriptObject w, short[] pcm, int n, int id) /*-{
        var samples = new $wnd.Int16Array(n);
        for (var i = 0; i < n; i++) samples[i] = pcm[i];
        w.postMessage({pcm:samples,id:id},[samples.buffer]);
    }-*/;
    private static native void copy(JavaScriptObject data, double[] dest) /*-{
        for (var i = 0; i < dest.length; i++) dest[i] = data[i];
    }-*/;
    private static native void terminate(JavaScriptObject w) /*-{
        w.onmessage = w.onerror = w.onmessageerror = null;
        w.terminate();
    }-*/;
}
