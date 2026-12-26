#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
uniform sampler2D u_texture;
uniform float transition;
varying vec4 sampleUV;

void main(){
    vec4 a=texture2D(u_texture,sampleUV.xy),b=texture2D(u_texture,sampleUV.zw);
    float alpha=mix(a.a,b.a,transition);
    // Padding and nearly invisible outlines must not occlude other sprites.
    if(alpha<.13)discard;
    vec3 rgb=mix(a.rgb*a.a,b.rgb*b.a,transition)/max(alpha,.001);
    gl_FragColor=vec4(rgb,alpha);
}
