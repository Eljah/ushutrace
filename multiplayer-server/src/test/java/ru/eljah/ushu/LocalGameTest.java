package ru.eljah.ushu;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public final class LocalGameTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private final HttpClient client=HttpClient.newHttpClient();

    private Path site(String... members) throws IOException {
        Path home=temp.newFolder().toPath();
        try(var zip=new ZipOutputStream(Files.newOutputStream(home.resolve("web.zip")))){
            for(String member:members){
                zip.putNextEntry(new ZipEntry(member));
                zip.write(member.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return home;
    }

    private HttpResponse<String> request(LocalGame game,String method,String path) throws Exception {
        URI address=URI.create("http://127.0.0.1:"+game.httpPort()+path);
        HttpRequest req=HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(5))
            .method(method,HttpRequest.BodyPublishers.noBody()).build();
        return client.send(req,HttpResponse.BodyHandlers.ofString());
    }

    @Test public void sharedMenuAndLiveMatch() throws Exception {
        Path home=site("index.html","ushu/ushu.nocache.js","assets/chart.bin","atlas/index.html");
        try(LocalGame app=new LocalGame(home,"127.0.0.1",0,0)){
            String menu=request(app,"GET","/play?lang=en").body();
            for(String key:Fleet.KEYS)assertTrue(menu.contains("value=\""+key+"\""));
            assertTrue(menu.contains("value=\"tour\""));
            assertTrue(menu.contains("Всего команд<select name=\"bots\">"));
            for(int boats=2;boats<=8;boats++){
                String selected=boats==4?" selected":"";
                assertTrue(menu.contains("<option value=\""+(boats-1)+"\""+selected+">"+boats+"</option>"));
            }
            assertTrue(menu.contains(":"+app.matchPort()+"/match"));
            assertEquals("index.html",request(app,"GET","/?view=fleet&mode=jam").body());
            assertEquals("atlas/index.html",request(app,"GET","/atlas/").body());
            var js=request(app,"GET","/ushu/ushu.nocache.js?v=1");
            assertEquals("ushu/ushu.nocache.js",js.body());
            assertTrue(js.headers().firstValue("Content-Type").orElseThrow().startsWith("text/javascript"));
            var head=request(app,"HEAD","/assets/chart.bin");
            assertEquals(200,head.statusCode());
            assertEquals("",head.body());
            assertEquals("assets/chart.bin".length(),head.headers().firstValueAsLong("Content-Length").orElseThrow());
            try(MatchProbe player=new MatchProbe(app.matchPort(),"room_1",Fleet.JAM,7)){
                long until=System.nanoTime()+15_000_000_000L;
                while(!player.game.ready()&&System.nanoTime()<until){
                    player.poll();
                    assertNull(player.game.error);
                    Thread.sleep(5);
                }
                assertTrue(player.game.ready());
                assertTrue(Files.isRegularFile(home.resolve("matches/room_1.race")));
                assertEquals(404,request(app,"GET","/matches/room_1.race").statusCode());
            }
        }
    }

    @Test public void onlyPublicZipMembersAreServed() throws Exception {
        Path home=site("index.html","WEB-INF/test","web-inf/test","assets/WEB-INF/x","matches/list",
            "old.race","file.log","../x","META-INF/keys");
        Files.writeString(home.resolve("private.txt"),"private");
        try(LocalGame app=new LocalGame(home,"127.0.0.1",0,0)){
            for(String url:new String[]{"/WEB-INF/test","/web-inf/test","/WEB%2dINF/test","/assets/WEB-INF/x",
                "/old.race","/matches/list","/file.log","/web.zip","/private.txt","/%2e%2e/x","/META-INF/keys"}){
                assertEquals(url,404,request(app,"GET",url).statusCode());
            }
            assertEquals(405,request(app,"POST","/play").statusCode());
        }
    }

    @Test public void requiresIndexAtArchiveRoot() throws IOException {
        Path home=site("nested/index.html");
        assertThrows(IOException.class,()->new LocalGame(home,"127.0.0.1",0,0));
    }
}
