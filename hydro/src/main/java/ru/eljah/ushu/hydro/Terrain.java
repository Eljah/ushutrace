package ru.eljah.ushu.hydro;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;
import static java.lang.Math.*;

/** Mapzen Skadi N56E048, north row first. A DEM proxy for dry terrain only. */
final class Terrain {
    static final String DIGEST="1587197f12b566fcea33a5b5968d91866184958bda715a45e8ecc0be2cc4ff00";
    static final int N=3601;
    static final double W=48.001,E=48.999,S=56.11,NORTH=56.81;
    private final ShortBuffer m;
    Terrain(Path source) throws Exception {
        byte[] bytes=Files.readAllBytes(source);
        if(!DIGEST.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))))
            throw new IOException("N56E048 changed; validate its provenance before using the new tile");
        try(var stream=new GZIPInputStream(new ByteArrayInputStream(bytes))){
            byte[] uncompressed=stream.readAllBytes();
            if(uncompressed.length!=N*N*2)throw new IOException("Truncated DEM");
            m=ByteBuffer.wrap(uncompressed).order(ByteOrder.BIG_ENDIAN).asShortBuffer();
        }
    }
    private int raw(int i) {
        int z=m.get(i);
        if(z==-32768) throw new IllegalStateException("Unfilled DEM void at "+i);
        return z;
    }
    double sample(double lon, double lat) {
        double x=(lon-48)*3600,y=(57-lat)*3600;
        if(x<0||y<0||x>=3600||y>=3600) throw new IllegalArgumentException("Coordinate outside N56E048");
        int i=(int)y*N+(int)x;
        x-=(int)x; y-=(int)y;
        return (raw(i)*(1-x)+raw(i+1)*x)*(1-y)+(raw(i+N)*(1-x)+raw(i+N+1)*x)*y;
    }
    void shade(Path path) throws Exception {
        int cols=(int)round((E-W)*3600),rows=(int)round((NORTH-S)*3600);
        BufferedImage image=new BufferedImage(cols+1,rows+1,BufferedImage.TYPE_INT_RGB);
        for(int j=0;j<=rows;j++){
            int base=(int)round(3600*(57-NORTH)+j)*N+(int)round(3600*(W-48));
            for(int i=0;i<=cols;i++){
                int k=base+i;
                double dx=(raw(k+1)-raw(k-1))/34.,dy=(raw(k+N)-raw(k-N))/62.;
                double contrast=125*(dx+dy)/sqrt(1+dx*dx+dy*dy);
                double h=max(0,min(1,(raw(k)-62)/115.));
                int r=c(215+25*h+contrast),g=c(228-9*h+contrast),b=c(212-24*h+contrast);
                image.setRGB(i,j,(r<<16)|(g<<8)|b);
            }
        }
        ImageIO.write(image,"jpg",path.toFile());
    }
    private static int c(double x){return (int)max(0,min(255,x));}
}
