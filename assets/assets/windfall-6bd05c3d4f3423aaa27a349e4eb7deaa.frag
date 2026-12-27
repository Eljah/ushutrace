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
uniform vec2 section;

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
    // The old pole is bare. Use the atlas for a faint colour variation,
    // not its outline of bark, torn branches and the spreading root plate.
    float r=(plane.y-section.x)*section.y;
    float seed=wear.x;
    vec2 uv=vec2(plane.x*8.,r*3.)+seed;
    float bend=grain(uv*vec2(1.3,.85));
    uv.y+=.56*bend;
    float fibres=grain(uv*vec2(2.8,9.));
    float streak=grain(uv*vec2(1.,3.1));
    float rough=grain(uv*vec2(11.7,19.));
    float shade=.34+.53*sqrt(max(0.,1.-r*r))-.18*r;
    float tint=dot(texture2D(u_texture,plane).rgb,vec3(.29,.54,.17));
    float value=.88+.14*tint+.19*(fibres-.5)+.28*(streak-.5)+.14*(rough-.5);
    vec3 ash=mix(vec3(.97,.79,.58),vec3(.91,.9,.83),wear.y);
    float cracks=smoothstep(.73,.84,fibres)*smoothstep(.41,.72,streak);
    float shape=1.-smoothstep(.91,1.02,abs(r)+.075*(rough-.5));
    gl_FragColor=vec4(ash*value*shade*(1.-.45*cracks),shape)*pigment;
}
