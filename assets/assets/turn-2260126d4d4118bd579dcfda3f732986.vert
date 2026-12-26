attribute vec4 a_position;
attribute vec4 a_color;
attribute vec2 a_texCoord0;
uniform mat4 u_projTrans;
uniform vec4 basis;
uniform vec4 centres;
uniform vec4 scale;
uniform vec2 limits;
varying vec4 sampleUV;

void main(){
    // Project the same location in the moving frame into both adjacent turntable views.
    float x=a_texCoord0.x, y=a_texCoord0.y;
    vec4 projected=vec4(basis.x*x+basis.y*y,basis.x*y-basis.y*x,
                        basis.z*x+basis.w*y,basis.z*y-basis.w*x);
    sampleUV=centres+clamp(projected*scale,-limits.xyxy,limits.xyxy);
    gl_Position=u_projTrans*a_position;
}
