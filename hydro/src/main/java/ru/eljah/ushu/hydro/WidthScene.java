package ru.eljah.ushu.hydro;

import javax.imageio.ImageIO;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import java.io.*;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.InflaterInputStream;

/** Reads the pinned 39VUC L2A products. The TIFF reader in JDK 17 cannot undo the
 * 16-bit horizontal predictor, so ImageIO handles the directory, zlib the tile. */
final class WidthScene implements AutoCloseable {
    private static final String BASE =
        "https://sentinel-cogs.s3.us-west-2.amazonaws.com/sentinel-s2-l2a-cogs/39/V/UC/2026/5/";
    private static final String[] IDS = {"S2B_39VUC_20260503_0_L2A","S2A_39VUC_20260503_1_L2A",
        "S2B_39VUC_20260506_0_L2A","S2C_39VUC_20260518_0_L2A"};
    private static final String[] BANDS = {"B03","B08","SCL"};
    private static final String[][] SHA256 = {
        {"d2798a83da42828dc8d73c1aca906d68807f920a86986e70c13f10810776ceb4",
         "a9c86bd04bfbb8cec295d93aa820418c256dc963713ab86d93c3e1ca334317dc",
         "89ca299a751df7d7e1e903da49fc4837222bcb5ef64a6ec1ddd2732a202abd89"},
        {"bb93f6cf1a335327c1ba39fd497fed15ea87e308b03dc667eac41cd2fbfe2ae6",
         "1136c7d1413cf2c206515a35d1c2ba4678e6aa21ca00082a42036ef9ed3be6ee",
         "7ec92c295c08341c0583f2ac5bb42d01572f22748cd760e71c697fc3ec04c40e"},
        {"c447a82e00c645e8f3a20395f52407a253bc44bcc132af169103b6219413a7bd",
         "ae2b1c8af2ae51f01448a737edae202da8d5981858afe3ed00cb3cb082fd1f3a",
         "6a967da8ef8864f85ae48c59dc3a435184b066dcd612f82a598073fa645320c3"},
        {"0bb0a8f27ab370373ec5c207bb0b87d25504681384253cf45421902fe8823ad3",
         "7c239a41836996552572de3c210082a46974b6566e6813a39d847544dca849ba",
         "e1066b70783bf5f39d0eb870ba698d7beb378916fbe84f183a78fd94282c7c5f"}
    };
    private final TileFile green, nir, scl;
    WidthScene(Path directory,int date) throws Exception {
        Files.createDirectories(directory);
        green=new TileFile(file(directory,date,0),10980,2);
        nir=new TileFile(file(directory,date,1),10980,2);
        scl=new TileFile(file(directory,date,2),5490,1);
    }

    private static Path file(Path dir,int scene,int band) throws Exception {
        String source=BASE+IDS[scene]+"/"+BANDS[band]+".tif";
        Path file=dir.resolve(IDS[scene].split("_")[2]+(scene==1?"-alt-":"-")+BANDS[band]+".tif");
        boolean download=Files.notExists(file);
        Path input=file;
        if(download) {
            System.out.println("Downloading "+source);
            input=file.resolveSibling(file.getFileName()+".partial");
            var request=URI.create(source).toURL().openConnection();
            request.setConnectTimeout(30000);
            request.setReadTimeout(120000);
            try(InputStream in=request.getInputStream()){
                Files.copy(in,input,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(var in=new DigestInputStream(Files.newInputStream(input),sha)){
            in.transferTo(OutputStream.nullOutputStream());
        }
        if(!HexFormat.of().formatHex(sha.digest()).equals(SHA256[scene][band]))
            throw new IOException("Content has changed or incomplete download: "+input+" from "+source);
        if(download)Files.move(input,file);
        return file;
    }

    // UTM 39N. Source origin is the north-west corner, not the pixel centre.
    double green(double e,double n) throws IOException {
        return green.bilinear((e-300000)/10-.5,(6300000-n)/10-.5);
    }
    double nir(double e,double n) throws IOException {
        return nir.bilinear((e-300000)/10-.5,(6300000-n)/10-.5);
    }
    int sceneClass(double e,double n) throws IOException {
        return scl.at((int)Math.floor((e-300000)/20),(int)Math.floor((6300000-n)/20));
    }
    @Override public void close() throws IOException { green.close(); nir.close(); scl.close(); }

    private static final class TileFile implements AutoCloseable {
        final RandomAccessFile file;
        final int size,side,bytes;
        final TIFFField offsets,lengths;
        final Map<Integer,short[]> tiles=new LinkedHashMap<>(8,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<Integer,short[]> e){return size()>4;}
        };
        TileFile(Path path,int size,int bytes) throws IOException {
            this.size=size;
            this.bytes=bytes;
            try(var stream=ImageIO.createImageInputStream(path.toFile())){
                var reader=ImageIO.getImageReaders(stream).next();
                try {
                    reader.setInput(stream);
                    TIFFDirectory dir=TIFFDirectory.createFromMetadata(reader.getImageMetadata(0));
                    side=reader.getTileWidth(0);
                    if(reader.getWidth(0)!=size||reader.getHeight(0)!=size||reader.getTileHeight(0)!=side
                       ||dir.getTIFFField(258).getAsInt(0)!=bytes*8||dir.getTIFFField(259).getAsInt(0)!=8
                       ||dir.getTIFFField(317).getAsInt(0)!=2 || stream.getByteOrder()!=ByteOrder.LITTLE_ENDIAN)
                        throw new IOException("Unsupported raster "+path);
                    offsets=dir.getTIFFField(324);
                    lengths=dir.getTIFFField(325);
                } finally {reader.dispose();}
            }
            file=new RandomAccessFile(path.toFile(),"r");
        }
        double bilinear(double x,double y) throws IOException {
            int i=(int)Math.floor(x),j=(int)Math.floor(y);
            double s=x-i,t=y-j;
            return (at(i,j)*(1-s)+at(i+1,j)*s)*(1-t)+(at(i,j+1)*(1-s)+at(i+1,j+1)*s)*t;
        }
        int at(int x,int y) throws IOException {
            if(x<0||y<0||x>=size||y>=size) throw new IOException("Outside 39VUC");
            int id=y/side*((size+side-1)/side)+x/side;
            short[] data=tiles.get(id);
            if(data==null) {
                file.seek(offsets.getAsLong(id));
                byte[] z=new byte[lengths.getAsInt(id)];
                file.readFully(z);
                byte[] buf=new byte[side*side*bytes];
                try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(z)))){
                    in.readFully(buf);
                }
                var b=ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
                data=new short[side*side];
                for(int j=0;j<side;j++) {
                    int px=0;
                    for(int i=0;i<side;i++){
                        px+=bytes==2?b.getShort():b.get();
                        data[j*side+i]=(short)(bytes==2?px:px&255);
                    }
                }
                tiles.put(id,data);
            }
            return data[(y%side)*side+x%side]&65535;
        }
        @Override public void close() throws IOException { file.close(); }
    }
}
