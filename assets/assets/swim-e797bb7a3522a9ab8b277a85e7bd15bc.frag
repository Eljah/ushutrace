#ifdef GL_ES
precision mediump float;
#endif
uniform sampler2D u_texture;
uniform vec3 skin;
uniform vec3 fabric;
uniform vec3 trim;
uniform vec2 cut;
uniform vec2 detail; // projected visibility, stable personal seed
uniform float bikini;
varying vec2 suit;
const vec3 ink=vec3(.113,.125,.174);
float band(float x,float radius){
    return 1.0-smoothstep(radius-.005,radius+.005,abs(x));
}
// Short tapered strokes in the skin's coordinates. Only a few cells from
// the centre of the chest towards the collar have a hair in them.
float chestHair(vec2 uv){
    vec2 q=uv*vec2(17.0,18.0),cell=floor(q);
    vec3 r=fract(cell.x*vec3(.381,.721,.293)+cell.y*vec3(.573,.412,.813)
                 +detail.y*vec3(.219,.113,.737));
    r.xy=fract(r.xy+vec2(r.z*r.y,r.x*r.z)*6.7);
    vec2 p=fract(q)-.5-(r.xy-.5)*vec2(.48,.23);
    p.x+=p.y*(.20*sign(uv.x)+.82*(r.x-.5)+(.95+r.y)*p.y*sign(uv.x));
    float area=1.0-smoothstep(.09,.32,abs(uv.x)+.33*abs(uv.y-.79));
    float stroke=1.0-smoothstep(.005,.101,abs(p.x)+.12*abs(p.y));
    return stroke*(1.0-smoothstep(.19,.37,abs(p.y)))*area*step(.55,r.z);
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
    vec3 shadow=vec3(.57,.23,.15);
    // Soft planes at the collarbones, navel and spine. Their positions
    // stay fixed relative to the body even when the camera turns.
    float collar=h-.884-.078*smoothstep(.0,.28,u);
    shade+=.15*(1.0-smoothstep(.0,.045,abs(collar)))*(1.0-smoothstep(.2,.38,u));
    shade+=.12*smoothstep(.94,.995,u)*smoothstep(.16,.51,h)*(1.0-smoothstep(.81,1.04,h));
    shade+=.34*(1.0-smoothstep(.003,.023,length(vec2(1.45*u,h-.34))));
    vec3 c=mix(skin,shadow,shade);
    if(bikini>.5){
        // The same fabric and binding on both halves of the suit.
        float high=step(.245,cut.y);
        float waist=cut.y-(1.0-side)*mix(.053,.013,high);
        float leg=-.164+mix(.279,.222,high)*smoothstep(.035,.49,u)*(1.0-smoothstep(.5,.93,u));
        float hem=.521+.023*high;
        float neck=mix(.835,.74,step(.5,u))+.06*smoothstep(.0,.5,side);
        float armhole=.865-.114*smoothstep(.59,.97,side);
        float body=min(h-hem,min(neck,armhole)-h);
        // The two straps pass continuously over the shoulders. At the top
        // the torso mesh narrows from 193 mm to 126 mm in half-width.
        float span=.193-.067*clamp((h-1.015)/.045,0.0,1.0)-.063*clamp((h-1.06)/.04,0.0,1.0);
        float strapWidth=mix(.014,.024,step(2.5,cut.x));
        float strap=strapWidth-abs(sin(3.14159*u)*span-.137);
        float edge=max(min(waist-h,h-leg),max(body,min(h-.68,strap*2.0)));
        c=mix(c,shadow,.21*(1.0-smoothstep(.0,.043,abs(h-hem))));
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
            float front=1.0-smoothstep(.25,.51,u);
            float fold=1.0-smoothstep(.52,.696,h);
            c*=1.0-.22*front*fold*smoothstep(.48,.53,h);
            c+=trim*.09*front*(1.0-smoothstep(.0,.15,length(vec2(u-.16,h-.756))));
            c=mix(c,trim,.96*band(edge-.013,.008));
            c=mix(c,ink,.68*band(edge,.005));
        }
    }else if(h<.222){
        c=mix(fabric,ink,.48*band(h-.185,.031));
        c=mix(c,trim,.86*band(h-.207,.009));
        float cord=abs(u-.027-(.185-h)*.27);
        if(h<.18&&h>.08)c=mix(c,trim,band(cord,.008));
    }else if(u<.43){
        float front=1.0-smoothstep(.25,.43,u);
        float rib=h-.59-1.32*(u-.146)*(u-.146);
        float contour=.19*(1.0-smoothstep(.0,.063,abs(rib)))
                     +.10*(1.0-smoothstep(.0,.057,u))*(1.0-smoothstep(.08,.24,abs(h-.72)));
        c=mix(c,shadow,front*contour);
        if(h>.56&&h<.94){
            float d=length(vec2(u-.176,h-.68));
            c=mix(c,vec3(.65,.286,.19),.80*(1.0-smoothstep(.014,.028,d)));
            if(detail.x>0.0){
                c=mix(c,vec3(.39,.16,.12),.66*detail.x*(1.0-smoothstep(.003,.011,d)));
                float fade=smoothstep(.56,.65,h)*(1.0-smoothstep(.83,.94,h))*smoothstep(.031,.06,d);
                c=mix(c,vec3(.30,.17,.12),.64*detail.x*fade*chestHair(suit));
            }
        }
    }
    gl_FragColor=vec4(c*light+.023*smoothstep(.93,1.0,light),texture2D(u_texture,vec2(.5)).a);
}
