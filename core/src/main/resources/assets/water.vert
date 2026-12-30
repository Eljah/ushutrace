attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
// Height of the boat on screen, pixels/metre, centre x, sun across the view.
uniform vec4 camera;
uniform float planeSlope; // lens divided by the sine of the viewing angle
varying vec4 info;
varying vec2 plane;
varying vec3 sight;
varying float opacity;
varying float flood;
void main(){
    // Restore perspective-correct interpolation after RiverView's CPU projection.
    vec2 view=(a_position.xy-camera.zx)/camera.y;
    float inverseW=clamp(1.-view.y*planeSlope,.075,3.03);
    gl_Position=(u_projTrans*a_position)/inverseW;
    plane=vec2(a_texCoord0.x,floor(a_texCoord0.y));
    // The low two bits carry occlusion. Half a metre marks inundated forest.
    flood=step(.5,fract(a_texCoord0.y));
    opacity=1.-4.*(fract(a_texCoord0.y)-.5*flood);
    // Decode at vertices so interpolation is linear in metres and m/s.
    float h=a_color.g*255.-80.;
    h/=h<0.?72.:87.5;
    info=vec4(a_color.r,h*abs(h),(a_color.a*255.-128.)*.005,2.55*a_color.b);
    sight=vec3(view/inverseW,camera.w);
}
