package ru.eljah.ushu.desktop;

import com.badlogic.gdx.Gdx;
import ru.eljah.ushu.OnlineMatch;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** All game callbacks, including reconnects, belong to the render thread. */
public final class DesktopSocket implements OnlineMatch.Socket {
    private final URI endpoint;
    private final HttpClient http=HttpClient.newHttpClient();
    private Session session;
    private WebSocket socket;
    private CompletableFuture<?> sends;

    public DesktopSocket(String url){endpoint=URI.create(url);}

    @Override public void open(OnlineMatch match){
        close();
        Session next=session=new Session(match);
        sends=CompletableFuture.completedFuture(null);
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
            .buildAsync(endpoint,next).whenComplete((ws,error)->{if(error!=null)next.failed();});
    }

    @Override public void close(){
        session=null;
        if(socket!=null)socket.abort();
        socket=null;
    }

    @Override public void send(byte[] data){
        if(socket==null)return;
        Session sender=session;
        WebSocket ws=socket;
        sends=sends.thenCompose(ignored->ws.sendBinary(ByteBuffer.wrap(data),true))
            .whenComplete((ignored,error)->{if(error!=null)sender.failed();});
    }

    private final class Session implements WebSocket.Listener {
        final OnlineMatch match;
        final ByteArrayOutputStream frame=new ByteArrayOutputStream();
        Session(OnlineMatch match){this.match=match;}
        void failed(){
            Gdx.app.postRunnable(()->{
                if(session==this){close();match.disconnected();}
            });
        }
        @Override public void onOpen(WebSocket ws){
            Gdx.app.postRunnable(()->{
                if(session!=this){ws.abort();return;}
                socket=ws;
                match.connect();
                ws.request(1);
            });
        }
        @Override public CompletionStage<?> onBinary(WebSocket ws,ByteBuffer data,boolean last){
            if(frame.size()+data.remaining()>49152){ws.abort();failed();return null;}
            while(data.hasRemaining())frame.write(data.get());
            if(last){
                byte[] bytes=frame.toByteArray();
                frame.reset();
                Gdx.app.postRunnable(()->{
                    if(session==this){match.receive(bytes);ws.request(1);}
                });
            }else ws.request(1);
            return null;
        }
        @Override public CompletionStage<?> onClose(WebSocket ws,int code,String reason){failed();return null;}
        @Override public void onError(WebSocket ws,Throwable error){failed();}
    }
}
