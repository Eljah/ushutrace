attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
uniform vec4 part0;
uniform vec4 part1;
uniform vec4 part2;
uniform vec4 part3;
varying vec4 idle;
varying vec4 pull;
varying vec2 garment;
void main(){
    garment=a_texCoord0;
    idle=vec4(part0.xy,part1.xy)+a_texCoord0.xyxy*vec4(part0.zw,part1.zw);
    pull=vec4(part2.xy,part3.xy)+a_texCoord0.xyxy*vec4(part2.zw,part3.zw);
    gl_Position=u_projTrans*a_position;
    gl_Position.z=2.0*dot(a_color.rg,vec2(256.0,1.0))/257.0-1.0;
}
