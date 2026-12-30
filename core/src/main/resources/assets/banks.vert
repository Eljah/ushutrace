attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
varying vec4 pigment;
varying vec2 plane;
varying vec2 talus;
void main(){
    gl_Position = u_projTrans * a_position;
    plane = a_texCoord0;
    pigment = a_color;
    talus = vec2(0.);
    if(plane.x>64.){
        plane.x-=100.;
        talus=vec2(1.,32.*a_color.a);
        pigment.a=1.;
    }
}
