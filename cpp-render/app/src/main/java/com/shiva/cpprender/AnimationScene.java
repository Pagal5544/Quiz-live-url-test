package com.shiva.cpprender;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.*;

final class AnimationScene {
 static final int LIMIT=96*1024*1024, MAX_VERTICES=1500000;
 String name;float duration;float[] background,light,lightColor;float ambient,fogDensity,exposure,shadowRadius;boolean shadows;Track camera,target,fov;String customShader,importWarning="";final ArrayList<Rig> rigs=new ArrayList<>();
 final ArrayList<Mesh> meshes=new ArrayList<>();final ArrayList<Node> nodes=new ArrayList<>();
 static final class Mesh {float[] vertices;byte[] image,normal,weights;int rig=-1;float[] params={0,0,0,0};float roughness=.55f,metallic=0,normalStrength=1;boolean water=false;}
 static final class Node {int mesh;Track position,rotation,scale,color;int[] meshFrames;float[] meshTimes;float start,end;}
 static final class Track {
  final float[] times;final float[][] values;
  Track(float[] fixed){times=new float[]{0};values=new float[][]{fixed};}
  Track(JSONArray a,int n,float duration)throws Exception{
   int len=a.length();if(len<1||len>18001)throw new IOException("Invalid key count");times=new float[len];values=new float[len][];
   for(int i=0;i<len;i++){JSONArray row=a.getJSONArray(i);if(row.length()!=n+1)throw new IOException("Key has wrong arity");times[i]=number(row.getDouble(0));if(times[i]<0||times[i]>duration||(i>0&&times[i]<=times[i-1]))throw new IOException("Keys must be ordered and within duration");
    values[i]=new float[n];for(int k=0;k<n;k++)values[i][k]=number(row.getDouble(k+1));}
  }
  void sample(float t,float[] out){int i=Arrays.binarySearch(times,t);if(i>=0){System.arraycopy(values[i],0,out,0,out.length);return;}
   int hi=-i-1,lo=hi-1;if(hi==0||hi==times.length){System.arraycopy(values[hi==0?0:lo],0,out,0,out.length);return;}
   float u=(t-times[lo])/(times[hi]-times[lo]);for(int k=0;k<out.length;k++)out[k]=values[lo][k]+(values[hi][k]-values[lo][k])*u;
  }
 }
 static float number(double d)throws IOException{if(!Double.isFinite(d)||Math.abs(d)>1e7)throw new IOException("Invalid numeric value");return (float)d;}
 static float[] vec(JSONObject o,String key,float[] fallback)throws Exception{JSONArray a=o.optJSONArray(key);if(a==null)return fallback.clone();if(a.length()!=fallback.length)throw new IOException("Wrong vector size: "+key);float[] v=new float[a.length()];for(int i=0;i<v.length;i++)v[i]=number(a.getDouble(i));return v;}
 static Track track(JSONObject o,String key,float[] defaults,float d)throws Exception{JSONArray a=o.optJSONArray(key+"Keys");return a==null?new Track(vec(o,key,defaults)):new Track(a,defaults.length,d);}
 static byte[] entry(Map<String,byte[]> files,String path)throws IOException{byte[] b=files.get(path);if(b==null)throw new IOException("Missing ZIP asset: "+path);return b;}
 static AnimationScene read(InputStream input,boolean trustedShaders)throws Exception{
  if(input==null)throw new IOException("Cannot open ZIP");Map<String,byte[]> files=new HashMap<>();int total=0,count=0;byte[] buffer=new byte[65536];
  try(ZipInputStream z=new ZipInputStream(input)){ZipEntry e;while((e=z.getNextEntry())!=null){if(++count>4096)throw new IOException("Too many ZIP entries");if(e.isDirectory())continue;String name=e.getName();if(name.startsWith("/")||name.contains("..")||name.contains("\\")||files.containsKey(name))throw new IOException("Unsafe or duplicate asset path");
   ByteArrayOutputStream out=new ByteArrayOutputStream();int n;while((n=z.read(buffer))!=-1){if(n>LIMIT-total)throw new IOException("ZIP exceeds 96 MiB uncompressed budget");total+=n;out.write(buffer,0,n);}files.put(name,out.toByteArray());}}
  byte[] manifest=entry(files,"scene.json");if(manifest.length>8*1024*1024)throw new IOException("Manifest too large");
  JSONObject j=new JSONObject(new String(manifest,java.nio.charset.StandardCharsets.UTF_8));String version=j.getString("format");if(!"cpp-render-v2".equals(version)&&!"cpp-render-v3".equals(version)&&!"cpp-render-v4".equals(version))throw new IOException("Expected cpp-render-v2, v3 or v4");
  AnimationScene s=new AnimationScene();s.name=j.optString("name","Imported animation");s.duration=number(j.getDouble("duration"));if(s.duration<1f/30||s.duration>600)throw new IOException("Duration must be between one frame and 600 seconds");
  s.background=vec(j,"background",new float[]{.05f,.08f,.1f});s.light=vec(j,"lightDirection",new float[]{-.4f,1,.5f});s.lightColor=vec(j,"lightColor",new float[]{1,1,1});s.ambient=number(j.optDouble("ambient",.35));s.exposure=Math.max(.05f,Math.min(8f,number(j.optDouble("exposure",1))));s.fogDensity=Math.max(0,Math.min(1,number(j.optDouble("fogDensity",0))));s.shadowRadius=Math.max(2,Math.min(100,number(j.optDouble("shadowRadius",12))));s.shadows=j.optBoolean("shadows",!version.equals("cpp-render-v2"));
  if(j.has("fragmentShader")){
   byte[] src=entry(files,j.getString("fragmentShader"));
   if(src.length==0||src.length>65536)throw new IOException("Custom GLSL source must be 1..65536 bytes");
   if(trustedShaders){s.customShader=new String(src,java.nio.charset.StandardCharsets.UTF_8);if(s.customShader.indexOf(0)>=0)throw new IOException("GLSL contains NUL");}
   else s.importWarning="Custom shader disabled (trust switch off)";
  }
  JSONArray rigDefs=j.optJSONArray("rigs");
  if(rigDefs!=null){if(rigDefs.length()>32)throw new IOException("At most 32 rigs per package");for(int i=0;i<rigDefs.length();i++){JSONObject rd=rigDefs.getJSONObject(i);s.rigs.add(Rig.read(new JSONObject(new String(entry(files,rd.getString("file")),java.nio.charset.StandardCharsets.UTF_8)),rd,s.duration));}}
  else if(files.containsKey("rig.json")){s.rigs.add(Rig.read(new JSONObject(new String(entry(files,"rig.json"),java.nio.charset.StandardCharsets.UTF_8)),j,s.duration));}
  JSONObject c=j.getJSONObject("camera");s.camera=track(c,"position",new float[]{0,2,7},s.duration);s.target=track(c,"target",new float[]{0,0,0},s.duration);s.fov=track(c,"fov",new float[]{45},s.duration);
  JSONArray m=j.getJSONArray("meshes");if(m.length()<1||m.length()>2048)throw new IOException("Invalid mesh count");
  int vertices=0;for(int i=0;i<m.length();i++){JSONObject def=m.getJSONObject(i);byte[] raw=entry(files,def.getString("file"));if(raw.length==0||raw.length%96!=0)throw new IOException("Mesh must contain complete triangles of 8 float vertices");
   int v=raw.length/32;vertices+=v;if(vertices>MAX_VERTICES)throw new IOException("Vertex budget exceeded");Mesh mesh=new Mesh();mesh.vertices=new float[v*8];ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(mesh.vertices);
   for(float f:mesh.vertices)if(!Float.isFinite(f)||Math.abs(f)>1e7)throw new IOException("Invalid mesh data");
   if(def.has("texture")){mesh.image=entry(files,def.getString("texture"));BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(mesh.image,0,mesh.image.length,opts);if(opts.outWidth<1||opts.outHeight<1||opts.outWidth>4096||opts.outHeight>4096)throw new IOException("Texture must be at most 4096 x 4096");}
   if(def.has("normalTexture"))mesh.normal=entry(files,def.getString("normalTexture"));
   mesh.roughness=Math.max(.055f,Math.min(1,number(def.optDouble("roughness",.55))));
   mesh.metallic=Math.max(0,Math.min(1,number(def.optDouble("metallic",0))));
   mesh.normalStrength=Math.max(0,Math.min(3,number(def.optDouble("normalStrength",1))));
   mesh.water=def.optBoolean("water",false);
   mesh.params=vec(def,"effectParams",new float[]{0,0,0,0});
   String meshPath=def.getString("file");int selected=def.optInt("rig",-2);
   if(selected < -2 || selected>=s.rigs.size())throw new IOException("Invalid rig index");
   if(selected==-2){for(int k=0;k<s.rigs.size();k++)if(s.rigs.get(k).weightFiles.containsKey(meshPath)){if(mesh.rig>=0)throw new IOException("Ambiguous rig for "+meshPath);mesh.rig=k;}}
   else mesh.rig=selected;
   if(mesh.rig>=0){Rig rig=s.rigs.get(mesh.rig);String weightPath=def.optString("weights",rig.weightFiles.get(meshPath));if(weightPath==null||weightPath.isEmpty())throw new IOException("Missing skin weights: "+meshPath);mesh.weights=entry(files,weightPath);rig.validate(mesh.weights,v);}
   else if(def.has("weights"))throw new IOException("Skin weights require a rig");
   s.meshes.add(mesh);
  }
  JSONArray objects=j.getJSONArray("objects");if(objects.length()<1||objects.length()>4096)throw new IOException("Invalid object count");
  for(int i=0;i<objects.length();i++){JSONObject o=objects.getJSONObject(i);Node n=new Node();n.mesh=o.getInt("mesh");if(n.mesh<0||n.mesh>=s.meshes.size())throw new IOException("Invalid mesh index");
   n.position=track(o,"position",new float[]{0,0,0},s.duration);n.rotation=track(o,"rotation",new float[]{0,0,0},s.duration);n.scale=track(o,"scale",new float[]{1,1,1},s.duration);n.color=track(o,"color",new float[]{1,1,1,1},s.duration);
   JSONArray mk=o.optJSONArray("meshKeys");if(mk!=null){if(mk.length()<1||mk.length()>18001)throw new IOException("Invalid meshKeys");n.meshFrames=new int[mk.length()];n.meshTimes=new float[mk.length()];for(int k=0;k<mk.length();k++){JSONArray a=mk.getJSONArray(k);n.meshTimes[k]=number(a.getDouble(0));n.meshFrames[k]=a.getInt(1);if(n.meshFrames[k]<0||n.meshFrames[k]>=s.meshes.size()||n.meshTimes[k]<0||n.meshTimes[k]>s.duration||(k>0&&n.meshTimes[k]<=n.meshTimes[k-1]))throw new IOException("Invalid mesh key");}}
   n.start=number(o.optDouble("start",0));n.end=number(o.optDouble("end",s.duration));
   if(n.start<0||n.end<n.start||n.end>s.duration)throw new IOException("Invalid visibility range");
   s.nodes.add(n);
  }return s;
 }
 static final class Gpu {
  final int[] ids,tex,normal;
  final IdentityHashMap<byte[],Integer> cache=new IdentityHashMap<>();
  String warnings="";long texturePixels=0;Gpu(int n){ids=new int[n];tex=new int[n];normal=new int[n];}
  void release(){for(int id:cache.values())GLES30.glDeleteTextures(1,new int[]{id},0);cache.clear();}
  int texture(byte[] data)throws IOException{
   if(data==null)return 0;Integer cached=cache.get(data);if(cached!=null)return cached;
   BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);
   if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>4096||bounds.outHeight>4096)throw new IOException("Texture dimensions invalid");
   long pixels=(long)bounds.outWidth*bounds.outHeight;if(texturePixels+pixels>24000000L)throw new IOException("Unique texture pixel budget exceeded");
   BitmapFactory.Options opts=new BitmapFactory.Options();opts.inPreferredConfig=Bitmap.Config.ARGB_8888;opts.inPremultiplied=false;
   Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(b==null)throw new IOException("Texture decode failed");
   int[] id=new int[1];try{GLES30.glGenTextures(1,id,0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,id[0]);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR_MIPMAP_LINEAR);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_REPEAT);GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_REPEAT);GLUtils.texImage2D(GLES30.GL_TEXTURE_2D,0,b,0);GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
    if(GLES30.glGetError()!=GLES30.GL_NO_ERROR||id[0]==0)throw new IOException("GPU texture upload failed");cache.put(data,id[0]);texturePixels+=pixels;return id[0];
   }catch(Exception e){if(id[0]!=0)GLES30.glDeleteTextures(1,id,0);throw e;}finally{b.recycle();}
  }
 }
 Gpu upload(long engine)throws IOException{
  Gpu g=new Gpu(meshes.size());try{
   if(customShader!=null)MainActivity.nativeCustomShader(engine,customShader);
   for(int i=0;i<meshes.size();i++){Mesh m=meshes.get(i);g.ids[i]=MainActivity.nativeUpload(engine,m.vertices);if(g.ids[i]<0)throw new IOException("GPU mesh upload failed");if(m.weights!=null&&!MainActivity.nativeUploadSkin(engine,g.ids[i],m.weights))throw new IOException("GPU skin upload failed");g.tex[i]=g.texture(m.image);g.normal[i]=g.texture(m.normal);}
   g.warnings=warnings(engine);return g;
  }catch(Exception e){g.release();throw e;}
 }
 final float[] eye=new float[3],aim=new float[3],field=new float[1],view=new float[16],projection=new float[16],vp=new float[16],lightVP=new float[16],lightView=new float[16],lightProjection=new float[16],model=new float[16],p=new float[3],r=new float[3],sc=new float[3],col=new float[4];
 void transform(Node n,float t){
   n.position.sample(t,p);n.rotation.sample(t,r);n.scale.sample(t,sc);n.color.sample(t,col);
   Matrix.setIdentityM(model,0);Matrix.translateM(model,0,p[0],p[1],p[2]);Matrix.rotateM(model,0,r[2],0,0,1);Matrix.rotateM(model,0,r[1],0,1,0);Matrix.rotateM(model,0,r[0],1,0,0);
   for(int i=0;i<3;i++)if(Math.abs(sc[i])<.00001f)sc[i]=.00001f;Matrix.scaleM(model,0,sc[0],sc[1],sc[2]);
 }
 int meshAt(Node n,float t){int m=n.mesh;if(n.meshTimes!=null){int k=Arrays.binarySearch(n.meshTimes,t);if(k<0)k=-k-2;if(k>=0)m=n.meshFrames[k];}return m;}
 String warnings(long engine){String n=MainActivity.nativeDiagnostics(engine);return importWarning.isEmpty()?n:n.isEmpty()?importWarning:importWarning+" | "+n;}
 int bindRig(long engine,int active,Mesh m){if(m.rig>=0&&active!=m.rig){MainActivity.nativePose(engine,rigs.get(m.rig).palette);return m.rig;}return active;}
 synchronized void draw(long engine,Gpu gpu,int w,int h,float t){
  for(Rig rig:rigs)rig.sample(t);
  camera.sample(t,eye);target.sample(t,aim);fov.sample(t,field);
  float dx=aim[0]-eye[0],dy=aim[1]-eye[1],dz=aim[2]-eye[2];if(dx*dx+dy*dy+dz*dz<1e-8f)aim[2]-=1;
  boolean vertical=dx*dx+dz*dz<1e-8f;
  Matrix.setLookAtM(view,0,eye[0],eye[1],eye[2],aim[0],aim[1],aim[2],0,vertical?0:1,vertical?1:0);
  Matrix.perspectiveM(projection,0,Math.max(5,Math.min(150,field[0])),(float)w/h,.03f,10000f);Matrix.multiplyMM(vp,0,projection,0,view,0);
  float lx=light[0],ly=light[1],lz=light[2],len=(float)Math.sqrt(lx*lx+ly*ly+lz*lz);if(len<.00001f){lx=.4f;ly=1;lz=.3f;len=(float)Math.sqrt(1.25f);}
  lx/=len;ly/=len;lz/=len;float radius=shadowRadius,dist=radius*2.2f;
  boolean overhead=Math.abs(ly)>.98f;Matrix.setLookAtM(lightView,0,aim[0]+lx*dist,aim[1]+ly*dist,aim[2]+lz*dist,aim[0],aim[1],aim[2],0,overhead?0:1,overhead?1:0);
  Matrix.orthoM(lightProjection,0,-radius,radius,-radius,radius,.1f,radius*4.5f);Matrix.multiplyMM(lightVP,0,lightProjection,0,lightView,0);
  boolean shadowActive=shadows&&MainActivity.nativeShadowBegin(engine,lightVP);
  int activeRig=-1;
  if(shadowActive)for(Node n:nodes){if(t<n.start||t>=n.end)continue;int m=meshAt(n,t);if(meshes.get(m).water)continue;activeRig=bindRig(engine,activeRig,meshes.get(m));transform(n,t);MainActivity.nativeShadowObject(engine,gpu.ids[m],model,col,gpu.tex[m]);}
  MainActivity.nativeBegin(engine,w,h,vp,eye,background,light,lightColor,ambient,lightVP,shadowActive,t,fogDensity,exposure);
  for(Node n:nodes){if(t<n.start||t>=n.end)continue;int m=meshAt(n,t);Mesh mat=meshes.get(m);activeRig=bindRig(engine,activeRig,mat);transform(n,t);MainActivity.nativeObject(engine,gpu.ids[m],model,col,gpu.tex[m],gpu.normal[m],mat.roughness,mat.metallic,mat.normalStrength,mat.water,mat.params);}
 }
}
