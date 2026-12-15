package com.shiva.cpprender;

import android.opengl.Matrix;
import java.io.IOException;
import java.util.*;
import org.json.*;

final class Rig {
 static final int MAX_JOINTS=128;
 final int[] parent;
 final float[][] bind,world;
 final AnimationScene.Track[] rotation;
 final AnimationScene.Track root;
 final float[] palette,local=new float[16],angles=new float[3],offset=new float[3];
 final HashMap<String,String> weightFiles=new HashMap<>();
 Rig(int n,AnimationScene.Track r){parent=new int[n];bind=new float[n][3];world=new float[n][16];rotation=new AnimationScene.Track[n];palette=new float[n*16];root=r;}
 static Rig read(JSONObject j,JSONObject animation,float duration)throws Exception{
  if(!"cpp-skin-v1".equals(j.getString("format")))throw new IOException("Expected cpp-skin-v1 rig");
  JSONArray joints=j.getJSONArray("joints");int n=joints.length();if(n<1||n>MAX_JOINTS)throw new IOException("Rig joint count must be 1..128");
  if(j.optInt("jointCount",n)!=n)throw new IOException("Rig joint count mismatch");
  Rig r=new Rig(n,AnimationScene.track(animation,"root",new float[]{0,0,0},duration));
  JSONObject keys=animation.optJSONObject("jointRotationKeys"),fixed=animation.optJSONObject("jointRotations");
  HashSet<String> names=new HashSet<>();
  for(int i=0;i<n;i++){JSONObject b=joints.getJSONObject(i);String name=b.getString("name");if(!names.add(name))throw new IOException("Duplicate joint name: "+name);int p=b.getInt("parent");if(p< -1||p>=i)throw new IOException("Rig joints must be parent-first");r.parent[i]=p;
   if(!b.has("position"))throw new IOException("Missing bind position");
   r.bind[i]=AnimationScene.vec(b,"position",new float[]{0,0,0});
   JSONObject f=new JSONObject();if(fixed!=null&&fixed.has(name))f.put("rotation",fixed.getJSONArray(name));if(keys!=null&&keys.has(name))f.put("rotationKeys",keys.getJSONArray(name));
   r.rotation[i]=AnimationScene.track(f,"rotation",new float[]{0,0,0},duration);
  }
  if(keys!=null)for(Iterator<String> i=keys.keys();i.hasNext();)if(!names.contains(i.next()))throw new IOException("Unknown animated joint");
  if(fixed!=null)for(Iterator<String> i=fixed.keys();i.hasNext();)if(!names.contains(i.next()))throw new IOException("Unknown posed joint");
  JSONArray m=j.optJSONArray("meshes");if(m!=null)for(int i=0;i<m.length();i++){JSONObject a=m.getJSONObject(i);if(r.weightFiles.put(a.getString("mesh"),a.getString("weights"))!=null)throw new IOException("Duplicate rig mesh path");}
  return r;
 }
 void validate(byte[] w,int v)throws IOException{
  if(w.length!=v*8)throw new IOException("Skin byte count must be 8 per vertex");
  for(int k=0;k<w.length;k+=8){int sum=0;for(int b=0;b<4;b++){if((w[k+b]&255)>=parent.length)throw new IOException("Skin joint index out of bounds");sum+=w[k+4+b]&255;}if(sum!=255)throw new IOException("Skin weights must sum to 255");}
 }
 void sample(float t){
  root.sample(t,offset);
  for(int i=0;i<parent.length;i++){int p=parent[i];float[] b=bind[i];rotation[i].sample(t,angles);
   Matrix.setIdentityM(local,0);
   if(p<0)Matrix.translateM(local,0,b[0]+offset[0],b[1]+offset[1],b[2]+offset[2]);
   else Matrix.translateM(local,0,b[0]-bind[p][0],b[1]-bind[p][1],b[2]-bind[p][2]);
   Matrix.rotateM(local,0,angles[2],0,0,1);Matrix.rotateM(local,0,angles[1],0,1,0);Matrix.rotateM(local,0,angles[0],1,0,0);
   if(p<0)System.arraycopy(local,0,world[i],0,16);else Matrix.multiplyMM(world[i],0,world[p],0,local,0);
   System.arraycopy(world[i],0,palette,i*16,16);Matrix.translateM(palette,i*16,-b[0],-b[1],-b[2]);
  }
 }
}
