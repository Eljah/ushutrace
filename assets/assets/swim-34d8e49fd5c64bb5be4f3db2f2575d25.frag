#ifdef GL_ES
precision mediump float;
#endif
uniform sampler2D u_texture;
uniform vec3 skin;
uniform vec3 fabric;
uniform vec3 trim;
uniform vec2 cut;
uniform float bikini;
varying vec2 suit;
const vec3 ink=vec3(.113,.125,.174);
float band(float x,float radius){
    return 1.0-smoothstep(radius-.005,radius+.005,abs(x));
}
void main(){
    // Continuous around the torso. u=0 is the front, .5 the side, 1 the back.
    float u=abs(suit.x),h=suit.y;
    float side=1.0-abs(2.0*u-1.0);
    float light=.92+.09*cos(6.283*(u-.08))+.035*sin(3.142*suit.x);
    // Warm shade at the waist and on the sides, soft shadow below the chin.
    float shade=.22*smoothstep(.67,.98,side)*(1.0-smoothstep(.82,1.04,h))
               +.17*(1.0-smoothstep(.18,.45,h))
               +.22*smoothstep(.95,1.11,h)*(1.0-smoothstep(.1,.78,side));
    vec3 c=mix(skin,vec3(.57,.23,.15),shade);
    if(bikini>.5){
        // The same fabric and binding on both halves of the suit.
        float high=step(.245,cut.y);
        float waist=cut.y-(1.0-side)*mix(.053,.013,high);
        float leg=-.164+mix(.279,.222,high)*smoothstep(.035,.49,u)*(1.0-smoothstep(.5,.93,u));
        float hem=.534+.029*high;
        float neck=mix(.81,.74,step(.5,u))+.07*smoothstep(.0,.5,side);
        float armhole=.865-.114*smoothstep(.59,.97,side);
        float body=min(h-hem,min(neck,armhole)-h);
        // The two straps pass continuously over the shoulders. At the top
        // the torso mesh narrows from 197 mm to 131 mm in half-width.
        float span=.197-.066*clamp((h-1.015)/.045,0.0,1.0)-.061*clamp((h-1.06)/.04,0.0,1.0);
        float strapWidth=mix(.014,.024,step(2.5,cut.x));
        float strap=strapWidth-abs(sin(3.14159*u)*span-.137);
        float edge=max(min(waist-h,h-leg),max(body,min(h-.68,strap*2.0)));
        if(edge>=0.0){
            c=fabric;
            if(cut.x>3.5){
                c=mix(c,trim,band(abs(fract(h*14.0)-.5),.16));
            }else if(cut.x>2.5){
                c=mix(c,trim,smoothstep(.67,.73,side));
            }else if(cut.x>1.5){
                vec2 dotUV=vec2(suit.x*14.0,h*7.0);
                dotUV.x+=.5*mod(floor(dotUV.y),2.0);
                c=mix(c,trim,1.0-smoothstep(.112,.18,length(fract(dotUV)-.5)));
            }
            c=mix(c,trim,.96*band(edge-.013,.008));
            c=mix(c,ink,.68*band(edge,.005));
        }
    }else if(h<.222){
        c=mix(fabric,ink,.48*band(h-.185,.031));
        c=mix(c,trim,.86*band(h-.207,.009));
        float cord=abs(u-.027-(.185-h)*.27);
        if(h<.18&&h>.08)c=mix(c,trim,band(cord,.008));
    }
    gl_FragColor=vec4(c*light+.055*smoothstep(.93,1.0,light),texture2D(u_texture,vec2(.5)).a);
}
