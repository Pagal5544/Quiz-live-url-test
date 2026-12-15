#include <jni.h>
#include <GLES3/gl3.h>
#include <cmath>
#include <vector>
#include <stdexcept>
#include <string>
#include <android/log.h>
namespace {
constexpr float PI=3.14159265359f;
const char* vs=R"(#version 300 es
layout(location=0) in vec3 a;
uniform vec3 pos,scale,cam;
uniform float yaw,aspect;
out vec3 world,norm;
void main(){
 float c=cos(yaw),s=sin(yaw);
 mat3 R=mat3(c,0.,-s,0.,1.,0.,s,0.,c);
 world=pos+R*(a*scale);
 norm=normalize(R*(a/scale));
 vec3 v=world-cam;
 float z=-v.z;
 gl_Position=vec4(v.x*1.65/aspect,v.y*1.65,z*1.002-0.2,z);
})";
const char* fs=R"(#version 300 es
precision highp float;
in vec3 world,norm;
uniform vec3 tint,cam;
uniform float clock,textureMode;
out vec4 frag;
void main(){
 vec3 n=normalize(norm);
 float sun=max(dot(n,normalize(vec3(-.4,.85,.35))),0.);
 float caustic=pow(max(0.,sin(world.x*7.+sin(world.z*5.+clock*1.2)*2.)*sin(world.z*8.-clock)),5.);
 float grain=sin(world.x*43.)*sin(world.y*37.)*sin(world.z*41.);
 float scales=sin(world.x*22.+sin(world.y*35.)*1.3)*sin(world.y*30.+world.z*12.);
 float pattern=1.+.12*grain+textureMode*.16*scales;
 vec3 col=tint*(.37+.63*sun)*pattern+vec3(.12,.25,.19)*caustic*max(n.y,0.);
 float fog=1.-exp(-length(world-cam)*.065);
 frag=vec4(mix(col,vec3(.035,.25,.26),fog),1.);
})";
const char* bvs=R"(#version 300 es
out vec2 uv;
void main(){vec2 q=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));uv=q;gl_Position=vec4(q*2.-1.,0.,1.);})";
const char* bfs=R"(#version 300 es
precision mediump float;
in vec2 uv;uniform float clock;out vec4 frag;
void main(){float ray=pow(max(0.,sin(uv.x*24.+uv.y*3.+sin(clock*.25))),10.)*.075;
vec3 c=mix(vec3(.018,.11,.15),vec3(.10,.43,.40),clamp(uv.y,0.,1.));
frag=vec4(c+ray*vec3(.6,1.,.9)*uv.y,1.);})";
GLuint shader(GLenum kind,const char* src){
 GLuint s=glCreateShader(kind);glShaderSource(s,1,&src,nullptr);glCompileShader(s);
 GLint ok;glGetShaderiv(s,GL_COMPILE_STATUS,&ok);
 if(!ok){char log[1024];glGetShaderInfoLog(s,1024,nullptr,log);glDeleteShader(s);throw std::runtime_error(log);}return s;
}
GLuint program(const char* v,const char* f){
 GLuint a=shader(GL_VERTEX_SHADER,v),b=shader(GL_FRAGMENT_SHADER,f),p=glCreateProgram();
 glAttachShader(p,a);glAttachShader(p,b);glLinkProgram(p);glDeleteShader(a);glDeleteShader(b);
 GLint ok;glGetProgramiv(p,GL_LINK_STATUS,&ok);if(!ok){char log[1024];glGetProgramInfoLog(p,1024,nullptr,log);glDeleteProgram(p);throw std::runtime_error(log);}return p;
}
struct Engine{
 GLuint p=0,bg=0,vao=0,vbo=0;int count=0;float t=0, cx=0;
 GLint pos,scale,tint,yaw,tex,cam,aspect,clock;
 Engine(){
 p=program(vs,fs);bg=program(bvs,bfs);
 pos=glGetUniformLocation(p,"pos");scale=glGetUniformLocation(p,"scale");tint=glGetUniformLocation(p,"tint");yaw=glGetUniformLocation(p,"yaw");tex=glGetUniformLocation(p,"textureMode");cam=glGetUniformLocation(p,"cam");aspect=glGetUniformLocation(p,"aspect");clock=glGetUniformLocation(p,"clock");
 std::vector<float> v;auto add=[&](int i,int j){float a=PI*i/14,b=2*PI*j/24;v.insert(v.end(),{std::sin(a)*std::cos(b),std::cos(a),std::sin(a)*std::sin(b)});};
 for(int i=0;i<14;i++)for(int j=0;j<24;j++){add(i,j);add(i+1,j);add(i+1,j+1);add(i,j);add(i+1,j+1);add(i,j+1);}
 count=v.size()/3;glGenVertexArrays(1,&vao);glBindVertexArray(vao);glGenBuffers(1,&vbo);glBindBuffer(GL_ARRAY_BUFFER,vbo);glBufferData(GL_ARRAY_BUFFER,v.size()*sizeof(float),v.data(),GL_STATIC_DRAW);glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,GL_FALSE,0,nullptr);
 }
 ~Engine(){glDeleteBuffers(1,&vbo);glDeleteVertexArrays(1,&vao);glDeleteProgram(p);glDeleteProgram(bg);}
 void obj(float x,float y,float z,float a,float b,float c,float r,float g,float blue,float angle=0,float tx=0){
 glUniform3f(pos,x,y,z);glUniform3f(scale,a,b,c);glUniform3f(tint,r,g,blue);glUniform1f(yaw,angle);glUniform1f(tex,tx);glDrawArrays(GL_TRIANGLES,0,count);
 }
 void render(int w,int h,float time,float duration,float speed){
 t=time;float u=t/duration;float fx= t*speed+.42f*std::sin(t*1.8f),fy=.3f*std::sin(t*2.f),fz=.65f*std::sin(t*1.1f);
 float gap=2.75f-1.35f*u+.4f*std::sin(t*.9f);float x=fx-gap-1.25f,y=-.32f+.13f*std::sin(t*1.5f),z=.25f*std::sin(t);
 cx=fx-gap*.5f-.3f;
 glViewport(0,0,w,h);glClear(GL_DEPTH_BUFFER_BIT);glDisable(GL_DEPTH_TEST);glBindVertexArray(vao);glUseProgram(bg);glUniform1f(glGetUniformLocation(bg,"clock"),t);glDrawArrays(GL_TRIANGLES,0,3);
 glEnable(GL_DEPTH_TEST);glUseProgram(p);glUniform3f(cam,cx,0.f,9.3f);glUniform1f(aspect,float(w)/h);glUniform1f(clock,t);
 obj(cx,-3.15f,-1,32,.55f,16,.32f,.30f,.17f,0,1);
 for(int i=-3;i<=3;i++){float k=std::floor(cx/2.f)+i;obj(k*2,-2.55f,-1.5f+std::sin(k)*2,.7f,.35f,.6f,.21f,.27f,.19f,k,1);}
 // Crocodile: elongated trunk, flattened snout, articulated tail, four limbs, eyes.
 obj(x,y,z,1.02f,.36f,.35f,.25f,.35f,.14f,0,1);
 obj(x+.93f,y+.02f,z,.52f,.27f,.31f,.28f,.37f,.15f,0,1);
 obj(x+1.46f,y-.04f,z,.62f,.14f,.24f,.33f,.40f,.19f,0,1);
 obj(x+1.43f,y-.18f,z,.59f,.095f,.22f,.49f,.48f,.28f,0,1);
 for(int side=-1;side<=1;side+=2){
 obj(x+1.f,y+.19f,z+side*.23f,.115f,.11f,.10f,.18f,.24f,.10f);
 obj(x+1.045f,y+.215f,z+side*.285f,.065f,.065f,.035f,.86f,.67f,.19f);
 obj(x+1.065f,y+.215f,z+side*.309f,.024f,.055f,.018f,.015f,.02f,.014f);
 for(int j=0;j<2;j++){float lx=x+.62f-j*1.27f;float swing=.14f*std::sin(t*4+j+side);
 obj(lx-.12f,y-.23f,z+side*.36f,.35f,.115f,.19f,.24f,.31f,.13f,side*(.7f+swing),1);
 obj(lx-.32f,y-.31f,z+side*.57f,.25f,.08f,.14f,.29f,.34f,.15f,side*.2f,1);}
 }
 for(int i=0;i<9;i++){float k=i*.26f;float bend=.5f*(i/8.f)*std::sin(t*3.5f-k*1.8f);float taper=1-i*.095f;obj(x-.78f-k,y-.025f*i,z+bend,.31f,.28f*taper,.26f*taper,.24f,.34f,.13f,bend*.4f,1);}
 for(int i=0;i<9;i++){obj(x-.83f+i*.21f,y+.31f,z,.105f,.09f,.13f,.19f,.26f,.10f);}
 // Colorful fish with striped body, eye, dorsal fin and sweeping tail.
 obj(fx,fy,fz,.48f,.25f,.18f,.98f,.46f,.08f,0,1);
 obj(fx+.23f,fy,fz,.26f,.21f,.17f,.95f,.73f,.11f);
 obj(fx-.15f,fy,fz,.10f,.24f,.182f,.10f,.67f,.94f);
 obj(fx-.31f,fy,fz,.075f,.16f,.15f,.14f,.77f,.82f);
 float flap=.55f*std::sin(t*9.f);
 obj(fx-.56f,fy+.11f,fz+.18f*std::sin(t*9),.23f,.13f,.055f,.96f,.26f,.15f,flap);
 obj(fx-.56f,fy-.11f,fz+.18f*std::sin(t*9),.23f,.13f,.055f,.98f,.55f,.06f,flap);
 obj(fx-.06f,fy+.24f,fz,.23f,.10f,.055f,.15f,.67f,.95f);
 for(int side=-1;side<=1;side+=2){
 obj(fx+.31f,fy+.07f,fz+side*.145f,.07f,.07f,.04f,.95f,.95f,.78f);
 obj(fx+.33f,fy+.07f,fz+side*.18f,.035f,.041f,.02f,.015f,.025f,.03f);
 obj(fx-.04f,fy-.08f,fz+side*.17f,.19f,.085f,.04f,.12f,.7f,.9f,side*flap);
 }
 // Suspended particulate matter.
 for(int i=0;i<34;i++){float k=std::floor(cx/8.f)*8.f;float px=k+std::fmod(i*1.317f+t*.12f,16.f)-8;float py=-2.4f+std::fmod(i*.731f+t*.08f,5.f);float pz=-2.5f+std::fmod(i*1.93f,5.f);obj(px,py,pz,.013f,.013f,.013f,.38f,.65f,.53f);}
 }
};
}
extern "C" JNIEXPORT jlong JNICALL Java_com_shiva_cpprender_MainActivity_nativeInit(JNIEnv* env,jclass){
 try{return reinterpret_cast<jlong>(new Engine());}catch(const std::exception& e){env->ThrowNew(env->FindClass("java/lang/RuntimeException"),e.what());return 0;}
}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeDraw(JNIEnv*,jclass,jlong ptr,jint w,jint h,jfloat t,jfloat duration,jfloat speed){if(ptr&&w>0&&h>0)reinterpret_cast<Engine*>(ptr)->render(w,h,t,duration,speed);}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeRelease(JNIEnv*,jclass,jlong ptr){delete reinterpret_cast<Engine*>(ptr);}
