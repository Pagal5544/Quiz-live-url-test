#include <jni.h>
#include <GLES3/gl3.h>
#include <vector>
#include <stdexcept>
#include <cstdint>
namespace {
const char* vs=R"(#version 300 es
precision highp float;
precision highp int;
layout(location=0) in vec3 pos;
layout(location=1) in vec3 normal;
layout(location=2) in vec2 uv;
uniform mat4 vp,model,lightVP;
uniform highp int water;
uniform float clock;
out vec3 world,n;
out vec2 st;
out vec4 shadowCoord;
void main(){
 vec4 p=model*vec4(pos,1.);
 if(water==1){p.y+=.028*sin(p.x*2.5+p.z*1.6-clock*1.7)+.016*sin(p.z*5.2-p.x*3.8+clock*2.2);}
 world=p.xyz;n=transpose(inverse(mat3(model)))*normal;st=uv;shadowCoord=lightVP*p;gl_Position=vp*p;
})";
const char* fs=R"(#version 300 es
precision highp float;
precision highp int;
in vec3 world,n;in vec2 st;in vec4 shadowCoord;
uniform vec4 color;
uniform vec3 eye,light,lightColor,background;
uniform float ambient,roughness,metallic,normalStrength,clock,fogDensity,exposure;
uniform sampler2D tex,normalTex,shadowTex;
uniform highp int textured,hasNormal,shadows,water;
out vec4 frag;
const float PI=3.14159265;
vec3 fresnel(float x,vec3 f0){return f0+(1.-f0)*pow(1.-clamp(x,0.,1.),5.);}
float visibility(vec3 N,vec3 L){
 if(shadows==0)return 1.;
 vec3 q=shadowCoord.xyz/shadowCoord.w*.5+.5;
 if(q.x<=0.||q.x>=1.||q.y<=0.||q.y>=1.||q.z<=0.||q.z>=1.)return 1.;
 float bias=max(.00035,.0017*(1.-max(dot(N,L),0.)));
 vec2 stepUV=1./vec2(textureSize(shadowTex,0));float sum=0.;
 for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++){float d=texture(shadowTex,q.xy+vec2(float(x),float(y))*stepUV).r;sum+=q.z-bias<=d?1.:0.;}
 return sum/9.;
}
vec3 mappedNormal(vec3 N){
 vec3 dp1=dFdx(world),dp2=dFdy(world);
 vec2 duv1=dFdx(st),duv2=dFdy(st);
 vec3 dp2p=cross(dp2,N),dp1p=cross(N,dp1);
 vec3 T=dp2p*duv1.x+dp1p*duv2.x;
 vec3 B=dp2p*duv1.y+dp1p*duv2.y;
 float m=max(dot(T,T),dot(B,B));
 if(m<1e-12)return N;
 float inv=inversesqrt(m);
 vec3 map=texture(normalTex,st).xyz*2.-1.;
 map.xy*=normalStrength;
 return normalize(mat3(T*inv,B*inv,N)*map);
}
void main(){
 vec4 base=color;if(textured==1)base*=texture(tex,st);
 vec3 N=normalize(n);if(!gl_FrontFacing)N=-N;
 if(hasNormal==1)N=mappedNormal(N);
 if(base.a<.025)discard;
 vec3 L=normalize(light+vec3(.000001)),V=normalize(eye-world+vec3(.000001)),H=normalize(V+L+vec3(.000001));
 vec3 albedo=pow(clamp(base.rgb,0.,1.),vec3(2.2));
 float nl=max(dot(N,L),0.),nv=max(dot(N,V),.001),nh=max(dot(N,H),0.),vh=max(dot(V,H),0.);
 float a=roughness*roughness,a2=a*a,denom=nh*nh*(a2-1.)+1.;
 float D=a2/max(PI*denom*denom,.000001),k=pow(roughness+1.,2.)*.125;
 float G=nv/(nv*(1.-k)+k)*nl/(nl*(1.-k)+k);
 vec3 F=fresnel(vh,mix(vec3(.04),albedo,metallic));
 vec3 diffuse=(1.-F)*(1.-metallic)*albedo;
 vec3 spec=D*G*F/max(4.*nv*nl,.001);
 float shadow=visibility(N,L);
 vec3 hemi=mix(vec3(.58,.52,.42),vec3(.84,.93,1.08),N.y*.5+.5);
 vec3 linear=albedo*ambient*hemi+(diffuse/PI+spec)*lightColor*nl*shadow*2.8;
 if(water==1){
  float w1=world.x*2.5+world.z*1.6-clock*1.7;
  float w2=world.z*5.2-world.x*3.8+clock*2.2;
  float w3=world.x*12.7+world.z*9.3-clock*3.1;
  N=normalize(vec3(-(.07*cos(w1)-.061*cos(w2)+.022*cos(w3)),1.,-(.045*cos(w1)+.083*cos(w2)+.016*cos(w3))));
  if(dot(N,V)<0.)N=-N;
  vec3 R=reflect(-V,N);float fre=.025+.975*pow(1.-clamp(dot(N,V),0.,1.),5.);
  vec3 sky=mix(vec3(.15,.28,.30),vec3(.52,.68,.80),clamp(R.y,0.,1.));
  float sparkle=pow(max(dot(reflect(-L,N),V),0.),110.)*2.0;
  float wave=.5+.5*sin(w1+w2*.35);
  linear=mix(albedo*(.72+.24*wave)*(.65+.35*shadow),sky,fre)+lightColor*sparkle*shadow;
 }
 float fog=1.-exp(-max(0.,fogDensity)*length(world-eye));
 linear=mix(linear,pow(clamp(background,0.,1.),vec3(2.2)),fog);
 linear=max(linear*exposure,vec3(0.));
 // Soft highlight shoulder while preserving normal diffuse brightness.
 linear=linear/(1.+.28*linear);
 frag=vec4(pow(clamp(linear,0.,1.),vec3(1./2.2)),1.);
})";
const char* sv=R"(#version 300 es
precision highp float;
precision highp int;
layout(location=0) in vec3 pos;
layout(location=2) in vec2 uv;
uniform mat4 lightVP,model;
out vec2 st;
void main(){st=uv;gl_Position=lightVP*model*vec4(pos,1.);}
)";
const char* sf=R"(#version 300 es
precision highp float;
precision highp int;
in vec2 st;uniform vec4 color;uniform sampler2D tex;uniform int textured;
void main(){float a=color.a;if(textured==1)a*=texture(tex,st).a;if(a<.025)discard;}
)";
GLuint shader(GLenum kind,const char* src){GLuint s=glCreateShader(kind);glShaderSource(s,1,&src,nullptr);glCompileShader(s);GLint ok=0;glGetShaderiv(s,GL_COMPILE_STATUS,&ok);if(!ok){char b[2048]={};glGetShaderInfoLog(s,sizeof(b),nullptr,b);glDeleteShader(s);throw std::runtime_error(b);}return s;}
GLuint link(const char* v,const char* f){GLuint a=shader(GL_VERTEX_SHADER,v),b=0,p=0;try{b=shader(GL_FRAGMENT_SHADER,f);p=glCreateProgram();glAttachShader(p,a);glAttachShader(p,b);glLinkProgram(p);GLint ok=0;glGetProgramiv(p,GL_LINK_STATUS,&ok);if(!ok){char log[2048]={};glGetProgramInfoLog(p,sizeof(log),nullptr,log);throw std::runtime_error(log);}}catch(...){glDeleteShader(a);if(b)glDeleteShader(b);if(p)glDeleteProgram(p);throw;}glDeleteShader(a);glDeleteShader(b);return p;}
struct Mesh{GLuint vao=0,vbo=0;GLsizei count=0;};
struct Engine{
 GLuint program=0,shadowProgram=0,fbo=0,depth=0;GLint savedFbo=0;bool shadowPass=false,shadowFailed=false;static constexpr int shadowSize=1536;
 GLint vp,model,color,eye,light,lightColor,ambient,textured,tex,normalTex,hasNormal,roughness,metallic,normalStrength,clock,water,shadows,shadowTex,lightVP,background,fogDensity,exposure;
 GLint sLightVP,sModel,sColor,sTextured,sTex;std::vector<Mesh> meshes;
 Engine(){program=link(vs,fs);try{shadowProgram=link(sv,sf);}catch(...){glDeleteProgram(program);throw;}
 #define U(x) x=glGetUniformLocation(program,#x)
 U(vp);U(model);U(color);U(eye);U(light);U(lightColor);U(ambient);U(textured);U(tex);U(normalTex);U(hasNormal);U(roughness);U(metallic);U(normalStrength);U(clock);U(water);U(shadows);U(shadowTex);U(lightVP);U(background);U(fogDensity);U(exposure);
 #undef U
 sLightVP=glGetUniformLocation(shadowProgram,"lightVP");sModel=glGetUniformLocation(shadowProgram,"model");sColor=glGetUniformLocation(shadowProgram,"color");sTextured=glGetUniformLocation(shadowProgram,"textured");sTex=glGetUniformLocation(shadowProgram,"tex");}
 bool initShadow(){if(fbo)return true;if(shadowFailed)return false;
 GLint old=0;glGetIntegerv(GL_FRAMEBUFFER_BINDING,&old);glGenTextures(1,&depth);glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,depth);
 glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT24,shadowSize,shadowSize,0,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,nullptr);
 glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
 glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
 glGenFramebuffers(1,&fbo);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depth,0);
 GLenum none=GL_NONE;glDrawBuffers(1,&none);glReadBuffer(GL_NONE);bool ok=glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE&&glGetError()==GL_NO_ERROR;
 glBindFramebuffer(GL_FRAMEBUFFER,old);glActiveTexture(GL_TEXTURE0);
 if(!ok){glDeleteFramebuffers(1,&fbo);glDeleteTextures(1,&depth);fbo=depth=0;shadowFailed=true;while(glGetError()!=GL_NO_ERROR){};}return ok;}
 ~Engine(){for(auto m:meshes){glDeleteBuffers(1,&m.vbo);glDeleteVertexArrays(1,&m.vao);}if(fbo)glDeleteFramebuffers(1,&fbo);if(depth)glDeleteTextures(1,&depth);glDeleteProgram(program);glDeleteProgram(shadowProgram);}
};
Engine* ptr(jlong p){return reinterpret_cast<Engine*>(p);}
void uniform(JNIEnv* e,GLint loc,jfloatArray arr,int n){if(loc<0)return;float v[16];e->GetFloatArrayRegion(arr,0,n,v);if(n==16)glUniformMatrix4fv(loc,1,GL_FALSE,v);else if(n==4)glUniform4fv(loc,1,v);else glUniform3fv(loc,1,v);}
void draw(Engine* x,int mesh){if(mesh<0||static_cast<size_t>(mesh)>=x->meshes.size())return;auto m=x->meshes[mesh];glBindVertexArray(m.vao);glDrawArrays(GL_TRIANGLES,0,m.count);}
}
extern "C" JNIEXPORT jlong JNICALL Java_com_shiva_cpprender_MainActivity_nativeInit(JNIEnv* e,jclass){try{return reinterpret_cast<jlong>(new Engine());}catch(const std::exception& ex){e->ThrowNew(e->FindClass("java/lang/RuntimeException"),ex.what());return 0;}}
extern "C" JNIEXPORT jint JNICALL Java_com_shiva_cpprender_MainActivity_nativeUpload(JNIEnv* e,jclass,jlong p,jfloatArray a){if(!p||!a)return -1;auto* x=ptr(p);int len=e->GetArrayLength(a);if(len<24||len%24)return -1;auto* data=e->GetFloatArrayElements(a,nullptr);if(!data)return -1;
 Mesh m;m.count=len/8;glGenVertexArrays(1,&m.vao);glBindVertexArray(m.vao);glGenBuffers(1,&m.vbo);glBindBuffer(GL_ARRAY_BUFFER,m.vbo);glBufferData(GL_ARRAY_BUFFER,static_cast<GLsizeiptr>(len)*sizeof(float),data,GL_STATIC_DRAW);e->ReleaseFloatArrayElements(a,data,JNI_ABORT);
 glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,GL_FALSE,32,(void*)0);glEnableVertexAttribArray(1);glVertexAttribPointer(1,3,GL_FLOAT,GL_FALSE,32,(void*)12);glEnableVertexAttribArray(2);glVertexAttribPointer(2,2,GL_FLOAT,GL_FALSE,32,(void*)24);if(glGetError()!=GL_NO_ERROR){glDeleteBuffers(1,&m.vbo);glDeleteVertexArrays(1,&m.vao);return -1;}x->meshes.push_back(m);return x->meshes.size()-1;}
