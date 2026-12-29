import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** From voice-lab: java speech/Restore.java. Refuse to overwrite different files. */
class Restore {
    static String digest(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
    public static void main(String[] args) throws Exception {
        Path home=Path.of("speech");
        Map<String,byte[]> files=new TreeMap<>();
        Map<String,String> index=new HashMap<>();
        Map<String,Integer> counts=new TreeMap<>();
        for(String row:Files.readAllLines(home.resolve("SHA256SUMS"))){
            String[] item=row.split("  ");
            if(!item[1].matches("[a-z.-]+"))throw new IOException(row);
            byte[] zip=Files.readAllBytes(home.resolve(item[1]));
            if(!digest(zip).equals(item[0]))throw new IOException(item[1]);
            if(!item[1].endsWith(".zip"))continue;
            try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(zip))){
                ZipEntry e;
                while((e=z.getNextEntry())!=null){
                    String path=e.getName();
                    if(!path.matches("cache/(tts|ildar_ru)/[a-zA-Z0-9_/-]+[.](wav|json)")||
                        files.put(path,z.readAllBytes())!=null)throw new IOException(path);
                    if(path.endsWith(".wav"))index.put(path,item[1]);
                }
            }
        }
        var rows=Files.readAllLines(home.resolve("clips.tsv"));
        if(rows.size()!=867)throw new IOException("Wrong clip count");
        for(String row:rows.subList(1,rows.size())){
            String[] f=row.split("\t");
            if(!f[3].equals(index.remove(f[2]))||!f[3].startsWith(f[0]+"-")||
                !f[5].equals(digest(files.get(f[2]))))throw new IOException(row);
            counts.merge(f[0],1,Integer::sum);
        }
        if(!index.isEmpty()||!counts.equals(Map.of("train",670,"dev",180,"test",16)))
            throw new IOException("Unexpected partitions");
        for(var f:files.entrySet()){
            Path p=Path.of(f.getKey());
            if(Files.exists(p)&&!Arrays.equals(Files.readAllBytes(p),f.getValue()))
                throw new FileAlreadyExistsException(f.getKey());
        }
        for(var f:files.entrySet()){
            Path p=Path.of(f.getKey());
            Files.createDirectories(p.getParent());
            if(!Files.exists(p))Files.write(p,f.getValue(),StandardOpenOption.CREATE_NEW);
        }
        System.out.println("Verified 866 synthetic WAV files "+counts);
    }
}
