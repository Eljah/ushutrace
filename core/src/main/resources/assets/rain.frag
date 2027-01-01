#ifdef GL_ES
precision mediump float;
#endif
uniform sampler2D u_texture;
uniform vec3 fabric;
uniform vec3 trim;
varying vec2 suit;
const vec3 ink=vec3(.096,.128,.176);
float line(float x,float width){
    return 1.0-smoothstep(width-.005,width+.005,abs(x));
}
void main(){
    // Longitude starts at the storm flap, passes the side seam at .5,
    // and closes at the centre of the back. All folds travel with the cloth.
    float u=abs(suit.x),h=suit.y;
    float theta=3.14159*suit.x;
    float slack=1.0-smoothstep(-.24,.76,h);
    float phase=6.0*theta+.74*sin(4.0*theta+3.9*h)+h*1.4;
    float folds=cos(phase)+.39*cos(phase*2.0+.36);
    float sheen=pow(max(0.0,cos(phase-.53)),6.0);
    float light=.86+.12*cos(2.0*theta)+.06*sin(theta)
        +(.065+.086*slack)*folds+.046*cos(24.0*h-1.3*folds);
    float yoke=h-.78-.094*cos(theta*2.0);
    vec3 c=fabric*light+trim*(.036+.11*slack)*sheen;
    // Uneven gathers break up the broad panel below the hood.
    float gather=sin(3.0*theta+8.0*h);
    float pleat=abs(fract(phase*.159+gather*.07)-.56);
    c*=1.0-.20*line(pleat,.025)*smoothstep(.16,.75,slack);
    c+=trim*.10*line(pleat-.058,.021)*slack;
    c=mix(c,c*.67,line(u-.5,.009));
    c=mix(c,c*.61,line(yoke+.038,.014));
    c=mix(c,trim,.87*line(yoke,.023));
    c=mix(c,ink,.72*line(h+.223,.009));
    c=mix(c,trim,.69*line(h+.195,.009));
    if(u<.5){
        // Diagonal pocket welts and a short placket on the front.
        float pocket=h-.23-1.46*(u-.27);
        if(u>.197&&u<.362){
            c=mix(c,c*.38,line(pocket,.021));
            c=mix(c,trim,.7*line(pocket-.025,.009));
        }
        if(h>.42){
            c=mix(c,ink,.69*line(u,.043));
            c=mix(c,fabric*1.04,line(u,.033));
            c=mix(c,ink,.78*line(u-.017,.005));
            c=mix(c,trim,line(u-.018,.009)*line(h-.96,.053));
        }
        float cord=u-.135-.044*(1.07-h);
        if(h>.818&&h<1.082){
            c=mix(c,ink,.82*line(cord,.011));
            c=mix(c,trim,line(cord,.005));
            c=mix(c,ink,line(cord,.019)*line(h-.84,.026));
        }
    }else{
        // The folded hood sits over the shoulder cape.
        float rim=h-.665-2.82*pow(max(0.0,1.0-u),1.65);
        c*=1.0-.33*line(rim+.025,.049);
        if(rim>0.0){
            c=fabric*(.81+.19*cos(13.0*rim)+.093*cos(22.0*theta));
            c=mix(c,ink,.77*line(rim,.018));
            c=mix(c,trim,.63*line(rim-.034,.012));
            c=mix(c,ink,.38*line(u-1.0,.009));
        }
    }
    c=mix(c,ink,.51*line(h-1.136,.011));
    gl_FragColor=vec4(c,texture2D(u_texture,vec2(.5)).a);
}
