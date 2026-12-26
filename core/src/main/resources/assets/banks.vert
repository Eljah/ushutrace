attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
varying vec4 pigment;
varying vec2 plane;
void main(){
    gl_Position = u_projTrans * a_position;
    plane = a_texCoord0;
    pigment = a_color;
}