extern "C" JNIEXPORT jboolean JNICALL Java_com_shiva_cpprender_MainActivity_nativeShadowBegin(JNIEnv* e,jclass,jlong p,jfloatArray vp){if(!p)return JNI_FALSE;auto* x=ptr(p);if(!x->initShadow())return JNI_FALSE;glGetIntegerv(GL_FRAMEBUFFER_BINDING,&x->savedFbo);glBindFramebuffer(GL_FRAMEBUFFER,x->fbo);
 glViewport(0,0,Engine::shadowSize,Engine::shadowSize);glEnable(GL_DEPTH_TEST);glDepthMask(GL_TRUE);glClearDepthf(1);glClear(GL_DEPTH_BUFFER_BIT);glEnable(GL_POLYGON_OFFSET_FILL);glPolygonOffset(1.5f,2.5f);glUseProgram(x->shadowProgram);uniform(e,x->sLightVP,vp,16);glUniform1i(x->sTex,0);x->shadowPass=true;return JNI_TRUE;}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeShadowObject(JNIEnv* e,jclass,jlong p,jint mesh,jfloatArray model,jfloatArray color,jint texture){if(!p)return;auto* x=ptr(p);uniform(e,x->sModel,model,16);uniform(e,x->sColor,color,4);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,texture);glUniform1i(x->sTextured,texture!=0);draw(x,mesh);}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeBegin(JNIEnv* e,jclass,jlong p,jint w,jint h,jfloatArray vp,jfloatArray eye,jfloatArray bg,jfloatArray light,jfloatArray lc,jfloat ambient,jfloatArray lightVP,jboolean shadows,jfloat time,jfloat fogDensity,jfloat exposure){
 if(!p)return;auto* x=ptr(p);if(x->shadowPass){glBindFramebuffer(GL_FRAMEBUFFER,x->savedFbo);glDisable(GL_POLYGON_OFFSET_FILL);x->shadowPass=false;}float c[3];e->GetFloatArrayRegion(bg,0,3,c);
 glViewport(0,0,w,h);glClearColor(c[0],c[1],c[2],1);glDepthMask(GL_TRUE);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glEnable(GL_DEPTH_TEST);glDisable(GL_BLEND);glUseProgram(x->program);
 uniform(e,x->vp,vp,16);uniform(e,x->eye,eye,3);uniform(e,x->background,bg,3);uniform(e,x->light,light,3);uniform(e,x->lightColor,lc,3);uniform(e,x->lightVP,lightVP,16);glUniform1f(x->ambient,ambient);glUniform1f(x->clock,time);glUniform1f(x->fogDensity,fogDensity);glUniform1f(x->exposure,exposure);glUniform1i(x->shadows,shadows&&x->depth!=0);glUniform1i(x->tex,0);glUniform1i(x->normalTex,1);glUniform1i(x->shadowTex,2);glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,x->depth);glActiveTexture(GL_TEXTURE0);}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeObject(JNIEnv* e,jclass,jlong p,jint mesh,jfloatArray model,jfloatArray color,jint texture,jint normal,jfloat roughness,jfloat metallic,jfloat strength,jboolean water){if(!p)return;auto* x=ptr(p);uniform(e,x->model,model,16);uniform(e,x->color,color,4);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,texture);glUniform1i(x->textured,texture!=0);glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,normal);glUniform1i(x->hasNormal,normal!=0);glUniform1f(x->roughness,roughness);glUniform1f(x->metallic,metallic);glUniform1f(x->normalStrength,strength);glUniform1i(x->water,water?1:0);draw(x,mesh);}
extern "C" JNIEXPORT void JNICALL Java_com_shiva_cpprender_MainActivity_nativeRelease(JNIEnv*,jclass,jlong p){delete ptr(p);}
