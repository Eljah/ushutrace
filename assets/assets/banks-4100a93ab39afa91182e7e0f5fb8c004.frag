#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
varying vec4 pigment;
varying vec2 plane;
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
    gl_FragColor=vec4(c,1.)*texture2D(u_texture,vec2(.5));
}
