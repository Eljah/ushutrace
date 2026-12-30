import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import static java.nio.file.Files.*;

/**
 * Run from the checkout after building web and multiplayer-server with Maven.
 * Make a new distribution from build outputs, never from a running server's
 * working directory (which can contain match journals).
 */
public final class PackLocalGame {
    private static void add(ZipOutputStream out,String name,Path file)throws IOException{
        out.putNextEntry(new ZipEntry(name));
        if(name.endsWith(".cmd"))out.write(readString(file).replace("\r\n","\n").replace("\n","\r\n")
                .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        else copy(file,out);
        out.closeEntry();
    }
    public static void main(String[] args)throws IOException{
        Path server=Path.of("multiplayer-server/target"),site=Path.of("web/target/site");
        if(!isRegularFile(site.resolve("ushu/ushu.nocache.js"))||
                !isRegularFile(site.resolve("index.html")))throw new IOException("Build web first");
        Path web=server.resolve("web.zip");
        try(var items=walk(site);var out=new ZipOutputStream(new BufferedOutputStream(newOutputStream(web)))){
            for(Path file:items.filter(p->isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).sorted().toList()){
                String name=site.relativize(file).toString().replace('\\','/');
                if(!name.startsWith("WEB-INF/")&&!name.endsWith(".race"))add(out,name,file);
            }
        }
        Path target=server.resolve("UshutRace-LAN.zip");
        try(var out=new ZipOutputStream(new BufferedOutputStream(newOutputStream(target)));
            var libs=list(server.resolve("lib"))){
            out.setLevel(0);
            add(out,"web.zip",web);
            add(out,"multiplayer-server.jar",server.resolve("multiplayer-server.jar"));
            for(Path p:libs.filter(f->f.toString().endsWith(".jar")).sorted().toList())
                add(out,"lib/"+p.getFileName(),p);
            add(out,"README.md",Path.of("docs/local-game.md"));
            for(String name:new String[]{"online.md","three-days.md","crew-life.md","fleet.md","voice.md"})
                add(out,"docs/"+name,Path.of("docs",name));
            for(String name:new String[]{"play.cmd","play.sh"})
                add(out,name,Path.of("multiplayer-server/kit",name));
        }
        System.out.println(target.toAbsolutePath());
    }
}
