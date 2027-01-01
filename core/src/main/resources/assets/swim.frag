#ifdef GL_ES
precision mediump float;
#endif
uniform sampler2D u_texture;
uniform vec3 skin;
uniform vec3 fabric;
uniform vec3 trim;
uniform vec2 cut;
uniform vec3 foam;
uniform float bikini;
varying vec2 suit;
const vec3 ink=vec3(.113,.125,.174);
const vec3 webbing=vec3(.165,.225,.248);
const vec3 piping=vec3(.76,.97,.89);
float band(float x,float radius){
    return 1.0-smoothstep(radius-.005,radius+.005,abs(x));
}
void main(){
    // One continuous pattern. u=0 is the zipper, .5 the armhole, 1 the back.
    float u=abs(suit.x),h=suit.y;
    float side=1.0-abs(2.0*u-1.0);
    float light=.92+.09*cos(6.283*(u-.08))+.035*sin(3.142*suit.x);
    vec3 c=skin;
    float waist=.222;
    if(bikini>.5){
        // The same fabric and binding on both halves of the suit.
        float high=step(.245,cut.y);
        waist=cut.y-(1.0-side)*mix(.053,.013,high);
        float leg=-.164+mix(.279,.222,high)*smoothstep(.035,.49,u)*(1.0-smoothstep(.5,.93,u));
        float strap=abs(side-.70);
        float strapWidth=mix(.046,.092,step(2.5,cut.x));
        float top=.54+strapWidth*.4;
        bool briefs=h<waist&&h>leg;
        if(briefs||(h>top&&h<.705)||(h>=.705&&h<1.058&&strap<strapWidth)){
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
            float edge=briefs?min(waist-h,h-leg):min(h-top,abs(h-.705));
            c=mix(c,trim,.96*band(edge-.018,.012));
            c=mix(c,ink,.68*band(edge,.007));
        }
    }else if(h<waist){
        c=mix(fabric,ink,.48*band(h-.185,.031));
        c=mix(c,trim,.86*band(h-.207,.009));
        float cord=abs(u-.027-(.185-h)*.27);
        if(h<.18&&h>.08)c=mix(c,trim,band(cord,.008));
    }
    // Orange foam, bound armholes and reflective shoulder tapes.
    float collar=mix(.825,.945,step(.5,u))+.245*smoothstep(.015,.195,side);
    float hole=.61+.47*(1.0-smoothstep(.48,.90,side));
    float edge=min(min(collar,hole)-h,h-.372);
    if(edge>=0.0){
        light=.82+.18*cos(6.283*(u-.08))+.085*sin(3.142*suit.x);
        float panel=abs(side-.38);
        c=foam*(.93+.10*cos(14.0*side)+.07*cos(26.0*h));
        c=mix(c,vec3(1.0,.83,.34),.86*band(panel-.215,.012));
        c=mix(c,ink,.65*band(panel-.24,.009));
        if(u<.5){
            c=mix(c,ink,band(u,.029));
            c=mix(c,vec3(.82,.84,.78),band(u,.008)*(.58+.32*sin(165.0*h)));
        }else{
            c=mix(c,ink,.65*band(u-.985,.005));
        }
        if(h>.805&&h<.915&&panel<.093){
            c=mix(ink,piping,.92*band(panel,.074)*band(h-.86,.044));
        }
        float belt=min(abs(h-.455),abs(h-.666));
        if(belt<.041){
            c=mix(ink,webbing,band(belt,.031));
            c=mix(c,piping,.54*band(belt-.022,.004));
            if(u<.065)c=mix(ink,vec3(.59,.68,.65),band(u,.051)*band(belt,.033)*(1.0-band(u,.028)));
        }
        c=mix(ink,c,smoothstep(.012,.030,edge));
        c=mix(c,vec3(1.0,.82,.43),.56*band(edge-.038,.007));
    }else if(h>.31&&h<.372){
        light*=mix(1.0,.64,smoothstep(.31,.372,h));
    }
    gl_FragColor=vec4(c*light+.055*smoothstep(.93,1.0,light),texture2D(u_texture,vec2(.5)).a);
}
