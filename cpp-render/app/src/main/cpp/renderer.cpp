#include <jni.h>
#include <GLES3/gl3.h>
#include <vector>
#include <stdexcept>
#include <cstdint>
namespace {
const char* vs=R"(#version 300 es
layout(location=0) in vec3 pos;
layout(location=1) in vec3 normal;
layout(location=2) in vec2 uv;
uniform mat4 vp,model;
out vec3 world,n;
out vec2 st;
void main(){vec4 p=model*vec4(pos,1.);world=p.xyz;n=transpose(inverse(mat3(model)))*normal;st=uv;gl_Position=vp*p;})";
const char* fs=R"(#version 300 es
precision highp float;
in vec3 world,n;in vec2 st;
uniform vec4 color;uniform vec3 eye,light,lightColor;uniform float ambient;
uniform sampler2D tex;uniform int textured;
out vec4 frag;
void main(){vec4 base=color;if(textured==1)base*=texture(tex,st);if(base.a<.01)discard;
vec3 N=normalize(n),L=normalize(light+vec3(0.00001));float d=max(dot(N,L),0.);
vec3 H=normalize(L+normalize(eye-world));float spec=pow(max(dot(N,H),0.),28.)*.14;
frag=vec4(base.rgb*(ambient+lightColor*d)+lightColor*spec,base.a);})";
GLuint shader(GLenum kind,const char* src){GLuint s=glCreateShader(kind);glShaderSource(s,1,&src,nullptr);glCompileShader(s);GLint ok=0;glGetShaderiv(s,GL_COMPILE_STATUS,&ok);if(!ok){char b[1024]={};glGetShaderInfoLog(s,sizeof(b),nullptr,b);glDeleteShader(s);throw std::runtime_error(b);}return s;}
struct Mesh{GLuint vao=0,vbo=0;GLsizei count=0;};
struct Engine{
 GLuint program=0;GLint vp,model,color,eye,light,lightColor,ambient,textured,tex;std::vector<Mesh> meshes;
 Engine(){GLuint a=shader(GL_VERTEX_SHADER,vs),b=shader(GL_FRAGMENT_SHADER,fs);program=glCreateProgram();glAttachShader(program,a);glAttachShader(program,b);glLinkProgram(program);glDeleteShader(a);glDeleteShader(b);GLint ok=0;glGetProgramiv(program,GL_LINK_STATUS,&ok);if(!ok){glDeleteProgram(program);throw std::runtime_error("Shader link failed");}
 vp=glGetUniformLocation(program,"vp");model=glGetUniformLocation(program,"model");color=glGetUniformLocation(program,"color");eye=glGetUniformLocation(program,"eye");light=glGetUniformLocation(program,"light");lightColor=glGetUniformLocation(program,"lightColor");ambient=glGetUniformLocation(program,"ambient");textured=glGetUniformLocation(program,"textured");tex=glGetUniformLocation(program,"tex");}
 ~Engine(){for(auto m:meshes){glDeleteBuffers(1,&m.vbo);glDeleteVertexArrays(1,&m.vao);}glDeleteProgram(program);}
};
Engine* ptr(jlong p){return reinterpret_cast<Engine*>(p);}
void uniform(JNIEnv* e,GLint loc,jfloatArray arr,int n){float v[16];e->GetFloatArrayRegion(arr,0,n,v);if(n==16)glUniformMatrix4fv(loc,1,GL_FALSE,v);else if(n==4)glUniform4fv(loc,1,v);else glUniform3fv(loc,1,v);}
}
extern "C" JNIEXPORT jlong JNICALL Java_com_shiva_cpprender_MainActivity_nativeInit(JNIEnv* e,jclass){try{return reinterpret_cast<jlong>(new Engine());}catch(const std::exception& ex){e->ThrowNew(e->FindClass("java/lang/RuntimeException"),ex.what());return 0;}}
extern "C" JNIEXPORT jint JNICALL Java_com_shiva_cpprender_MainActivity_nativeUpload(JNIEnv* e,jclass,jlong p,jfloatArray a){if(!p||!a)return -1;auto* x=ptr(p);int len=e->GetArrayLength(a);if(len<24||len%24)return -1;auto* data=e->GetFloatArrayElements(a,nullptr);if(!data)return -1;
 Mesh m; m.count=len/8;glGenVertexArrays(1,&m.vao);glBindVertexArray(m.vao);glGenBuffers(1,&m.vbo);glBindBuffer(GL_ARRAY_BUFFER,m.vbo);glBufferData(GL_ARRAY_BUFFER,static_cast<GLsizeiptr>(len)*sizeof(float),data,GL_STATIC_DRAW);e->ReleaseFloatArrayElements(a,data,JNI_ABORT);
 glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,GL_FALSE,32,(void*)0);glEnableVertexAttribArray(1);glVertexAttribPointer(1,3,GL_FLOAT,GL_FALSE,32,(void*)12);glEnableVertexAttribArray(2);glVertexAttribPointer(2,2,GL_FLOAT,GL_FALSE,32,(void*)24);if(glGetError()!=GL_NO_ERROR){glDeleteBuffers(1,&m.vbo);glDeleteVertexArrays(1,&m.vao);return -1;}x->meshes.push_back(m);return x->meshes.size()-1;}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeBegin(JNIEnv* e,jclass,jlong p,jint w,jint h,jfloatArray vp,jfloatArray eye,jfloatArray bg,jfloatArray light,jfloatArray lc,jfloat ambient){if(!p)return;auto* x=ptr(p);float c[3];e->GetFloatArrayRegion(bg,0,3,c);glViewport(0,0,w,h);glClearColor(c[0],c[1],c[2],1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glEnable(GL_DEPTH_TEST);glDisable(GL_BLEND);glUseProgram(x->program);uniform(e,x->vp,vp,16);uniform(e,x->eye,eye,3);uniform(e,x->light,light,3);uniform(e,x->lightColor,lc,3);glUniform1f(x->ambient,ambient);glUniform1i(x->tex,0);}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeObject(JNIEnv* e,jclass,jlong p,jint mesh,jfloatArray model,jfloatArray color,jint texture){if(!p)return;auto* x=ptr(p);if(mesh<0||static_cast<size_t>(mesh)>=x->meshes.size())return;uniform(e,x->model,model,16);uniform(e,x->color,color,4);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,texture);glUniform1i(x->textured,texture!=0);auto m=x->meshes[mesh];glBindVertexArray(m.vao);glDrawArrays(GL_TRIANGLES,0,m.count);}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeRelease(JNIEnv*,jclass,jlong p){delete ptr(p);}
