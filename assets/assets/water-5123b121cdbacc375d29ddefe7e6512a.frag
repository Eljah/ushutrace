#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif
varying vec4 info;       // fraction from left, depth, flow across and along in SI
varying vec2 plane;      // transverse and downstream coordinates, metres
varying vec3 sight;      // camera-space position and direction of sunlight
varying float opacity;
varying float flood;
uniform float clock;
uniform float weather;   // Weather.SUN, CLOUD, RAIN, FOG
uniform sampler2D u_texture;

float hash(vec2 p){
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float valueNoise(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);
}

// Material moving with the water. Crossfade two staggered, wrapped traces
// so velocity gradients cannot stretch the surface texture without bound.
float advect(vec2 p, vec2 flow, float phase){
    vec2 tt=fract(phase+vec2(0.,.5));
    vec2 a=p-flow*tt.x;
    vec2 b=p-flow*tt.y+vec2(37.,15.);
    float f=abs(2.*tt.x-1.);
    return mix(valueNoise(a),valueNoise(b),f*f*(3.-2.*f));
}

// A droplet expands and leaves a second, darker front. Shift both with the current.
float rings(vec2 p, vec2 v, float t){
    vec2 id=floor(p);
    float seed=hash(id);
    float age=fract(t*(.54+.45*seed)+seed*17.)*1.7;
    vec2 centre=.5+.45*(vec2(seed,hash(id+2.))-.5);
    float d=length(fract(p)-centre-v*(.07*age));
    float r=d-.235*age;
    float wave=(1.-smoothstep(.003,.025,abs(r)))-.32*(1.-smoothstep(.004,.028,abs(r+.035)));
    return wave*max(0.,1.-age)*smoothstep(0.,.08,age);
}

