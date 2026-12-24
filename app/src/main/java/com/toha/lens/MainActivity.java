package com.toha.lens;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.toha.college.AiModels;
import com.toha.college.LocalAi;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("deprecation")
public class MainActivity extends Activity {
 static final int BG=0xff101416, PANEL=0xff1d2426, INK=0xfff0f3ed, MUTED=0xffa4b0ae, ACC=0xffcbf581;
 static final int PICK=20, CAM=21, GGUF=22;
 FrameLayout scene,cameraBox; TextureView texture; ImageView photo; Overlay overlay;
 TextView status,mode,summary,freeze,torch,original,context,modelChip; LinearLayout root;
 Camera camera; int camId=0, frameW=0,frameH=0,rotation=90; boolean lit=false,paused=false,game=false,showOriginal=false,scanning=false,ready=false,downloading=false,dead=false;
 long lastScan=0; int generation=0; byte[] lastFrame; int lastW,lastH,lastRot; volatile String lastFingerprint=""; Bitmap frozenBitmap;
 TextRecognizer recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
 Translator translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(TranslateLanguage.RUSSIAN).build());
 final ExecutorService worker=Executors.newSingleThreadExecutor(); final ExecutorService aiWorker=Executors.newSingleThreadExecutor();
 final LinkedHashMap<String,String> cache=new LinkedHashMap<String,String>(120,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>180;}};
 List<Block> current=new ArrayList<>(); String refinedText=""; AiModels.Model selectedModel,importModel; AtomicBoolean cancelAI=new AtomicBoolean(false), cancelDownload=new AtomicBoolean(false); boolean aiBusy=false, autoPrecise=false; 
 String preciseKey="", previousStable="", refinedKey=""; int stableCount=0; long stableSince=0;
 int pendingFast=0; final java.util.Set<String> inFlight=new java.util.HashSet<>();
 final LinkedHashMap<String,String> preciseCache=new LinkedHashMap<String,String>(50,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>32;}};
 static final int MAX_FAST=4;
 static class Block{final Rect rect;final String en;String ru;Block(Rect r,String e){rect=new Rect(r);en=e;}}
 int dp(float x){return Math.round(getResources().getDisplayMetrics().density*x);}
 GradientDrawable bg(int c,float rad){GradientDrawable a=new GradientDrawable();a.setColor(c);a.setCornerRadius(dp(rad));return a;}
 TextView t(String s,int size,int c,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(c);v.setFontFeatureSettings("kern");v.setGravity(Gravity.CENTER_VERTICAL);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
 TextView button(String s,Runnable action,boolean primary){TextView v=t(s,14,primary?BG:INK,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(9),dp(10),dp(9),dp(10));v.setBackground(bg(primary?ACC:PANEL,12));v.setOnClickListener(x->{v.animate().scaleX(.95f).scaleY(.95f).setDuration(75).withEndAction(()->v.animate().scaleX(1).scaleY(1).setDuration(120).start()).start();action.run();});return v;}
 void line(LinearLayout p,View... views){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);for(int i=0;i<views.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=dp(8);row.addView(views[i],lp);}p.addView(row,new LinearLayout.LayoutParams(-1,-2));}
 void pad(LinearLayout p,int h){View v=new View(this);p.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);build();for(AiModels.Model m:AiModels.options())if(AiModels.installed(this,m)){selectedModel=m;autoPrecise=true;modelChip.setText("Hy-MT3 ✓");context.setText("Точно · авто");}checkModel();if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},CAM);}
 void build(){
  root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BG);root.setPadding(dp(14),dp(8),dp(14),dp(10));setContentView(root);
  root.setOnApplyWindowInsetsListener((v,i)->{root.setPadding(dp(14),dp(8)+i.getSystemWindowInsetTop(),dp(14),dp(10)+i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);TextView title=t("ЛИНЗА",25,INK,true);title.setLetterSpacing(.10f);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));TextView pair=t("EN  →  RU",13,ACC,true);pair.setGravity(Gravity.CENTER);pair.setPadding(dp(14),dp(8),dp(14),dp(8));pair.setBackground(bg(PANEL,22));top.addView(pair);root.addView(top);
  status=t("Подготовка переводчика…",12,MUTED,false);root.addView(status,new LinearLayout.LayoutParams(-1,dp(27)));
  scene=new FrameLayout(this);scene.setBackground(bg(0xff080b0c,18));scene.setClipToOutline(true);cameraBox=new FrameLayout(this);scene.addView(cameraBox,new FrameLayout.LayoutParams(-1,-1));
  texture=new TextureView(this);cameraBox.addView(texture,new FrameLayout.LayoutParams(-1,-1));photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);photo.setVisibility(View.GONE);scene.addView(photo,new FrameLayout.LayoutParams(-1,-1));overlay=new Overlay();scene.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
  root.addView(scene,new LinearLayout.LayoutParams(-1,0,1));scene.addOnLayoutChangeListener((v,a,c,d,e,f,g,h,i)->{if(!paused)sizeCamera();overlay.invalidate();});
  texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){if(!paused)startCamera();}public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){}public boolean onSurfaceTextureDestroyed(SurfaceTexture s){stopCamera();return true;}public void onSurfaceTextureUpdated(SurfaceTexture s){}});
  pad(root,10);summary=t("Наведи камеру на английский текст",15,INK,true);summary.setMaxLines(3);summary.setEllipsize(TextUtils.TruncateAt.END);summary.setOnClickListener(v->details());root.addView(summary,new LinearLayout.LayoutParams(-1,-2));
  pad(root,8);freeze=button("⏸  Стоп",()->toggleFreeze(),true);torch=button("Свет",()->toggleTorch(),false);original=button("Оригинал",()->{showOriginal=!showOriginal;original.setText(showOriginal?"Перевод":"Оригинал");overlay.invalidate();},false);line(root,freeze,torch,original);
  pad(root,8);line(root,button("Фото / скрин",()->pickPhoto(),false),button("Копировать",()->copy(),false),button("Текст",()->details(),false));
  pad(root,8);mode=button("Обычный",()->{game=!game;mode.setText(game?"Игры / сленг":"Обычный");lastFingerprint="";refinedKey="";previousStable="";cancelAI.set(true);if(paused&&frozenBitmap!=null)scanPhoto(frozenBitmap);},false);
  context=button("Точно / ИИ",()->switchPrecise(),false);modelChip=button("Модели",()->models(),false);line(root,mode,context,modelChip);
  pad(root,5);TextView footer=t("Офлайн · без аккаунтов и платных запросов",11,MUTED,false);footer.setGravity(Gravity.CENTER);root.addView(footer);
 }
 void checkModel(){com.google.mlkit.common.model.RemoteModelManager.getInstance().isModelDownloaded(new TranslateRemoteModel.Builder(TranslateLanguage.RUSSIAN).build()).addOnSuccessListener(x->{if(dead)return;if(x){ready=true;status.setText("●  Офлайн · наведи камеру");}else if(selectedModel!=null){status.setText("●  Hy-MT3 · наведи камеру");}else{status.setText("Выбрать переводчик · нажми здесь");status.setOnClickListener(v->models());}}).addOnFailureListener(x->{if(dead)return;status.setText("Настрой переводчик · нажми здесь");status.setOnClickListener(v->models());});}
 void download(){if(downloading)return;new AlertDialog.Builder(this).setTitle("Офлайн-перевод").setMessage("Скачать языковую модель (примерно 30 МБ). После загрузки перевод работает без сети. Содержимое камеры не отправляется.").setNegativeButton("Позже",null).setPositiveButton("Скачать",(d,w)->{downloading=true;status.setText("Загрузка языковой модели…");translator.downloadModelIfNeeded().addOnSuccessListener(x->{downloading=false;ready=true;lastFingerprint="";status.setText("●  Офлайн · готово");if(paused&&frozenBitmap!=null)scanPhoto(frozenBitmap);}).addOnFailureListener(x->{downloading=false;status.setText("Не удалось скачать · повторить");status.setOnClickListener(v->download());});}).show();}
 @Override protected void onResume(){super.onResume();if(texture!=null&&texture.isAvailable()&&!paused)startCamera();}
 @Override protected void onPause(){super.onPause();stopCamera();generation++;scanning=false;}
 @Override protected void onDestroy(){dead=true;stopCamera();cancelAI.set(true);cancelDownload.set(true);recognizer.close();translator.close();worker.shutdownNow();aiWorker.execute(()->LocalAi.release());aiWorker.shutdown();super.onDestroy();}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] a){super.onRequestPermissionsResult(r,p,a);if(r==CAM){if(a.length>0&&a[0]==PackageManager.PERMISSION_GRANTED)startCamera();else status.setText("Камера запрещена · можно открыть фото");}}
 void startCamera(){if(camera!=null||paused||!texture.isAvailable()||checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;try{
  Camera.CameraInfo ci=new Camera.CameraInfo();for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,ci);if(ci.facing==Camera.CameraInfo.CAMERA_FACING_BACK){camId=i;break;}}
  Camera.getCameraInfo(camId,ci);rotation=ci.orientation;camera=Camera.open(camId);Camera.Parameters p=camera.getParameters();Camera.Size chosen=null;double best=1e9;for(Camera.Size s:p.getSupportedPreviewSizes()){double cost=Math.abs(s.width-1920)+Math.abs(s.height-1080)*1.5;if(s.width>=640&&cost<best){best=cost;chosen=s;}}if(chosen==null)chosen=p.getPreviewSize();frameW=chosen.width;frameH=chosen.height;p.setPreviewSize(frameW,frameH);p.setPreviewFormat(ImageFormat.NV21);List<String> focus=p.getSupportedFocusModes();if(focus!=null&&focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);camera.setParameters(p);camera.setDisplayOrientation(rotation);camera.setPreviewTexture(texture.getSurfaceTexture());sizeCamera();
  camera.setPreviewCallback((data,c)->{long now=SystemClock.elapsedRealtime();if(paused||scanning||now-lastScan<320||data==null)return;lastScan=now;scanning=true;final int g=generation,w=frameW,h=frameH,r=rotation;byte[] image=data.clone();recognizer.process(InputImage.fromByteArray(image,w,h,r,InputImage.IMAGE_FORMAT_NV21)).addOnSuccessListener(result->{if(g!=generation||dead)return;lastFrame=image;lastW=w;lastH=h;lastRot=r;process(result,(r%180==0?w:h),(r%180==0?h:w),g);}).addOnFailureListener(x->{if(g==generation)status.setText("Не удалось прочитать кадр");}).addOnCompleteListener(x->{if(g==generation)scanning=false;});});camera.startPreview();
 }catch(Exception e){stopCamera();status.setText("Камера недоступна · открой фото");}}
 void sizeCamera(){if(frameW==0||scene.getWidth()==0)return;int w=rotation%180==0?frameW:frameH,h=rotation%180==0?frameH:frameW;float sc=Math.min((float)scene.getWidth()/w,(float)scene.getHeight()/h);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams((int)(w*sc),(int)(h*sc),Gravity.CENTER);texture.setLayoutParams(lp);}
 void stopCamera(){Camera c=camera;camera=null;lit=false;if(torch!=null)torch.setText("Свет");if(c!=null){try{c.setPreviewCallback(null);c.stopPreview();}catch(Exception ignored){}try{c.release();}catch(Exception ignored){}}}
 void toggleTorch(){if(camera==null)return;try{Camera.Parameters p=camera.getParameters();List<String> f=p.getSupportedFlashModes();if(f==null||!f.contains(Camera.Parameters.FLASH_MODE_TORCH)){toast("Фонарик не поддерживается");return;}lit=!lit;p.setFlashMode(lit?Camera.Parameters.FLASH_MODE_TORCH:Camera.Parameters.FLASH_MODE_OFF);camera.setParameters(p);torch.setText(lit?"Свет ✓":"Свет");}catch(Exception e){toast("Не удалось включить свет");}}
 void toggleFreeze(){if(paused){resumeLive();return;}if(lastFrame==null){toast("Наведи на текст и дождись распознавания");return;}try{ByteArrayOutputStream o=new ByteArrayOutputStream();new YuvImage(lastFrame,ImageFormat.NV21,lastW,lastH,null).compressToJpeg(new Rect(0,0,lastW,lastH),90,o);byte[] jpg=o.toByteArray();Bitmap b=BitmapFactory.decodeByteArray(jpg,0,jpg.length);Matrix m=new Matrix();m.postRotate(lastRot);Bitmap rotated=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);if(rotated!=b)b.recycle();showPhoto(rotated);}catch(Exception e){toast("Кадр не удалось зафиксировать");}}
 void resumeLive(){generation++;scanning=false;paused=false;lastFingerprint="";cancelAI.set(true);refinedText="";refinedKey="";current=new ArrayList<>();lastFrame=null;previousStable="";overlay.invalidate();summary.setText("Наведи камеру на английский текст");photo.setImageDrawable(null);photo.setVisibility(View.GONE);if(frozenBitmap!=null){frozenBitmap.recycle();frozenBitmap=null;}cameraBox.setVisibility(View.VISIBLE);freeze.setText("⏸  Стоп");startCamera();}
 void pickPhoto(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,PICK);}
 void showPhoto(Bitmap b){generation++;scanning=false;paused=true;stopCamera();current=new ArrayList<>();lastFingerprint="";refinedText="";refinedKey="";cancelAI.set(true);if(frozenBitmap!=null&&frozenBitmap!=b)frozenBitmap.recycle();frozenBitmap=b;photo.setImageBitmap(b);photo.setVisibility(View.VISIBLE);cameraBox.setVisibility(View.GONE);freeze.setText("▶  Камера");scanPhoto(b);}
 void scanPhoto(Bitmap b){final int g=++generation;scanning=true;lastFingerprint="";summary.setText("Распознаю изображение…");recognizer.process(InputImage.fromBitmap(b,0)).addOnSuccessListener(r->{if(g==generation)process(r,b.getWidth(),b.getHeight(),g);}).addOnFailureListener(x->{if(g==generation)summary.setText("Не удалось прочитать изображение");}).addOnCompleteListener(x->{if(g==generation)scanning=false;});}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();if(request==PICK){try{Bitmap b;if(Build.VERSION.SDK_INT>=28){b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,source)->{decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);int w=info.getSize().getWidth(),h=info.getSize().getHeight();float s=Math.min(1f,2000f/Math.max(w,h));decoder.setTargetSize(Math.max(1,(int)(w*s)),Math.max(1,(int)(h*s)));});}else{BitmapFactory.Options op=new BitmapFactory.Options();op.inJustDecodeBounds=true;try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,op);}op.inJustDecodeBounds=false;op.inSampleSize=Math.max(1,(Math.max(op.outWidth,op.outHeight)+1999)/2000);try(InputStream in=getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,op);}}if(b!=null)showPhoto(b);else toast("Не удалось открыть фото");}catch(Exception x){toast("Не удалось открыть фото");}}else if(request==GGUF&&importModel!=null)install(importModel,uri);}
 String fingerprint(List<Block> bs){StringBuilder a=new StringBuilder();for(Block b:bs)a.append(b.en).append('\u001f');return a.toString();}
 void process(Text result,int w,int h,int g){
  List<Block> found=new ArrayList<>();for(Text.TextBlock tb:result.getTextBlocks()){Rect box=tb.getBoundingBox();String en=tb.getText().replaceAll("\\s+"," ").trim();if(box==null||en.length()<2||!en.matches("(?s).*[A-Za-z].*"))continue;found.add(new Block(box,en));if(found.size()>=12)break;}found.sort(Comparator.comparingInt((Block v)->v.rect.top).thenComparingInt(v->v.rect.left));
  if(found.isEmpty()){if(paused){current=found;refinedKey="";refinedText="";overlay.imageW=w;overlay.imageH=h;overlay.invalidate();summary.setText("Английский текст не найден");}else if(!current.isEmpty()&&SystemClock.elapsedRealtime()-lastRead>2000){current=found;overlay.invalidate();summary.setText("Наведи камеру на текст");lastFingerprint="";}return;}
  lastRead=SystemClock.elapsedRealtime();String fp=fingerprint(found);overlay.imageW=w;overlay.imageH=h;
  if(fp.equals(lastFingerprint)){
    for(int i=0;i<found.size()&&i<current.size();i++)found.get(i).ru=current.get(i).ru;
    current=found;overlay.invalidate();if(ready)translateFound(found,fp,g);
    considerPrecise(fp,paused);return;
  }
  lastFingerprint=fp;if(!fp.equals(refinedKey))refinedText="";current=found;for(Block b:found){String exact=Glossary.exactClauses(b.en,game);if(exact!=null)b.ru=exact;else synchronized(cache){b.ru=cache.get(b.en);}}overlay.invalidate();refreshSummary();
  if(ready)translateFound(found,fp,g);else if(selectedModel==null){status.setText("Скачай модель перевода · нажми здесь");status.setOnClickListener(v->models());}
  considerPrecise(fp,paused);
 }
 long lastRead=0;boolean translating=false;
 void translateFound(List<Block> bs,String fp,int g){
  if(dead||!ready)return;
  for(Block b:bs){
   if(b.ru!=null||pendingFast>=MAX_FAST)continue;
   String key=b.en;String cached;synchronized(cache){cached=cache.get(key);}if(cached!=null){b.ru=cached;continue;}
   if(!inFlight.add(key))continue;pendingFast++;
   translator.translate(key).addOnSuccessListener(ru->{if(dead)return;synchronized(cache){cache.put(key,ru);}if(!lastFingerprint.equals(refinedKey))for(Block v:current)if(v.en.equals(key)&&Glossary.exactClauses(v.en,game)==null)v.ru=ru;overlay.invalidate();if(refinedText.isEmpty()&&!aiBusy)refreshSummary();}).addOnFailureListener(x->{if(!dead&&!aiBusy)status.setText("Быстрый перевод временно недоступен");}).addOnCompleteListener(x->{pendingFast--;inFlight.remove(key);if(!dead&&!current.isEmpty()&&x.isSuccessful())translateFound(current,lastFingerprint,generation);});
  }
  if(!aiBusy&&ready&&pendingFast==0&&!lastFingerprint.equals(refinedKey))status.setText("●  Быстрый офлайн · "+current.size()+" блоков");
 }
 void considerPrecise(String fp,boolean still){
  if(!autoPrecise||selectedModel==null||fp.isEmpty())return;
  if(!fp.equals(previousStable)){previousStable=fp;stableCount=1;stableSince=SystemClock.elapsedRealtime();}
  else stableCount++;
  if(!still&&(stableCount<2||SystemClock.elapsedRealtime()-stableSince<250))return;
  if(current.size()==1){String exact=Glossary.exactClauses(current.get(0).en,game);if(exact!=null){acceptPrecise(fp,exact);return;}}
  boolean allExact=true;StringJoiner exactPieces=new StringJoiner(" ||| ");for(Block b:current){String e=Glossary.exactClauses(b.en,game);if(e==null){allExact=false;break;}exactPieces.add(e);}if(allExact&&!current.isEmpty()){acceptPrecise(fp,exactPieces.toString());return;}
  if(aiBusy){if(!fp.equals(preciseKey)&&!preciseKey.isEmpty())cancelAI.set(true);return;}
  if(fp.equals(refinedKey))return;
  String cached=preciseCache.get((game?"G":"N")+fp);if(cached!=null){acceptPrecise(fp,cached);return;}
  enhanceFrame(fp,false);
 }
 void acceptPrecise(String fp,String out){
  if(!fp.equals(lastFingerprint)||dead)return;refinedKey=fp;refinedText=out;summary.setText(out.replace("|||"," · "));
  String[] split=out.split("\\s*\\|\\|\\|\\s*",-1);
  if(split.length==current.size()){for(int i=0;i<split.length;i++)if(!split[i].trim().isEmpty())current.get(i).ru=split[i].trim();overlay.invalidate();}
  else if(current.size()==1){current.get(0).ru=out;overlay.invalidate();}
  status.setText("●  Контекст · готово");
 }
 void refreshSummary(){if(!refinedText.isEmpty()){summary.setText(refinedText);return;}String s=joined(false);if(s.isEmpty())s=joined(true);summary.setText(s.isEmpty()?"Наведи камеру на английский текст":s);}
 String joined(boolean en){StringBuilder s=new StringBuilder();for(Block b:current){String x=en?b.en:b.ru;if(x!=null&&!x.isEmpty()){if(s.length()>0)s.append("\n");s.append(x);}}return s.toString();}
 void copy(){String s=refinedText.isEmpty()?joined(false):refinedText.replace("|||","\n");if(s.isEmpty()){toast("Перевод ещё не готов");return;}((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Перевод Линза",s));toast("Скопировано");}
 void details(){String en=joined(true);if(en.isEmpty()){toast("Пока нет текста");return;}String ru=refinedText.isEmpty()?joined(false):refinedText.replace("|||","\n");String hints=Glossary.hints(en,game);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(20),dp(6),dp(20),dp(14));TextView a=t("ОРИГИНАЛ",12,ACC,true);l.addView(a);TextView x=t(en,16,INK,false);x.setTextIsSelectable(true);l.addView(x);pad(l,14);l.addView(t("ПЕРЕВОД"+(refinedText.isEmpty()?"":" · ЛОКАЛЬНЫЙ ИИ"),12,ACC,true));TextView y=t(ru.isEmpty()?"Перевод ещё не готов":ru,17,INK,false);y.setTextIsSelectable(true);l.addView(y);if(!hints.isEmpty()){pad(l,14);l.addView(t("СЛЕНГ / ВЫРАЖЕНИЯ",12,ACC,true));l.addView(t(hints,14,MUTED,false));}ScrollView sc=new ScrollView(this);sc.addView(l);new AlertDialog.Builder(this).setTitle("Текст кадра").setView(sc).setNegativeButton("Закрыть",null).setNeutralButton("Исправить OCR",(d,w)->editText(en)).setPositiveButton("Копировать",(d,w)->copy()).show();}
 void editText(String en){
   if(!paused){toggleFreeze();if(!paused)return;}
   final EditText e=new EditText(this);e.setText(en);e.setGravity(Gravity.TOP|Gravity.START);e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);e.setMinLines(5);e.setPadding(dp(18),dp(10),dp(18),dp(10));new AlertDialog.Builder(this).setTitle("Исправь распознанный текст").setView(e).setNegativeButton("Отмена",null).setPositiveButton("Перевести",(d,w)->{
     String clean=e.getText().toString().trim();if(clean.isEmpty()){toast("Нет текста");return;}
     generation++;scanning=false;cancelAI.set(true);refinedKey="";refinedText="";List<Block> bs=new ArrayList<>();int iw=frozenBitmap==null?1000:frozenBitmap.getWidth(),ih=frozenBitmap==null?1000:frozenBitmap.getHeight();Block b=new Block(new Rect(iw/10,ih/3,iw*9/10,ih*2/3),clean);b.ru=Glossary.exactClauses(clean,game);bs.add(b);current=bs;lastFingerprint=fingerprint(bs);overlay.imageW=iw;overlay.imageH=ih;overlay.invalidate();refreshSummary();if(ready)translateFound(bs,lastFingerprint,generation);if(selectedModel!=null){autoPrecise=true;context.setText("Точно · авто");considerPrecise(lastFingerprint,true);}
   }).show();
 }
 void models(){String[] entries=new String[AiModels.options().size()+1];entries[0]="Быстрый ML Kit (~30 МБ) — предварительный";for(int i=0;i<AiModels.options().size();i++){AiModels.Model m=AiModels.options().get(i);entries[i+1]=m.label+" · "+String.format(Locale.US,"%.1f ГБ",m.bytes/1e9)+(AiModels.installed(this,m)?" · установлен":"");}new AlertDialog.Builder(this).setTitle("Бесплатные модели").setItems(entries,(d,i)->{if(i==0){download();return;}AiModels.Model m=AiModels.options().get(i-1);if(AiModels.installed(this,m)){selectedModel=m;modelChip.setText("Hy-MT3 ✓");autoPrecise=true;context.setText("Точно · авто");considerPrecise(lastFingerprint,true);toast("Точный режим включён");return;}if(!LocalAi.supported()){toast("Локальная нейросеть недоступна на этой архитектуре");return;}new AlertDialog.Builder(this).setTitle(m.label).setMessage("Специализированная модель перевода Tencent Hy-MT3; бесплатно и без API. Файл "+String.format(Locale.US,"%.2f ГБ",m.bytes/1e9)+". Скачивай по Wi‑Fi. Обработка выполняется на телефоне; уточнение занимает время в зависимости от длины текста и мощности телефона.").setNegativeButton("Отмена",null).setNeutralButton("Из файла",(a,b)->{importModel=m;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(intent,GGUF);}).setPositiveButton("Скачать",(a,b)->install(m,null)).show();}).show();}
 void install(AiModels.Model m,Uri uri){if(aiBusy){toast("Сначала дождись ответа ИИ");return;}ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);if(m.isQwen3()&&mem.totalMem<6500000000L){toast("Для 4B нужно не менее 7 ГБ ОЗУ; выбери 1.5B");return;}cancelDownload=new AtomicBoolean(false);AtomicBoolean token=cancelDownload;ProgressDialog p=new ProgressDialog(this);p.setTitle(m.label);p.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);p.setMax(100);p.setCancelable(false);p.setButton(DialogInterface.BUTTON_NEGATIVE,"Отменить",(d,w)->token.set(true));p.show();aiWorker.execute(()->{try{AiModels.Progress cb=(done,total)->runOnUiThread(()->{if(!dead)p.setProgress((int)(100*done/total));});if(uri==null)AiModels.download(this,m,token,cb);else AiModels.importModel(this,m,uri,token,cb);runOnUiThread(()->{if(dead)return;p.dismiss();selectedModel=m;modelChip.setText("Hy-MT3 ✓");autoPrecise=true;context.setText("Точно · авто");considerPrecise(lastFingerprint,true);toast("Модель готова");});}catch(Exception e){runOnUiThread(()->{if(dead)return;p.dismiss();toast(token.get()?"Отменено":e.getMessage());});}});}
 void switchPrecise(){if(selectedModel==null){models();return;}autoPrecise=!autoPrecise;context.setText(autoPrecise?"Точно · авто":"Быстро / ИИ");if(!autoPrecise){cancelAI.set(true);status.setText("Быстрый режим");return;}considerPrecise(lastFingerprint,true);}
 void enhanceFrame(String fp,boolean openDetails){
  if(aiBusy||selectedModel==null||fp.isEmpty())return;
  StringBuilder sb=new StringBuilder();for(Block b:current){if(sb.length()>0)sb.append(" ||| ");sb.append(b.en);}
  String source=sb.toString();if(source.trim().isEmpty())return;
  if(source.length()>1500){status.setText("Для точного режима приблизь один абзац");return;}
  final String sourceText=source;
  final String key=(game?"G":"N")+fp;
  String hints=Glossary.hints(source,game);
  final String user=(hints.isEmpty()?"":"Reference these translations if appropriate:\n"+hints+"\n\n")+"Translate the following text into Russian. Only output the translated result, without additional explanation. Preserve the exact number and position of ||| delimiters. "+(game?"Use natural Russian video game terminology and slang. ":"Use natural Russian, preserving the original meaning and idioms. ")+"\n\n"+source;
  AiModels.Model mdl=selectedModel;AtomicBoolean token=new AtomicBoolean(false);cancelAI=token;aiBusy=true;preciseKey=fp;status.setText("Hy-MT3 · уточняет смысл…");
  int maxTokens=Math.min(512,Math.max(32,(int)(source.length()*0.55)+24));
  aiWorker.execute(()->{try{
    String answer=LocalAi.generate(AiModels.file(this,mdl).getAbsolutePath(),"",user,maxTokens,2048,4,token,partial->runOnUiThread(()->{
     if(!dead&&!token.get()&&fp.equals(lastFingerprint))summary.setText(partial.replace("|||"," · "));
    })).trim();
    if(!QualityGuard.plausible(sourceText,answer))throw new IllegalStateException("Неуверенный ответ. Сохранил быстрый перевод.");
    final String out=answer;runOnUiThread(()->{if(dead||token.get())return;preciseCache.put(key,out);acceptPrecise(fp,out);if(openDetails&&fp.equals(lastFingerprint))details();});
   }catch(Exception e){runOnUiThread(()->{if(!dead&&!token.get()){status.setText("Hy-MT3: "+e.getMessage());autoPrecise=false;context.setText("Точно / ИИ");}});}
   finally{runOnUiThread(()->{if(dead)return;aiBusy=false;preciseKey="";if(autoPrecise&&!lastFingerprint.equals(fp))considerPrecise(lastFingerprint,paused);});}
  });
 }
 void toast(String x){Toast.makeText(this,x==null?"Ошибка":x,Toast.LENGTH_SHORT).show();}
 class Overlay extends View{
  Paint p=new Paint(3);int imageW,imageH;RectF transform=new RectF();Overlay(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
  protected void onDraw(Canvas c){super.onDraw(c);int vw=getWidth(),vh=getHeight();if(vw==0||vh==0)return;float sc=imageW==0?1:Math.min((float)vw/imageW,(float)vh/imageH);float dx=imageW==0?0:(vw-imageW*sc)/2,dy=imageH==0?0:(vh-imageH*sc)/2;
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(ACC);float x=dp(18),y=dp(18),s=dp(20);c.drawLine(x,y,x+s,y,p);c.drawLine(x,y,x,y+s,p);c.drawLine(vw-x,y,vw-x-s,y,p);c.drawLine(vw-x,y,vw-x,y+s,p);c.drawLine(x,vh-y,x+s,vh-y,p);c.drawLine(x,vh-y,x,vh-y-s,p);c.drawLine(vw-x,vh-y,vw-x-s,vh-y,p);c.drawLine(vw-x,vh-y,vw-x,vh-y-s,p);p.setStyle(Paint.Style.FILL);
   if(current.isEmpty())return;
   for(Block b:current){RectF z=new RectF(dx+b.rect.left*sc,dy+b.rect.top*sc,dx+b.rect.right*sc,dy+b.rect.bottom*sc);if(showOriginal){p.setColor(0x99cbf581);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.5f));c.drawRoundRect(z,dp(5),dp(5),p);p.setStyle(Paint.Style.FILL);continue;}
    if(b.ru==null){p.setColor(0x99cbf581);p.setStyle(Paint.Style.STROKE);c.drawRoundRect(z,dp(5),dp(5),p);p.setStyle(Paint.Style.FILL);continue;}
    z.inset(-dp(3),-dp(3));z.left=Math.max(dp(4),z.left);z.right=Math.min(vw-dp(4),Math.max(z.left+dp(55),z.right));float font=Math.max(dp(10),Math.min(dp(17),z.height()*.48f));p.setTypeface(Typeface.create("sans-serif-medium",0));p.setTextSize(font);List<String> lines=wrap(b.ru,z.width()-dp(8),p);while(lines.size()*(font*1.12f)+dp(7)>z.height()&&font>dp(9)){font-=1;p.setTextSize(font);lines=wrap(b.ru,z.width()-dp(8),p);}
    int visible=Math.max(1,Math.min(lines.size(),(int)((Math.max(z.height(),dp(25))-dp(5))/(font*1.13f))));z.bottom=Math.min(vh-dp(2),Math.max(z.bottom,z.top+font*1.13f*visible+dp(6)));p.setColor(0xed13201b);c.drawRoundRect(z,dp(6),dp(6),p);p.setColor(INK);float baseline=z.top+font+dp(2);for(int j=0;j<visible;j++){String line=lines.get(j);if(j==visible-1&&visible<lines.size()){while(line.length()>0&&p.measureText(line+"…")>z.width()-dp(8))line=line.substring(0,line.length()-1);line+="…";}c.drawText(line,z.left+dp(4),baseline,p);baseline+=font*1.13f;}
   }
  }
  List<String> wrap(String s,float w,Paint p){List<String> r=new ArrayList<>();String remaining=s.trim();while(!remaining.isEmpty()&&r.size()<30){int n=Math.max(1,p.breakText(remaining,true,Math.max(1,w),null));if(n<remaining.length()){int cut=remaining.lastIndexOf(' ',n);if(cut>0)n=cut;}r.add(remaining.substring(0,n).trim());remaining=remaining.substring(n).trim();}return r;}
  public boolean onTouchEvent(android.view.MotionEvent e){if(e.getAction()==MotionEvent.ACTION_UP){if(current.isEmpty()&&camera!=null){try{camera.autoFocus((ok,cam)->{});}catch(Exception ignored){}}else details();return true;}return true;}
 }
}
