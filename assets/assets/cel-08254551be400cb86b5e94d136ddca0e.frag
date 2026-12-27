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
uniform vec2 trousers;
uniform vec3 trim;
varying vec2 garment;
varying vec4 idle;
varying vec4 pull;
vec4 pixel(vec2 uv){
    vec4 v=texture2D(u_texture,uv);
    return vec4(v.rgb*v.a,v.a);
}
// Original cyan cloth and amber flotation panels serve as colour masks.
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
    float x=garment.x*sign(trousers.y),y=garment.y;
    bool thigh=abs(trousers.y)<1.5;
    float mark=0.0;
    if(trousers.x<1.5){
        mark=1.0-smoothstep(.05,.105,min(abs(x-.32),abs(x-.59)));
    }else if(trousers.x<2.5){
        if(thigh){
            float edge=max(abs(x-.27)-.42,abs(y+.05)-.32);
            mark=(1.0-smoothstep(-.04,.04,edge))*(.7+.3*smoothstep(.04,.11,y));
        }
    }else if(trousers.x<3.5){
        float atKnee=thigh?-y:y;
        mark=smoothstep(.28,.35,atKnee-.28*x*x);
    }else if(!thigh){
        mark=1.0-smoothstep(.10,.15,abs(y+.41));
    }
    return dye(c,mix(fabric,trim,mark),smoothstep(.015,.095,c.b-c.r),.40);
}
vec3 palette(vec3 c){
    if(trousers.y!=0.0)return pants(c);
    if(fabric==vec3(0.0))return c;
    if(chill>.5){
        float skin=smoothstep(.04,.31,c.r-c.b);
        return mix(c,fabric*dot(c,vec3(.65,.40,.20)),.18+.61*skin);
    }
    float cyan=smoothstep(.015,.18,min(c.g,c.b)-c.r);
    return dye(c,fabric,cyan,.55);
}
void main(){
    vec4 c=mix(pixel(idle.xy),pixel(idle.zw),weights.x);
    if(weights.y>0.0)c=mix(c,mix(pixel(pull.xy),pixel(pull.zw),weights.x),weights.y);
    if(c.a<.27)discard;
    gl_FragColor=vec4(palette(c.rgb/c.a),c.a);
}
