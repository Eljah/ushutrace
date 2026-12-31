attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
varying vec2 suit;
void main(){
    suit=a_texCoord0;
    gl_Position=u_projTrans*a_position;
    gl_Position.z=2.0*dot(a_color.rg,vec2(256.0,1.0))/257.0-1.0;
}
