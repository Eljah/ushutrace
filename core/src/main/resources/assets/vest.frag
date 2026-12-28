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
uniform vec3 flotation;
uniform float cut;
uniform vec3 trim;
varying vec2 panel;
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
vec3 palette(vec3 c){
    float yellow=smoothstep(.13,.51,c.r-c.b)*smoothstep(.03,.22,c.g-c.b);
    if(yellow>0.0)return dye(c,flotation,yellow,.96);
    float cyan=smoothstep(.015,.18,min(c.g,c.b)-c.r);
    if(cyan==0.0)return c;
    // The hood and lower hem follow the seven registered rows. Life
    // jacket straps, highlights and belt hardware keep their painted inks.
    float x=panel.x,y=panel.y,mark;
    if(cut<1.5)mark=1.0-smoothstep(.05,.08,abs(abs(x)+.17*y-.57));
    else if(cut<2.5)mark=smoothstep(.02,.2,sin(12.0*x+cos(22.0*y))+cos(16.0*y+.9*sin(18.0*x)));
    else if(cut<3.5)mark=1.0-smoothstep(.03,.055,abs(abs(y)-.83));
    else{
        vec2 thread=abs(fract(panel*vec2(3.3,4.5))-.5);
        vec2 check=1.0-smoothstep(vec2(.12),vec2(.21),thread);
        mark=min(1.0,.58*(check.x+check.y));
    }
    return dye(c,mix(fabric,trim,mark),cyan,.55);
}
void main(){
    vec4 c=mix(pixel(idle.xy),pixel(idle.zw),weights.x);
    if(weights.y>0.0)c=mix(c,mix(pixel(pull.xy),pixel(pull.zw),weights.x),weights.y);
    if(c.a<=.22)discard;
    gl_FragColor=vec4(palette(c.rgb/c.a),smoothstep(.22,.94,c.a));
}
