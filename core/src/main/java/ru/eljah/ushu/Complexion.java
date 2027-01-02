package ru.eljah.ushu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** Keep the original ink, freckles and light. Only the warm midtones on a
 * face move from the source artwork's reference swatch to the crew colour. */
final class Complexion {
    private Complexion(){}
    static final int SKIN=0xf6ad74;
    // Sampled independently from the head sheets, friend cards and the
    // original baked turntable. Order matches Crew.TEAM in all three.
    static final int[] HEAD={0xf39e6a,0xf09f64,0xfaaf78,0xf5af7e,0xf1975d,0xf6a572,0xf5ad77,0xed925a,0xf4ab7a};
    private static final int[] CARD={0xfdac6d,0xf89d59,0xf9b486,0xfcb581,0xf89e5b,0xfaa96b,0xfbad79,0xf18a49,0xfcaf76};
    private static final int[] BAKED={0xf6ad74,0xe38a56,0xffbe90,0xfab684,0xe08146,0xf2a26b,0xfab47d,0xd9794c,0xffb97d};

    private static String rgb(int c){
        return "vec3("+(c>>16)+".0,"+((c>>8)&255)+".0,"+(c&255)+".0)/255.0";
    }
    private static String swatches(int[] colours){
        StringBuilder out=new StringBuilder("vec3 swatch(float i){\n");
        for(int i=0;i<colours.length-1;i++)
            out.append("if(i<").append(i).append(".5)return ").append(rgb(colours[i])).append(";\n");
        return out.append("return ").append(rgb(colours[colours.length-1])).append(";}\n").toString();
    }
    private static final String TONE=
        "vec3 skinTone(vec3 c,vec3 src){\n"+
        "  float rg=c.r-c.g,gb=c.g-c.b;\n"+
        "  float mask=smoothstep(.48,.81,c.r)*smoothstep(.055,.16,rg)*smoothstep(.04,.13,gb);\n"+
        "  mask*=(1.-smoothstep(.45,.58,rg))*(1.-smoothstep(.24,.32,gb));\n"+
        "  return clamp(c+("+rgb(SKIN)+"-src)*mask,0.,1.);\n"+
        "}\n";

    // Reuse the original shader's blending, clipping and depth handling for
    // non-face sprites. No new texture reads, atlas copies or CPU pixel loops.
    private static ShaderProgram variant(String name,String body){
        String vert=Gdx.files.internal("assets/"+name+".vert").readString();
        String frag=Gdx.files.internal("assets/"+name+".frag").readString();
        return new ShaderProgram(vert,"#define main original\n"+frag+"\n#undef main\n"+TONE+body);
    }
    // Faces keep the same skin tone and headwear even when the clothing is wet.
    static ShaderProgram painted(){
        return variant("cel",
            "uniform vec3 faceBase;\n"+
            "void main(){\n"+
            "  if(faceBase.r==0.){original();return;}\n"+
            "  vec4 c=texture2D(u_texture,idle.xy);if(c.a<.27)discard;\n"+
            "  if(garment.y<.25)c.rgb=skinTone(c.rgb,faceBase);\n"+
            "  gl_FragColor=c;\n"+
            "}\n");
    }
    static ShaderProgram sketch(){
        // The first 24 rows contain 36 heads each, then come the torsos.
        // Use atlas coordinates for the batched distant boats as well.
        return variant("turn",swatches(BAKED)+
            "void main(){\n"+
            "  original();vec2 p=sampleUV.xy*(2048./56.);\n"+
            "  if(p.y<24.&&fract(p.y)>.38){\n"+
            "    float i=floor((floor(p.y)*36.+floor(p.x))/96.);\n"+
            "    gl_FragColor.rgb=skinTone(gl_FragColor.rgb,swatch(i));\n"+
            "  }\n"+
            "}\n");
    }
    static ShaderProgram cards(){
        // Derive the reference once per vertex, keeping all six HUD portraits
        // in a single draw call. The crop stops above the orange life vests.
        return new ShaderProgram(
            "attribute vec4 a_position,a_color;attribute vec2 a_texCoord0;\n"+
            "uniform mat4 u_projTrans;varying vec2 uv;varying vec3 src;varying vec4 tint;\n"+swatches(CARD)+
            "void main(){gl_Position=u_projTrans*a_position;uv=a_texCoord0;tint=a_color;\n"+
            "  vec2 cell=floor(uv*3.);src=swatch(cell.y*3.+cell.x);}\n",
            "#ifdef GL_ES\nprecision mediump float;\n#endif\n"+
            "uniform sampler2D u_texture;varying vec2 uv;varying vec3 src;varying vec4 tint;\n"+TONE+
            "void main(){vec4 c=texture2D(u_texture,uv);vec2 q=fract(uv*3.);\n"+
            "  if(q.y>.14&&q.y<.68&&abs(q.x-.5)<.3)c.rgb=skinTone(c.rgb,src);\n"+
            "  gl_FragColor=c*tint;}");
    }
}
