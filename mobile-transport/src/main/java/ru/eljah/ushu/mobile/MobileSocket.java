package ru.eljah.ushu.mobile;

import com.badlogic.gdx.Gdx;
import com.neovisionaries.ws.client.*;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import ru.eljah.ushu.OnlineMatch;

/** Android and RoboVM share the binary match transport and render-thread delivery. */
public final class MobileSocket implements OnlineMatch.Socket {
    private final String address;
    private WebSocket active;
    public MobileSocket(String address){this.address=address;}
    @Override public void open(OnlineMatch match){
        close();
        try{
            active=new WebSocketFactory().setConnectionTimeout(8000).createSocket(address);
            active.setMaxPayloadSize(49152).setFrameQueueSize(64).addListener(new WebSocketAdapter(){
                @Override public void onConnected(WebSocket ws,Map<String,List<String>> headers){
                    Gdx.app.postRunnable(()->{if(active==ws)match.connect();});
                }
                @Override public void onBinaryMessage(WebSocket ws,byte[] data){
                    if(data.length>49152){ws.disconnect();return;}
                    Gdx.app.postRunnable(()->{if(active==ws)match.receive(data);});
                }
                private void offline(WebSocket ws){
                    Gdx.app.postRunnable(()->{if(active==ws){active=null;match.disconnected();}});
                }
                @Override public void onConnectError(WebSocket ws,WebSocketException ex){offline(ws);}
                @Override public void onDisconnected(WebSocket ws,WebSocketFrame a,WebSocketFrame b,boolean remote){offline(ws);}
            }).connectAsynchronously();
        }catch(IOException|IllegalArgumentException failure){match.error="address";}
    }
    @Override public void send(byte[] data){if(active!=null)active.sendBinary(data);}
    @Override public void close(){
        WebSocket old=active;
        active=null;
        if(old!=null)old.disconnect();
    }
}
