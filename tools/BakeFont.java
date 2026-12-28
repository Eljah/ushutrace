import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Run with java tools/BakeFont.java <Nunito_700Bold.ttf> <Caveat_700Bold.ttf> from the repository root. */
public final class BakeFont {
    static final File OUT = new File("core/src/main/resources/assets");
    public static void main(String[] args) throws Exception {
        BufferedImage pixel=new BufferedImage(2,2,BufferedImage.TYPE_INT_RGB);
        for(int i=0;i<4;i++) pixel.setRGB(i%2,i/2,0xffffff);
        ImageIO.write(pixel,"png",new File(OUT,"pixel.png"));
        String chars = "ЁёҖҗҢңӘәӨөҮүҺһӰӱӦӧҤҥ°²Üüšäö«»·—–…";
        for (char i = 32; i <= 126; i++) chars += i;
        for (char i = 'А'; i <= 'я'; i++) chars += i;
        chars += "İ";
        write("type", args[0], chars, 46);
        write("brush", args[1], "ЮшутСплав", 170);
    }
    static void write(String id, String file, String chars, int size) throws Exception {
        Font f = Font.createFont(Font.TRUETYPE_FONT,new File(file)).deriveFont((float)size);
        BufferedImage img = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(f);
        FontMetrics fm=g.getFontMetrics();
        int x=1,y=1, h=fm.getHeight()+4;
        java.util.List<String> rows = new ArrayList<>();
        for (char c: chars.toCharArray()) {
            if (!f.canDisplay(c)) throw new IOException("Missing glyph "+c);
            int n=fm.charWidth(c);
            Rectangle r=f.createGlyphVector(g.getFontRenderContext(),new char[]{c}).getPixelBounds(null,0,0);
            if (x+r.width+6>=1024) { x=1;y+=h; }
            if (y+r.height+6>1024) throw new IOException("Font too large");
            g.drawString(""+c,x+2-r.x,y+2-r.y);
            rows.add("char id="+(int)c+" x="+x+" y="+y+" width="+(r.width+4)+" height="+(r.height+4)+
                " xoffset="+(r.x-2)+" yoffset="+(fm.getAscent()+r.y-2)+" xadvance="+n+" page=0 chnl=15");
            x+=r.width+6;
        }
        g.dispose();
        try (PrintWriter p = new PrintWriter(new File(OUT,id+".fnt"),"UTF-8")) {
            p.println("info face=\""+id+"\" size="+size+" bold=1 italic=0 charset=\"\" unicode=1 stretchH=100 smooth=1 aa=1 padding=2,2,2,2 spacing=1,1");
            p.println("common lineHeight="+fm.getHeight()+" base="+fm.getAscent()+" scaleW=1024 scaleH=1024 pages=1 packed=0");
            p.println("page id=0 file=\""+id+".png\"");
            p.println("chars count="+rows.size());
            for (String row: rows) p.println(row);
        }
        ImageIO.write(img,"png",new File(OUT,id+".png"));
    }
}