void main(){
    float sun=1.-step(.5,weather);
    float rain=step(1.5,weather)*(1.-step(2.5,weather));
    float fog=step(2.5,weather);
    vec2 v=info.zw;
    float t=clock;
    float edge=min(info.r,1.-info.r);
    float distanceLook=smoothstep(-4.,17.,sight.y);
    // Capillary waves lie across the flow, while foam stretches downstream.
    vec2 broad=vec2(.84,3.75);
    float swell=advect(plane*broad,v*broad*3.,t/3.);
    vec2 scale=vec2(1.88,9.4);
    float ripples=advect(plane*scale+vec2(.3,1.2)*swell,v*scale*2.,t*.5);
    float fine=valueNoise(plane*vec2(4.9,21.)+vec2(-t*.25,1.8*ripples-1.4*t));
    fine=mix(fine,.5,.76*distanceLook);
    float wind=1.+.27*rain-.32*fog;
    float shift=wind*(.49*(swell-.5)+.35*(ripples-.5)+.16*(fine-.5));
    float line=smoothstep(.53,.64,.66*ripples+.24*fine+.1*swell);
    float stream=advect(plane*vec2(6.4,1.7)+vec2(.92,.7)*ripples,v*vec2(25.6,6.8),t*.25);

    // Broken reflection of the wooded banks. Tree heights, trunk spacing and
    // the pale gaps between them stay on the reach as the ripples pass through.
    float along=plane.y+13.*step(.5,info.r)+shift*.66;
    float treeline=valueNoise(vec2(along*.38,6.1));
    float height=.089+.18*treeline+.044*distanceLook;
    float slope=height-edge+.35*shift;
    float wood=smoothstep(-.084,.015,slope);
    float stem=(plane.x+.41*along)*.63-edge*(.7+treeline)+.13*ripples+.23*shift;
    float twig=abs(fract(stem)-.5);
    float bark=1.-smoothstep(.008,.039,twig);
    float fork=abs(fract(stem+max(0.,edge-.08)*2.7)-.5);
    bark+=.7*(1.-smoothstep(.003,.019,fork));
    bark*=smoothstep(.012,.08,edge)*(1.-smoothstep(.22,.35,edge));
    wood=clamp(wood+.65*bark,0.,1.);
    vec3 forest=mix(vec3(.068,.084,.093),vec3(.285,.292,.181),treeline);
    forest+=vec3(.37,.347,.323)*bark*step(.56,hash(vec2(floor(stem),3.)));
    forest*=.89+.22*ripples;
    vec3 sky=mix(vec3(.68,.741,.783),vec3(.65,.829,.916),sun);
    sky=mix(sky,vec3(.412,.529,.629),rain);
    sky=mix(sky,vec3(.872,.873,.81),fog);
    sky+=.085*swell+.076*line;

    // Tea-brown May water. Direct view of sand in the shallows, bright sky
    // only at a slant or on upward-facing facets of the little waves.
    vec3 amber=mix(vec3(.29,.237,.187),vec3(.38,.244,.157),sun);
    vec3 shallows=mix(vec3(.557,.483,.375),vec3(.788,.559,.315),sun);
    float sand=1.-smoothstep(.09,.8,info.y+.09*(swell-.5));
    vec3 body=mix(amber,shallows,sand);
    body*=1.-.16*smoothstep(.8,2.4,info.y);
    body*=1.-.46*wood;
    body*=1.-.31*rain;
    float shine=clamp(.062+.55*distanceLook+.56*shift+.107*line+.12*rain+.16*fog,.02,.965);
    vec3 c=mix(body,mix(sky,forest,wood),shine);
    c+=vec3(.055,.043,.032)*(swell-.5)+vec3(.05,.053,.05)*(fine-.5);
    // Cream-coloured painted facets, long thin foam and the sunny track.
    float fast=smoothstep(.7,1.55,v.y);
    float lace=smoothstep(.81-.12*fast,.92-.08*fast,stream)*(.03+.15*v.y)*(.48+.52*line);
    c+=vec3(.79,.81,.75)*lace;
    c+=vec3(.84,.80,.69)*.35*(1.-smoothstep(.0,.005,abs(edge+.009*shift-.003)));
    if(sun>.5){
        float x=sight.x/(12.+sight.y*.8)+.30*sight.z+.37*shift;
        float track=(1.-smoothstep(.02,.24,abs(x)))*(.28+.72*distanceLook)*(1.-.81*wood);
        c=mix(c,vec3(1.,.788,.48),track*(.19+.47*line));
        float flash=smoothstep(.725,.835,ripples*.64+fine*.36);
        c+=vec3(1.,.878,.596)*flash*(.14+1.26*track);
    }
    if(rain>.5){
        float impact=rings(plane*1.3,v,t)+.62*rings(plane*2.1+13.1,v,t+1.71);
        c+=vec3(.67,.8,.89)*(.53*impact)*(1.-.68*distanceLook);
    }
    // Static sand ripples show through thin water. On exposed bars they
    // replace moving reflections, foam and rain rings entirely.
    if(info.y<.48){
        float grain=valueNoise(plane*vec2(3.6,10.5));
        float drift=valueNoise(plane*vec2(1.4,.61));
        float bedform=sin(plane.x*23.+plane.y*6.7+drift*9.);
        float wet=smoothstep(.001,.07,info.y);
        vec3 beach=mix(vec3(.65,.51,.37),vec3(.85,.68,.44),sun);
        beach*=1.-.21*rain-.18*wet-.12*edge;
        // The newly emerged margin is still damp. Keep the brightest
        // sand landward, with stationary, streaky grain on the exposed crest.
        float silt=valueNoise(plane*vec2(8.6,2.2)+drift);
        float flecks=valueNoise(plane*vec2(25.,18.));
        float seam=valueNoise(vec2(plane.x*5.+drift*1.8+grain*.35,plane.y*.64));
        float strand=smoothstep(.48,.83,seam)*(.4+.6*silt);
        vec3 dry=mix(vec3(.68,.59,.47),vec3(.88,.76,.59),sun)*(1.-.17*rain);
        float exposed=smoothstep(.0,.33,-info.y+.06*(drift-.5));
        beach=mix(beach,dry,exposed);
        beach+=(grain-.5)*.081+(drift-.5)*.083+bedform*.025*grain;
        float ripple=.14*(silt-.5)+.15*(flecks-.5)-.145*strand;
        ripple-=.14*smoothstep(.74,.92,flecks)*smoothstep(.55,.86,silt);
        beach+=ripple*vec3(1.,1.,.87)*(1.-wet);
        float strandline=abs(-info.y-.16+.038*(drift-.5)+.02*(silt-.5));
        beach-=vec3(.08,.065,.04)*(1.-smoothstep(.006,.04,strandline))*seam;
        // Dark, irregular saturation line on the wet side of a sand tongue.
        float rim=smoothstep(.001,.014,info.y)*(1.-smoothstep(.014,.056,info.y));
        beach-=vec3(.115,.109,.085)*rim*(.4+.6*drift);
        c=mix(beach,c,wet*mix(.66,1.,smoothstep(.07,.48,info.y)));
    }
    if(flood>0.){
        // Tea-coloured water over last autumn's litter, with patches
        // of silver sky broken up by the emergent alders and slow current.
        vec3 pool=mix(vec3(.138,.105,.068),forest,.22);
        pool+=vec3(.073,.047,.018)*(swell-.35);
        pool=mix(pool,sky,.10+.24*distanceLook+.17*line+.12*stream);
        pool+=vec3(.45,.52,.49)*smoothstep(.73,.88,ripples+.14*stream);
        c=mix(c,pool,.78*flood);
    }
    c=mix(c,vec3(.794,.807,.777),fog*(.075+.25*distanceLook));
    gl_FragColor=vec4(c,smoothstep(0.,1.,opacity))*texture2D(u_texture,vec2(.5,.5));
}
