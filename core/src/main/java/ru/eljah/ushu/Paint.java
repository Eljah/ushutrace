package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.*;
import com.badlogic.gdx.graphics.g2d.*;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;

/** Screen units, lower left origin. One batch for both lit geometry and illustrations. */
final class Paint implements Disposable {
    private final ShaderProgram cards=Complexion.cards();
    final PolygonSpriteBatch batch = new PolygonSpriteBatch(12000,16000,null){
        @Override protected void switchTexture(Texture texture){
            if(texture==portraits&&cards.isCompiled())setShader(cards);
            else if(getShader()==cards)setShader(null);
            super.switchTexture(texture);
        }
    };
    final Matrix4 projection = new Matrix4();
    final BitmapFont face = font("type");
    final Texture title = texture("ushut-title.png");
    final Texture cover=texture("may.jpg"), portraits=texture("friends.jpg"), gear=texture("gear.png"), white;
    final TextureRegion[] heads = new TextureRegion[9], badges=new TextureRegion[9];
    static final int[][] GEAR={
        {131,52,169,376},{478,53,285,362},{866,59,299,339},
        {126,459,214,363},{477,464,288,366},{870,462,283,371},
        {106,865,252,349},{464,886,315,297},{887,869,262,339}
    };
    final float[] vertices=new float[20];
    final OvalMesh ellipse=new OvalMesh();
    final short[] indices={0,1,2,2,3,0};
    static final int IVORY=0xfff1d2, GOLD=0xffc059, INK=0x123335, MINT=0xa9e2c9;
    static final int TABAN_BLUE=0x5ddaff;
    float w,h;

    /** One legend in the race, controls and 360° study. */
    void bladeMark(double x,double y,boolean rudder){
        oval(x,y,10,10,INK,1);
        oval(x,y,8,8,rudder?GOLD:TABAN_BLUE,1);
        if(rudder)line(x,y-5,x,y+5,3,INK,1);
        else line(x-4,y,x+4,y,3,INK,1);
    }

