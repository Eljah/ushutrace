package ru.eljah.ushu.web;

import com.google.gwt.core.client.JavaScriptObject;
import ru.eljah.ushu.OnlineMatch;

/** Binary WebSocket. Discard callbacks from a replaced or closed connection. */
final class BrowserSocket implements OnlineMatch.Socket {
    private final String url;
    private JavaScriptObject socket;
    private OnlineMatch match;

    BrowserSocket(String url){this.url=url;}
    @Override public void open(OnlineMatch client){
        close();
        match=client;
        socket=start(url);
        if(socket==null)client.error="address";
    }
    @Override public void close(){
        if(socket!=null)stop(socket);
        socket=null;
    }
    @Override public void send(byte[] data){
        if(socket!=null)write(socket,data);
    }
    private void connected(){match.connect();}
    private void disconnected(){socket=null;match.disconnected();}
    private void receive(byte[] data){match.receive(data);}
    private static byte[] buffer(int size){return new byte[size];}
    private native JavaScriptObject start(String url) /*-{
        var owner=this, ws;
        try {
            ws=new $wnd.WebSocket(url);
        } catch (e) { return null; }
        ws.binaryType='arraybuffer';
        ws.onopen=$entry(function(){
            owner.@ru.eljah.ushu.web.BrowserSocket::connected()();
        });
        ws.onmessage=$entry(function(e){
            if(!e.data || typeof e.data.byteLength!=='number'||e.data.byteLength>49152){
                ws.close(); return;
            }
            var a=new $wnd.Int8Array(e.data);
            var b=@ru.eljah.ushu.web.BrowserSocket::buffer(I)(a.length);
            for(var i=0;i<a.length;i++)b[i]=a[i];
            owner.@ru.eljah.ushu.web.BrowserSocket::receive([B)(b);
        });
        ws.onclose=$entry(function(){
            owner.@ru.eljah.ushu.web.BrowserSocket::disconnected()();
        });
        return ws;
    }-*/;
    private static native void write(JavaScriptObject ws,byte[] data) /*-{
        if(ws.readyState!==1)return;
        if(ws.bufferedAmount>262144){ws.close();return;}
        var a=new $wnd.Uint8Array(data.length);
        for(var i=0;i<data.length;i++)a[i]=data[i];
        ws.send(a.buffer);
    }-*/;
    private static native void stop(JavaScriptObject ws) /*-{
        ws.onmessage=ws.onclose=ws.onopen=null;
        ws.close();
    }-*/;
}
