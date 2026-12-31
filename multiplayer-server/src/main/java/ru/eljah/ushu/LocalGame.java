package ru.eljah.ushu;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Run one copy of the web client and its authoritative server from a local distribution. */
public final class LocalGame implements AutoCloseable {
    private final ZipFile web;
    private final MatchServer matches;
    private final HttpServer http;
    private final ExecutorService workers=Executors.newFixedThreadPool(4);
    private final byte[] menu;

    LocalGame(Path home,String bind,int httpPort,int matchPort) throws IOException {
        web=new ZipFile(home.resolve("web.zip").toFile());
        try{
            ZipEntry index=web.getEntry("index.html");
            if(index==null||index.isDirectory())throw new IOException("Missing index.html at root of web.zip");
            matches=new MatchServer(bind,matchPort,home.resolve("matches"),Integer.getInteger("ushu.rooms",8));
            try{
                menu=menu(matches.port()).getBytes(StandardCharsets.UTF_8);
                http=HttpServer.create(new InetSocketAddress(bind,httpPort),0);
                http.createContext("/",this::serve);
                http.setExecutor(workers);
                http.start();
            }catch(IOException|RuntimeException failure){
                matches.close();
                throw failure;
            }
        }catch(IOException|RuntimeException failure){
            web.close();
            throw failure;
        }
    }

    int httpPort(){return http.getAddress().getPort();}
    int matchPort(){return matches.port();}

    @Override public void close() throws IOException {
        http.stop(0);
        workers.shutdownNow();
        try{matches.close();}finally{web.close();}
    }

    // A request only ever names a member of web.zip, never a file under home.
    private ZipEntry resource(String path){
        if(!path.startsWith("/")||path.contains("\\")||path.contains("//"))return null;
        String name=path.substring(1);
        if(name.isEmpty()||name.endsWith("/"))name+="index.html";
        for(String part:name.toLowerCase(Locale.ROOT).split("/")){
            if(part.startsWith(".")||part.equals("web-inf")||part.equals("meta-inf")||
               part.equals("matches")||part.endsWith(".race")||part.endsWith(".log"))return null;
        }
        ZipEntry entry=web.getEntry(name);
        return entry==null||entry.isDirectory()?null:entry;
    }

