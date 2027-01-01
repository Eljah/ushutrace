#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
uniform sampler2D u_texture;
uniform vec2 weights;
uniform vec3 fabric;
uniform float chill;
uniform vec2 cut;
uniform vec3 trim;
varying vec2 garment;
varying vec4 idle;
varying vec4 pull;
vec4 pixel(vec2 uv){
    vec4 v=texture2D(u_texture,uv);
    return vec4(v.rgb*v.a,v.a);
}
// Original cyan and slate cloth serve as colour masks.
vec3 dye(vec3 src,vec3 target,float strength,float mid){
    float light=max(src.r,max(src.g,src.b));
    float value=light/mid;
    vec3 paint=target*min(1.0,value);
    paint=mix(paint,vec3(1.0),max(0.0,(light-mid)/(1.0-mid)));
    return mix(src,paint,strength);
}
// Pattern in the rotating limb's own coordinates. Ink, warm leather and
// metal fasteners survive the same mask in all five views of each piece.
vec3 pants(vec3 c){
    float x=garment.x*sign(cut.y),y=garment.y;
    bool thigh=abs(cut.y)<1.5;
    float mark=0.0;
    if(cut.x<1.5){
        mark=1.0-smoothstep(.05,.105,min(abs(x-.32),abs(x-.59)));
    }else if(cut.x<2.5){
        if(thigh){
            float edge=max(abs(x-.27)-.42,abs(y+.05)-.32);
            mark=(1.0-smoothstep(-.04,.04,edge))*(.65+.35*smoothstep(.04,.11,y));
            mark*=smoothstep(.02,.065,abs(y-.11)+max(0.0,edge));
        }
    }else if(cut.x<3.5){
        float atKnee=thigh?-y:y;
        mark=smoothstep(.28,.35,atKnee-.28*x*x);
    }else{
        // Double top stitch, and a rolled cuff below the knee.
        mark=.82*(1.0-smoothstep(.014,.04,min(abs(x-.46),abs(x-.59))));
        if(!thigh)mark=max(mark,.5*(1.0-smoothstep(.13,.18,abs(y+.45))));
    }
    return dye(c,mix(fabric,trim,mark),smoothstep(.015,.095,c.b-c.r),.40);
}
vec3 jacket(){
    vec2 p=vec2(garment.x*sign(cut.y),garment.y);
    float piece=abs(cut.y);
    if(piece>5.5)return fabric;
    if(cut.x>4.5){
        // Waterproof sleeves, a taped seam and a gathered cuff.
        float crease=sin(p.y*20.0+1.7*sin(4.0*p.x));
        float tape=piece>3.5?abs(p.y+.48):abs(p.x-.54);
        return mix(fabric*(.98+.083*crease),trim,1.0-smoothstep(.041,.078,tape));
    }
    if(cut.x<1.5){
        // Two diagonal panels on a light shell, narrowing into the cuff.
        float y=p.y-.29*p.x;
        float band=1.0-smoothstep(.12,.17,abs(y-(piece<3.5?.32:-.37)));
        return mix(fabric,trim,max(band,1.0-smoothstep(.04,.08,abs(p.x-.51))));
    }
    if(cut.x<2.5){
        // Broken woodland patches in the moving sleeve's own UV space.
        vec2 q=p*vec2(5.4,8.6);
        float spot=sin(q.x+.7*sin(q.y))+.85*cos(q.y+.84*sin(1.35*q.x))+.42*sin(q.x*2.2+q.y*1.5);
        vec3 base=mix(fabric,trim,smoothstep(.04,.21,spot));
        return mix(base,vec3(.71,.64,.38),1.0-smoothstep(-1.21,-1.04,spot));
    }
    if(cut.x<3.5){
        float y=piece<3.5?-p.y:p.y;
        vec3 panels=mix(fabric,.48*fabric,smoothstep(.27,.35,y-.33*p.x*p.x));
        if(piece>4.5)return .65*fabric;
        return mix(panels,trim,1.0-smoothstep(.079,.12,abs(y+.23)));
    }
    // Gingham with a thin cream cross-thread through the darker checks.
    vec2 check=abs(fract(p*vec2(1.28,2.12))-.5);
    vec2 warp=1.0-smoothstep(vec2(.12),vec2(.21),check);
    vec3 plaid=mix(fabric,trim,min(1.0,.61*(warp.x+warp.y)));
    return mix(plaid,vec3(1.0,.85,.58),.6*(1.0-smoothstep(.015,.05,min(check.x,check.y))));
}
vec3 palette(vec3 c){
    if(cut.y!=0.0&&abs(cut.y)<2.5)return pants(c);
    if(fabric==vec3(0.0))return c;
    if(chill>.5){
        float skin=smoothstep(.04,.31,c.r-c.b);
        return mix(c,fabric*dot(c,vec3(.65,.40,.20)),.18+.61*skin);
    }
    float cyan=smoothstep(.015,.18,min(c.g,c.b)-c.r);
    return dye(c,jacket(),cyan,.55);
}
void main(){
    vec4 c=mix(pixel(idle.xy),pixel(idle.zw),weights.x);
    if(weights.y>0.0)c=mix(c,mix(pixel(pull.xy),pixel(pull.zw),weights.x),weights.y);
    if(c.a<.27)discard;
    gl_FragColor=vec4(palette(c.rgb/c.a),c.a);
}
