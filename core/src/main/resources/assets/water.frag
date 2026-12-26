#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
varying vec4 info;
varying vec2 plane;
uniform float clock;
uniform sampler2D u_texture;

// The physics field drives the streaks, these short capillary ripples only affect light.
float hash(vec2 p){
    vec3 q = fract(p.xyx * vec3(.1031,.1030,.0973));
    q += dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p){
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);
}
void main(){
    vec2 uv=plane;
    float t=clock;
    float a=noise(uv*vec2(1.7,7.)-vec2(.25,.75)*t);
    float b=noise(uv*vec2(3.5,19.)+vec2(a-t*.28,1.8*a-t*1.64));
    float w=a*.4+b*.6;
    float s=info.r+(w-.5)*.065;
    float e=min(s,1.-s);
    float fine=noise(uv*vec2(6.,46.)+vec2(t,2.*w-t*1.37));
    float forest=noise(vec2(uv.y*.55+s*9.+w*.45,s*25.+w*.7));
    float d=info.g;
    vec3 bed=mix(vec3(.58,.385,.20),vec3(.09,.27,.265),smoothstep(.12,.68,d+.13*w));
    vec3 sky=mix(vec3(.21,.51,.54),vec3(.99,.72,.43),.82*smoothstep(.40,1.,info.b));
    vec3 pine=mix(vec3(.055,.17,.18),vec3(.28,.39,.21),forest*forest);
    vec3 c=mix(bed,mix(pine,sky,smoothstep(.015,.26,e+.15*(forest-.6)+.16*(w-.58))),.48+.25*info.b);
    c+=.11*(a-.55)+.078*(b-.5)+.05*(fine-.55);
    float sun=1.-smoothstep(.01,.24,abs(.61-s+sin(uv.y*.75)*.024+.14*(b-.48)));
    c=mix(c,vec3(1.,.73,.42),sun*sun*(.23+.45*info.b)*(.40+.66*w));
    c+=vec3(.9,.70,.39)*smoothstep(.63,.83,.68*w+.32*fine)*sun;
    c+=vec3(.56,.79,.80)*.65*smoothstep(.78,.93,.62*fine+.38*b);
    c+=vec3(.90,.87,.58)*.55*(1.-smoothstep(.0,.007,abs(e-.004)));
    gl_FragColor=vec4(c,1.)*texture2D(u_texture,vec2(.5,.5));
}