    private static String mime(String name){
        return switch(name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT)){
            case "html" -> "text/html; charset=utf-8";
            case "js" -> "text/javascript; charset=utf-8";
            case "css" -> "text/css; charset=utf-8";
            case "txt","labels","fnt","vert","frag","glsl" -> "text/plain; charset=utf-8";
            case "csv" -> "text/csv; charset=utf-8";
            case "json" -> "application/json";
            case "svg" -> "image/svg+xml";
            case "jpg","jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "mp3" -> "audio/mpeg";
            case "mp4" -> "video/mp4";
            case "zip" -> "application/zip";
            case "wasm" -> "application/wasm";
            default -> "application/octet-stream";
        };
    }

    private void serve(HttpExchange request) throws IOException {
        try(request){
            boolean head=request.getRequestMethod().equals("HEAD");
            var headers=request.getResponseHeaders();
            if(!head&&!request.getRequestMethod().equals("GET")){
                headers.set("Allow","GET, HEAD");
                request.sendResponseHeaders(405,-1);
                return;
            }
            String path=request.getRequestURI().getPath();
            boolean play=path.equals("/play")||path.equals("/play/");
            ZipEntry entry=play?null:resource(path);
            if(!play&&entry==null){
                request.sendResponseHeaders(404,-1);
                return;
            }
            long size=play?menu.length:entry.getSize();
            headers.set("Content-Type",mime(play?"play.html":entry.getName()));
            headers.set("X-Content-Type-Options","nosniff");
            headers.set("Cache-Control","no-cache");
            headers.set("Content-Length",Long.toString(size));
            request.sendResponseHeaders(200,head||size==0?-1:size);
            if(head||size==0)return;
            if(play)request.getResponseBody().write(menu);
            else try(var in=web.getInputStream(entry)){in.transferTo(request.getResponseBody());}
        }
    }

    public static void main(String[] args) throws Exception {
        Path jar=Path.of(LocalGame.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path home=Files.isDirectory(jar)?Path.of("."):jar.getParent();
        String bind=System.getProperty("ushu.bind","127.0.0.1");
        LocalGame game=new LocalGame(home,bind,8080,8765);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            try{game.close();}catch(IOException e){e.printStackTrace();}
        }));
        String host=game.http.getAddress().getAddress().isAnyLocalAddress()?"127.0.0.1":bind;
        if(host.contains(":")&&!host.startsWith("["))host="["+host+"]";
        System.out.println("Play at http://"+host+":"+game.httpPort()+"/play");
        System.out.println("WebSocket ws://"+host+":"+game.matchPort()+"/match");
    }

    private static String menu(int port){
        StringBuilder modes=new StringBuilder();
        for(int i=0;i<Fleet.KEYS.length;i++){
            modes.append("<option value=\"").append(Fleet.KEYS[i]).append("\">")
                 .append(Fleet.TITLES[i]).append("</option>");
        }
        // As in FleetSetup, links count opponents and the menu counts all boats.
        StringBuilder sizes=new StringBuilder();
        for(int bots=1;bots<=FleetSetup.MAX_BOTS;bots++){
            sizes.append("<option value=\"").append(bots).append("\"");
            if(bots==3)sizes.append(" selected");
            sizes.append(">").append(bots+1).append("</option>");
        }
        return """
            <!doctype html>
            <html lang="ru"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>ÜšütRace · Сетевая игра</title>
            <link rel="icon" href="/ushut.svg">
            <style>
            *{box-sizing:border-box}
            body{margin:0;color:#fff7df;background:#09292c;font:16px/1.4 system-ui,sans-serif;
              min-height:100vh;display:grid;place-items:center;padding:16px}
            main{max-width:490px;width:100%;background:#12393b;border-radius:18px;overflow:hidden}
            header{background:linear-gradient(90deg,#08292ce8,transparent),url(/journey/start-small.webp) center 56%/cover;
              padding:25px 24px;color:#ffc567;font-weight:bold;letter-spacing:.05em}
            h1{color:#fff7df;font-size:26px;letter-spacing:0;margin:0;text-shadow:0 1px 6px #08292c}
            form{display:grid;gap:15px;padding:20px 24px}
            .pair{display:grid;grid-template-columns:1fr 1fr;gap:12px}
            label{display:grid;gap:5px;font-size:14px;font-weight:600;min-width:0}
            select,input,button{font:16px system-ui;color:inherit;border:1px solid #518181;border-radius:8px;
              width:100%;min-width:0;background:#0b2e30;padding:10px 12px}
            button{cursor:pointer;font-weight:bold;background:#255657}
            button:hover{filter:brightness(1.14)}
            button[type=submit]{background:#ffbe55;border-color:#ffbe55;color:#122f30}
            small,p{color:#b9d5ce;font-size:13px;font-weight:400;margin:0}
            #link{color:#d4eee8;font-size:14px}
            #note{color:#ffda91}
            @media(max-width:400px){form,header{padding:16px}.pair{gap:7px}}
            </style>
            <main>
            <header>ÜšütRace<h1>Сетевая игра</h1></header>
            <form id="setup">
              <label>Комната
                <input name="room" required maxlength="32" pattern="[a-zA-Z0-9_\\-]{1,32}"
                  autocapitalize="none" spellcheck="false" title="Латинские буквы, цифры, дефис и подчёркивание">
                <small>До 32 символов. Латинские буквы, цифры, дефис и подчёркивание.</small>
              </label>
              <label>Маршрут<select name="mode">@modes@<option value="tour">Три дня на Юшуте</option></select></label>
              <div class="pair">
                <label>Всего команд<select name="bots">@sizes@</select></label>
                <label>Язык игры<select name="lang"><option value="ru">Русский</option><option value="mhr">Марий</option>
                  <option value="tt">Татарча</option><option value="en">English</option></select></label>
              </div>
              <p>Первый капитан создаёт комнату. Остальные входят по ссылке или выбирают ту же комнату, маршрут и число соперников.</p>
              <button type="submit">Создать комнату или войти</button>
              <label>Ссылка для товарища<input id="link" readonly></label>
              <button type="button" id="copy">Скопировать ссылку</button>
              <p id="status" role="status" hidden></p>
              <p id="note" hidden>Эта ссылка работает только здесь. Для игры по сети откройте /play по сетевому адресу компьютера.</p>
            </form>
            </main>
            <script>
            const form=document.querySelector('#setup'), link=document.querySelector('#link');
            const copy=document.querySelector('#copy'), message=document.querySelector('#status');
            const params=new URLSearchParams(location.search);
            const socket='ws://'+location.hostname+':@port@/match';
            document.querySelector('#note').hidden=!['localhost','127.0.0.1','[::1]'].includes(location.hostname);
            for(const input of form.querySelectorAll('select')){
              if([...input.options].some(o=>o.value===params.get(input.name)))input.value=params.get(input.name);
            }
            form.elements.room.value=params.get('room')||'river-'+crypto.getRandomValues(new Uint32Array(1))[0].toString(36);
            function update(){
              message.hidden=true;
              copy.disabled=!form.checkValidity();
              const {mode,bots,room,lang}=form.elements;
              const query=new URLSearchParams({view:'fleet',mode:mode.value,bots:bots.value,lang:lang.value,server:socket,room:room.value});
              link.value=copy.disabled?'':location.origin+'/?'+query;
            }
            form.addEventListener('input',update);
            form.addEventListener('submit',event=>{event.preventDefault();update();if(link.value)location.assign(link.value)});
            link.onclick=()=>link.select();
            copy.onclick=async()=>{
              let ok=false;
              try{await navigator.clipboard.writeText(link.value);ok=true}
              catch(e){link.focus();link.select();try{ok=document.execCommand('copy')}catch(ignored){}}
              message.textContent=ok?'Ссылка скопирована':'Скопируйте выделенную ссылку вручную';
              message.hidden=false;
            };
            update();
            </script></html>
            """.replace("@modes@",modes).replace("@sizes@",sizes).replace("@port@",Integer.toString(port));
    }
}
