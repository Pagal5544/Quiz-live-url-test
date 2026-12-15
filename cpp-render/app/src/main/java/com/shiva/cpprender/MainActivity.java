package com.shiva.cpprender;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.content.Intent;
import android.content.ContentValues;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.opengl.EGL14;
import android.opengl.EGLExt;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.provider.MediaStore;
import android.view.Surface;
import android.widget.*;
import android.view.View;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;
import org.json.JSONObject;
import javax.microedition.khronos.opengles.GL10;

public class MainActivity extends Activity {
 static { System.loadLibrary("cpprender"); }
 static native long nativeInit();
 static native void nativeDraw(long engine,int width,int height,float time,float duration,float speed);
 static native void nativeRelease(long engine);
 private GLSurfaceView preview;
 private TextView status;
 private Button export,importButton,demo,cancel;
 private Spinner res;
 private volatile boolean cancelled=false, busy=false;
 private volatile Scene scene=null;
 private volatile long start=System.nanoTime();
 private static final int PICK=41,SAVE=42;
 private File pendingFile;
 static final class Scene {
  final float duration,speed;
  Scene(float d,float s){duration=d;speed=s;}
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(12,12,12,12);
  status=new TextView(this);status.setText("Import a scene ZIP or load demo");root.addView(status);
  preview=new GLSurfaceView(this);preview.setEGLContextClientVersion(3);preview.setEGLConfigChooser(8,8,8,8,16,0);
  preview.setRenderer(new GLSurfaceView.Renderer(){
   long engine=0;int w,h;
   public void onSurfaceCreated(GL10 gl,javax.microedition.khronos.egl.EGLConfig cfg){try{engine=nativeInit();}catch(Exception e){runOnUiThread(()->status.setText("GPU init: "+e.getMessage()));}}
   public void onSurfaceChanged(GL10 gl,int width,int height){w=width;h=height;}
   public void onDrawFrame(GL10 gl){Scene s=scene;if(s!=null&&engine!=0){float time=((System.nanoTime()-start)/1e9f)%s.duration;nativeDraw(engine,w,h,time,s.duration,s.speed);}else{android.opengl.GLES30.glClearColor(.02f,.07f,.09f,1);android.opengl.GLES30.glClear(android.opengl.GLES30.GL_COLOR_BUFFER_BIT);}}
  });
  preview.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
  root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout row=new LinearLayout(this);importButton=new Button(this);importButton.setText("Import ZIP");demo=new Button(this);demo.setText("Demo");
  row.addView(importButton,new LinearLayout.LayoutParams(0,-2,1));row.addView(demo,new LinearLayout.LayoutParams(0,-2,1));root.addView(row);
  res=new Spinner(this);res.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"480 x 854","720 x 1280","1080 x 1920"}));res.setSelection(1);root.addView(res);
  export=new Button(this);export.setText("Export MP4 • 30 FPS");export.setEnabled(false);root.addView(export);
  cancel=new Button(this);cancel.setText("Cancel export");cancel.setEnabled(false);root.addView(cancel);
  setContentView(root);
  demo.setOnClickListener(v->load(new Scene(10,.85f)));
  importButton.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK);});
  export.setOnClickListener(v->beginExport());cancel.setOnClickListener(v->cancelled=true);
 }
 void load(Scene s){scene=s;start=System.nanoTime();status.setText("Crocodile chase • "+s.duration+" s • Native GPU");export.setEnabled(!busy);}
 @Override protected void onPause(){super.onPause();preview.onPause();}
 @Override protected void onResume(){super.onResume();preview.onResume();}
 @Override protected void onDestroy(){cancelled=true;super.onDestroy();}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null){if(request==SAVE&&pendingFile!=null){pendingFile.delete();pendingFile=null;status.setText("Save cancelled");}return;}
  Uri uri=data.getData();
  if(request==PICK){try{load(readScene(uri));}catch(Exception e){status.setText("Import failed: "+e.getMessage());}}
  if(request==SAVE&&pendingFile!=null){File f=pendingFile;pendingFile=null;try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("No output stream");copy(in,out);status.setText("MP4 saved");}catch(Exception e){status.setText("Save failed: "+e.getMessage());}finally{f.delete();}}
 }
 Scene readScene(Uri uri)throws Exception{
  try(InputStream raw=getContentResolver().openInputStream(uri);ZipInputStream z=new ZipInputStream(raw)){
   ZipEntry e;int entries=0;
   while((e=z.getNextEntry())!=null){if(++entries>1000)throw new IOException("Too many entries");if(!"scene.json".equals(e.getName())||e.isDirectory())continue;
    ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] a=new byte[4096];int n;while((n=z.read(a))!=-1){if(b.size()+n>65536)throw new IOException("Manifest exceeds 64 KB");b.write(a,0,n);}
    JSONObject j=new JSONObject(b.toString("UTF-8"));
    if(!"cpp-render-v1".equals(j.getString("format"))||!"crocodile-chase".equals(j.getString("scene")))throw new IOException("Unsupported format or scene");
    double d=j.optDouble("duration",10),s=j.optDouble("speed",.85);
    if(!Double.isFinite(d)||d<1||d>60||!Double.isFinite(s)||s<.1||s>3)throw new IOException("Duration or speed out of range");
    return new Scene((float)d,(float)s);
   }
  }throw new IOException("scene.json missing at ZIP root");
 }
 static void copy(InputStream in,OutputStream out)throws IOException{byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
 void beginExport(){
  Scene s=scene;if(s==null||busy)return;
  int choice=res.getSelectedItemPosition();int w=choice==0?480:choice==1?720:1080,h=choice==0?854:choice==1?1280:1920;
  busy=true;cancelled=false;export.setEnabled(false);importButton.setEnabled(false);demo.setEnabled(false);cancel.setEnabled(true);
  preview.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
  new Thread(()->{File f=null;try{
   f=File.createTempFile("cpp-render-", ".mp4",getCacheDir());renderMovie(f,w,h,s);if(cancelled)throw new IOException("Cancelled");
   final File done=f;
   if(Build.VERSION.SDK_INT>=29){
    ContentValues cv=new ContentValues();cv.put(MediaStore.Video.Media.DISPLAY_NAME,"C++_Render_"+System.currentTimeMillis()+".mp4");cv.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");cv.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/CppRender");cv.put(MediaStore.Video.Media.IS_PENDING,1);
    Uri u=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,cv);if(u==null)throw new IOException("Cannot create output");
    try{try(InputStream in=new FileInputStream(done);OutputStream out=getContentResolver().openOutputStream(u)){if(out==null)throw new IOException("Cannot open output");copy(in,out);}cv.clear();cv.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(u,cv,null,null);}catch(Exception e){getContentResolver().delete(u,null,null);throw e;}
    done.delete();runOnUiThread(()->status.setText("Saved to Movies/CppRender"));
   }else{runOnUiThread(()->{pendingFile=done;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("video/mp4");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"CppRender.mp4");startActivityForResult(i,SAVE);});}
  }catch(Exception e){if(f!=null)f.delete();runOnUiThread(()->status.setText("Export: "+e.getMessage()));}
  finally{busy=false;runOnUiThread(()->{export.setEnabled(scene!=null);importButton.setEnabled(true);demo.setEnabled(true);cancel.setEnabled(false);preview.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);});}},"GPU-export").start();
 }
 static void check(boolean b,String msg)throws IOException{if(!b)throw new IOException(msg+" (EGL "+Integer.toHexString(EGL14.eglGetError())+")");}
 final class EncoderDrain {
  final MediaCodec codec;final MediaMuxer mux;final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();int track=-1;boolean started=false;
  EncoderDrain(MediaCodec c,MediaMuxer m){codec=c;mux=m;}
  void drain(boolean end)throws IOException{
   long deadline=System.nanoTime()+15_000_000_000L;
   while(true){
    if(cancelled)throw new IOException("Cancelled");
    int i=codec.dequeueOutputBuffer(info,end?10000:0);
    if(i==MediaCodec.INFO_TRY_AGAIN_LATER){if(!end)return;if(System.nanoTime()>deadline)throw new IOException("Encoder EOS timeout");continue;}
    if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){if(started)throw new IOException("Encoder format changed twice");track=mux.addTrack(codec.getOutputFormat());mux.start();started=true;continue;}
    if(i<0)continue;
    ByteBuffer b=codec.getOutputBuffer(i);
    if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0)info.size=0;
    if(info.size>0){if(!started||b==null)throw new IOException("Encoder output not ready");b.position(info.offset);b.limit(info.offset+info.size);mux.writeSampleData(track,b,info);}
    boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;codec.releaseOutputBuffer(i,false);if(eos)return;
   }
  }
 }
 void renderMovie(File file,int w,int h,Scene s)throws Exception{
  MediaCodec codec=null;MediaMuxer mux=null;EncoderDrain drain=null;Surface input=null;
  EGLDisplay display=EGL14.EGL_NO_DISPLAY;EGLContext context=EGL14.EGL_NO_CONTEXT;EGLSurface surface=EGL14.EGL_NO_SURFACE;
  long engine=0;boolean codecStarted=false;
  try{
   MediaFormat f=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,w,h);f.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);f.setInteger(MediaFormat.KEY_BIT_RATE,w>=1080?12000000:w>=720?6500000:3000000);f.setInteger(MediaFormat.KEY_FRAME_RATE,30);f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
   // Prefer a hardware AVC encoder; do not silently use a software video encoder.
   String hardware=null;for(MediaCodecInfo ci:new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos()){
    if(!ci.isEncoder())continue;String name=ci.getName().toLowerCase(java.util.Locale.ROOT);
    if(Build.VERSION.SDK_INT>=29?!ci.isHardwareAccelerated():(name.contains("google")||name.contains("android")||name.contains("sw")))continue;
    try{MediaCodecInfo.CodecCapabilities caps=ci.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC);if(caps.isFormatSupported(f)){hardware=ci.getName();break;}}catch(IllegalArgumentException ignored){}
   }
   if(hardware==null)throw new IOException("No compatible hardware AVC encoder for this resolution");
   codec=MediaCodec.createByCodecName(hardware);codec.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);input=codec.createInputSurface();codec.start();codecStarted=true;
   mux=new MediaMuxer(file.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);drain=new EncoderDrain(codec,mux);
   display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);check(display!=EGL14.EGL_NO_DISPLAY,"EGL display");int[] versions=new int[2];check(EGL14.eglInitialize(display,versions,0,versions,1),"EGL initialize");
   int[] attrs={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_DEPTH_SIZE,16,EGL14.EGL_RENDERABLE_TYPE,0x40,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,0x3142,1,EGL14.EGL_NONE};
   EGLConfig[] cfg=new EGLConfig[1];int[] n=new int[1];check(EGL14.eglChooseConfig(display,attrs,0,cfg,0,1,n,0)&&n[0]>0,"Recordable EGL config");
   context=EGL14.eglCreateContext(display,cfg[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);check(context!=EGL14.EGL_NO_CONTEXT,"GLES3 context");
   surface=EGL14.eglCreateWindowSurface(display,cfg[0],input,new int[]{EGL14.EGL_NONE},0);check(surface!=EGL14.EGL_NO_SURFACE,"Encoder surface");check(EGL14.eglMakeCurrent(display,surface,surface,context),"Make current");
   engine=nativeInit();int frames=Math.round(s.duration*30);
   for(int i=0;i<frames;i++){if(cancelled)throw new IOException("Cancelled");drain.drain(false);nativeDraw(engine,w,h,i/30f,s.duration,s.speed);
    check(EGLExt.eglPresentationTimeANDROID(display,surface,i*1_000_000_000L/30),"PTS");check(EGL14.eglSwapBuffers(display,surface),"Swap");
    if(i%10==0||i==frames-1){int frame=i+1;runOnUiThread(()->status.setText("Rendering "+frame+"/"+frames+" frames"));}
   }
   codec.signalEndOfInputStream();drain.drain(true);if(!drain.started)throw new IOException("No video track");mux.stop();drain.started=false;
  }finally{
   if(engine!=0)nativeRelease(engine);
   if(display!=EGL14.EGL_NO_DISPLAY){EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);EGL14.eglReleaseThread();EGL14.eglTerminate(display);}
   if(codec!=null){if(codecStarted)try{codec.stop();}catch(Exception ignored){}codec.release();}
   if(input!=null)input.release();
   if(mux!=null){if(drain!=null&&drain.started)try{mux.stop();}catch(Exception ignored){}mux.release();}
  }
 }
}
