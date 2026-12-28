attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
// Columns of the four source drawings, in idle A/B, pull A/B order.
uniform vec4 atlasU[21];
uniform vec4 atlasV[7];
varying vec4 idle;
varying vec4 pull;
varying vec2 panel;
void main(){
    vec4 u=atlasU[int(a_texCoord0.x)];
    vec4 v=atlasV[int(a_texCoord0.y)];
    idle=vec4(u.x,v.x,u.y,v.y);
    pull=vec4(u.z,v.z,u.w,v.w);
    panel=vec2(mod(a_texCoord0.x,3.0)-1.0,1.0-a_texCoord0.y/3.0);
    gl_Position=u_projTrans*a_position;
    gl_Position.z=2.0*dot(a_color.rg,vec2(256.0,1.0))/257.0-1.0;
}
