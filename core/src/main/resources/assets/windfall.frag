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
uniform vec2 wear;

float hash(vec2 cell){
    vec3 v=fract(cell.xyx*vec3(.1031,.1030,.0973));
    v+=dot(v,v.yzx+33.33);
    return fract((v.x+v.y)*v.z);
}
float grain(vec2 p){
    vec2 cell=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(cell),hash(cell+vec2(1.,0.)),f.x),
               mix(hash(cell+vec2(0.,1.)),hash(cell+vec2(1.,1.)),f.x),f.y);
}
void main(){
    vec4 texel=texture2D(u_texture,plane);
    // Water scours strips parallel to the grain. Each trunk keeps a different
    // amount of dark rough bark, and patches stay fixed through a camera turn.
    vec2 uv=plane*vec2(9.,37.)+wear.x;
    float bend=grain(uv*1.5);
    uv.y+=.48*bend;
    float light=dot(texel.rgb,vec3(.35,.48,.17));
    float fibres=grain(uv*vec2(3.6,13.));
    float peel=grain(uv)*.68+fibres*.19+.13*light;
    float bare=smoothstep(wear.y-.036,wear.y+.018,peel);
    float shade=.25+.73*light+.14*(fibres-.5)+.10*(bend-.5);
    vec3 driftwood=vec3(1.045,1.,.91)*shade;
    vec3 bark=texel.rgb*vec3(.78,.78,.77);
    gl_FragColor=vec4(mix(bark,driftwood,bare),texel.a)*pigment;
}