    Paint(){
        for(int i=0;i<9;i++) {
            int[] b=GEAR[i];
            badges[i]=new TextureRegion(gear,b[0],b[1],b[2],b[3]);
            heads[i]=new TextureRegion(portraits,i%3*300+2,i/3*300+2,296,296);
        }
        white=texture("pixel.png");
    }
    static Texture texture(String file){
        Texture t=new Texture(Gdx.files.internal("assets/"+file),false);
        t.setFilter(Texture.TextureFilter.Linear,Texture.TextureFilter.Linear);
        return t;
    }
    static BitmapFont font(String name){
        BitmapFont f=new BitmapFont(Gdx.files.internal("assets/"+name+".fnt"),false);
        f.setUseIntegerPositions(false);
        f.getRegion().getTexture().setFilter(Texture.TextureFilter.Linear,Texture.TextureFilter.Linear);
        return f;
    }
    void begin(float width, float height){
        w=width; h=height;
        batch.setProjectionMatrix(projection.setToOrtho2D(0,0,w,h));
        batch.begin();
    }
    void tint(int c,double a){ batch.setPackedColor(pack(c,a)); }
    static float pack(int c,double a){
        return Color.toFloatBits((c>>16)&255,(c>>8)&255,c&255,(int)(a*255));
    }
    static int mix(int a,int b,double t){
        t=Math.max(0,Math.min(1,t));
        return ((int)((a>>16)*(1-t)+(b>>16)*t)<<16)
            |((int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8)
            |(int)((a&255)*(1-t)+(b&255)*t);
    }
    void vertex(int i,double x,double y,float color){
        vertices[i]=(float)x;vertices[i+1]=(float)y;vertices[i+2]=color;
    }
    void gradient(double x0,double y0,double x1,double y1,double x2,double y2,double x3,double y3,
                  float c0,float c1,float c2,float c3) {
        vertex(0,x0,y0,c0);vertex(5,x1,y1,c1);vertex(10,x2,y2,c2);vertex(15,x3,y3,c3);
        batch.draw(white,vertices,0,20,indices,0,6);
    }
    void quad(double x0,double y0,double x1,double y1,double x2,double y2,double x3,double y3,int color,double a){
        float c=pack(color,a);gradient(x0,y0,x1,y1,x2,y2,x3,y3,c,c,c,c);
    }
    void rect(double x,double y,double width,double height,int c,double a){
        quad(x,y,x+width,y,x+width,y+height,x,y+height,c,a);
    }
    void line(double x,double y,double u,double v,double thickness,int color,double a){
        double dx=u-x,dy=v-y;
        double k=thickness*.5/Math.sqrt(dx*dx+dy*dy+1e-8); dx*=k;dy*=k;
        quad(x+dy,y-dx,u+dy,v-dx,u-dy,v+dx,x-dy,y+dx,color,a);
    }
    void oval(double x,double y,double rx,double ry,int color,double a){
        ellipse.draw(this,x,y,rx,ry,pack(color,a),0);
    }
    // A new material must not overwrite the previous layer's uniforms.
    // Keep its program bound when the next layer uses the same one.
    void layer(com.badlogic.gdx.graphics.glutils.ShaderProgram program){
        if(batch.getShader()==program)batch.flush();
        else batch.setShader(program);
    }
    void box(double x,double y,double width,double height,double r,int c,double a) {
        r=Math.min(r,Math.min(width,height)*.5);
        rect(x+r,y,width-2*r,height,c,a);
        rect(x,y+r,r,height-2*r,c,a);
        rect(x+width-r,y+r,r,height-2*r,c,a);
        for(int k=0;k<4;k++){
            double u=x+(k==1||k==2?r:width-r),v=y+(k>=2?r:height-r);
            for(int i=0;i<5;i++){
                double t=k*Math.PI*.5+i*Math.PI*.1,s=t+Math.PI*.1;
                quad(u,v,u+r*Math.cos(t),v+r*Math.sin(t),u+r*Math.cos(s),v+r*Math.sin(s),u,v,c,a);
            }
        }
    }
    void image(TextureRegion reg,double x,double y,double width,double height,int color,double a){
        tint(color,a);
        batch.draw(reg,(float)x,(float)y,(float)width,(float)height);
    }
    void backdrop(){
        double scale=Math.max(w/1536.,h/1024.),width=1536*scale,height=1024*scale;
        tint(0xffffff,1);
        batch.draw(cover,(float)((w-width)*.56),(float)((h-height)*.37),(float)width,(float)height);
    }
    void write(BitmapFont f,String s,double x,double y,double size,int c,int align) {
        f.getData().setScale((float)(size/46));
        f.setColor(((c>>16)&255)/255f,((c>>8)&255)/255f,(c&255)/255f,1);
        f.draw(batch,s,(float)x,(float)(y+f.getCapHeight()*.5),0,align,false);
    }
    void text(String s,double x,double y,double size,int c){ write(face,s,x,y,size,c,Align.left); }
    void mid(String s,double x,double y,double size,int c){ write(face,s,x,y,size,c,Align.center); }
    private double fit(String s,double size,double width){
        int advance=0;
        for(int i=0;i<s.length();i++){
            BitmapFont.Glyph g=face.getData().getGlyph(s.charAt(i));
            if(g!=null)advance+=g.xadvance;
        }
        return advance==0?size:Math.min(size,46*width/advance);
    }
    void textFit(String s,double x,double y,double size,int c,double width){
        text(s,x,y,fit(s,size,width),c);
    }
    void midFit(String s,double x,double y,double size,int c,double width){
        mid(s,x,y,fit(s,size,width),c);
    }
    void end(){ batch.end(); }
    @Override public void dispose(){
        batch.dispose(); cards.dispose(); face.dispose(); title.dispose();
        cover.dispose(); portraits.dispose(); gear.dispose(); white.dispose();
    }
}
