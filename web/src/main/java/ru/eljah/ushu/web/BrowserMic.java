package ru.eljah.ushu.web;

import com.google.gwt.core.client.JavaScriptObject;
import com.google.gwt.core.client.GWT;
import com.google.gwt.resources.client.ClientBundle;
import com.google.gwt.resources.client.TextResource;
import ru.eljah.ushu.voice.Microphone;
import ru.eljah.ushu.voice.Headset;

/** The worklet and all recognition run locally. Never use browser speech APIs. */
final class BrowserMic implements Microphone {
    @Override public boolean headphones(){
        return active!=null&&Headset.named(outputLabel(active));
    }

    private static native String outputLabel(JavaScriptObject session) /*-{
        return session.label();
    }-*/;

    interface AudioCode extends ClientBundle {
        @Source("mic.js") TextResource worklet();
    }
    private static final AudioCode CODE = GWT.create(AudioCode.class);
    private final short[] buffer = new short[320];
    private JavaScriptObject active;
    private Listener listener;

    @Override public void start(Listener next) {
        stop();
        listener = next;
        active = capture(buffer, CODE.worklet().getText());
        if (active == null) fail("Нужны HTTPS и AudioWorklet");
    }

    @Override public void stop() {
        listener = null;
        if (active != null) disconnect(active);
        active = null;
    }

    private void packet() {
        if (listener != null) listener.samples(buffer, buffer.length);
    }

    private void fail(String reason) {
        Listener old = listener;
        stop();
        if (old != null) old.error(reason);
    }

    private static native void disconnect(JavaScriptObject session) /*-{
        session.stop();
    }-*/;

    private native JavaScriptObject capture(short[] buffer, String code) /*-{
        var owner = this, ctx, stream, node, source, moduleUrl, closed = false;
        var devices = $wnd.navigator.mediaDevices;
        if (!devices || !devices.getUserMedia || !$wnd.AudioWorkletNode) return null;
        // LibGDX plays to the default system sink. Other connected outputs and the
        // input label do not establish where the listener hears the game.
        var label = '', generation = 0, timer = 0;
        function inspect() {
            if (closed || !devices.enumerateDevices) return;
            var check = ++generation;
            try {
                devices.enumerateDevices().then(function(list) {
                    if (closed || check !== generation) return;
                    var first = null;
                    for (var i=0; i<list.length; ++i) {
                        var d = list[i];
                        if (d.kind !== 'audiooutput' || d.deviceId === 'communications') continue;
                        if (!first) first = d;
                        if (d.deviceId === 'default') { first = d; break; }
                    }
                    label = first && first.label || '';
                })['catch'](function() { if (check === generation) label = ''; });
            } catch (ignored) { label = ''; }
        }
        function changed() { label = ''; inspect(); }
        function stop() {
            if (closed) return;
            closed = true;
            label = '';
            if (timer) $wnd.clearInterval(timer);
            if (devices.removeEventListener) devices.removeEventListener('devicechange', changed);
            if (node) { node.port.onmessage = null; node.disconnect(); }
            if (source) source.disconnect();
            if (stream) stream.getTracks().forEach(function(t) { t.stop(); });
            if (ctx) ctx.close();
            if (moduleUrl) $wnd.URL.revokeObjectURL(moduleUrl);
        }
        var failure = $entry(function(e) {
            if (!closed) owner.@ru.eljah.ushu.web.BrowserMic::fail(Ljava/lang/String;)(
                e && e.name === 'NotAllowedError' ? 'Разрешите доступ к микрофону' : 'Микрофон недоступен');
        });
        try {
            ctx = new ($wnd.AudioContext || $wnd.webkitAudioContext)();
            if (!ctx.audioWorklet || ctx.sampleRate < 16000) { stop(); return null; }
            ctx.resume()['catch'](failure);
            // Request unlevelled speech. A device may still apply its own gain.
            devices.getUserMedia({audio:{channelCount:1,autoGainControl:{ideal:false}}, video:false}).then(function(input) {
                if (closed) {
                    input.getTracks().forEach(function(t) { t.stop(); });
                    return;
                }
                stream = input;
                // Permission is already granted. Some browsers omit labels or devicechange.
                if (devices.addEventListener) devices.addEventListener('devicechange', changed);
                if (devices.enumerateDevices) timer = $wnd.setInterval(inspect, 3000);
                inspect();
                stream.getAudioTracks()[0].onended = failure;
                moduleUrl = $wnd.URL.createObjectURL(new $wnd.Blob([code], {type:"text/javascript"}));
                return ctx.audioWorklet.addModule(moduleUrl).then(function() {
                    if (closed) return;
                    source = ctx.createMediaStreamSource(stream);
                    node = new $wnd.AudioWorkletNode(ctx, 'ushu-pcm', {channelCount:1,channelCountMode:'explicit'});
                    node.onprocessorerror = failure;
                    node.port.onmessage = $entry(function(e) {
                        if (closed) return;
                        for (var i=0; i<320; ++i) buffer[i] = e.data[i];
                        owner.@ru.eljah.ushu.web.BrowserMic::packet()();
                    });
                    source.connect(node);
                    node.connect(ctx.destination);
                });
            })['catch'](failure);
        } catch (err) {
            stop();
            return null;
        }
        return {stop:stop, label:function() { return label; }};
    }-*/;
}
