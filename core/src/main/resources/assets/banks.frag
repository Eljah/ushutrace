#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
varying vec4 pigment;
varying vec2 plane;
varying vec2 talus;
uniform sampler2D u_texture;

// Texture follows the shore, with distance from the channel across u and metres along v.
float hash(vec2 p){
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);
}
void main(){
    float broad=noise(plane*vec2(1.1,.63));
    vec2 drift=plane+vec2(.12,.24)*broad;
    float stains=noise(drift*vec2(6.4,2.3));
    float grains=noise(drift*vec2(23.,18.));
    float bark=noise(drift*vec2(9.,36.));
    float chips=smoothstep(.73,.98,grains*.63+bark*.37);
    float light=(broad-.5)*.24+(stains-.5)*.18+(grains-.5)*.10+(bark-.5)*.085;
    vec3 c=pigment.rgb+light*vec3(1.,.94,.76)+chips*vec3(.116,.095,.064);
    // On a point bar the ground stays opaque. Vertex alpha is the fraction
    // of ordinary bank soil. Layers curve with the shore, broken by washouts.
    if(pigment.a<.99){
        float d=abs(plane.x),s=plane.y;
        float fan=noise(vec2(.48*d,.21*s));
        float contour=d+.54*fan+.09*broad+.025*stains;
        float lamina=noise(vec2(5.6*contour,.54*s));
        float streak=smoothstep(.51,.84,lamina)*(.26+.74*fan);
        float ridge=sin(27.*contour+6.7*s+3.*broad);
        float shell=.065*(grains-.5)+.054*(bark-.5)+.117*(fan-.5);
        shell+=.036*ridge*smoothstep(.28,.72,stains)-.15*streak;
        vec3 sand=pigment.rgb+shell*vec3(1.,1.04,.93);
        sand-=vec3(.19,.16,.12)*smoothstep(.76,.93,grains)*smoothstep(.55,.8,stains);
        c=mix(sand,c,pigment.a);
    }
    if(talus.x>.01){
        // Windblown sand runs downslope in narrow fans. A dark, broken
        // root mat overhangs their heads. d runs from the ridge to the toe.
        float d=talus.y, s=plane.y;
        float fan=noise(vec2(.16*s,.12*d));
        float path=s+1.8*fan+.105*broad;
        float flute=noise(vec2(1.4*path,.19*d));
        float rill=noise(vec2(5.7*path,.54*d));
        float cut=smoothstep(.61,.83,flute+.09*rill);
        float strata=noise(vec2(.51*s,2.6*d+2.4*fan+.45*broad));
        float apron=smoothstep(0.,1.8,plane.x);
        float earth=1.-smoothstep(.08,1.1,d-1.78*fan*fan-.24*stains);
        float shade=noise(vec2(.42*(s+.41*d),.32*d));
        float shadows=smoothstep(.44,.82,shade+.09*stains)*(1.-smoothstep(1.,9.,d));
        float relief=.25*(fan-.5)+.18*(flute-.5)+.080*(rill-.5)+.13*(grains-.5);
        relief-=.20*cut*(.21+.79*strata)+.05*smoothstep(.6,.86,strata);
        relief-=.27*earth+.24*shadows+.15*(1.-apron);
        vec3 sand=pigment.rgb+vec3(1.,.97,.87)*relief;
        c=mix(c,max(sand,vec3(.12,.084,.059)),talus.x);
    }
    gl_FragColor=vec4(c,1.)*texture2D(u_texture,vec2(.5));
}
