package uk.glimpse.viewer;

import android.app.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Semaphore;

/** This WebView renders bundled assets only. No JS interface, external navigation or remote HTML. */
public final class MainActivity extends Activity {
    private static final String HOST="appassets.androidplatform.net", ROOT="https://"+HOST+"/";
    private ExoPlayer player;
    private android.widget.FrameLayout movie;
    private void closeMovie() {
        if(movie!=null) {
            ((ViewGroup)movie.getParent()).removeView(movie);
            movie=null;
        }
        if(player!=null) {player.release();player=null;}
    }
    private void play(Uri request) {
        closeMovie();
        try {
            String index=request.getQueryParameter("index");
            Uri media;
            if(index!=null) media=files.get(Integer.parseInt(index));
            else {
                String base=request.getQueryParameter("url");
                PhotosHttp.check(base,true);
                media=Uri.parse(base+"=dv");
            }
            movie=new android.widget.FrameLayout(this);
            movie.setBackgroundColor(Color.BLACK);
            movie.setClickable(true);
            PlayerView controls=new PlayerView(this);
            controls.setShowNextButton(false);
            controls.setShowPreviousButton(false);
            movie.addView(controls);
            android.widget.Button close=new android.widget.Button(this);
            close.setText("Done");
            close.setOnClickListener(v->closeMovie());
            movie.addView(close,new android.widget.FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END));
            ((ViewGroup)web.getParent()).addView(movie);
            player=new ExoPlayer.Builder(this).build();
            controls.setPlayer(player);
            player.addListener(new Player.Listener(){
                @Override public void onPlayerError(PlaybackException error) { unavailable(); }
                @Override public void onPlaybackStateChanged(int state){
                    if(state==Player.STATE_ENDED) closeMovie();
                }
            });
            player.setMediaItem(MediaItem.fromUri(media));
            player.prepare();
            player.play();
        } catch(Exception ignored) { unavailable(); }
    }
    private void unavailable() {
        closeMovie();
        if(web!=null) web.evaluateJavascript("tip('This clip cannot be played on this device')",null);
    }
    private WebView web;
    private final PhotosHttp http=new PhotosHttp();
    private final Semaphore pictures=new Semaphore(2);
    private final ArrayList<Uri> files=new ArrayList<>();
    private volatile String initial="{}";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        try { accept(getIntent()); }
        catch(Exception ex) { initial="{\"error\":true}"; files.clear(); }
        setIntent(new Intent());
        web=new WebView(this);
        web.setBackgroundColor(Color.rgb(246,247,239));
        web.setLongClickable(false);
        web.setOnLongClickListener(v->true);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccess(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSaveFormData(false);
        settings.setGeolocationEnabled(false);
        CookieManager.getInstance().setAcceptCookie(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest r) {
                if (r.isForMainFrame() && r.getUrl().toString().equals(ROOT+"finish")) requestExit();
                if (r.isForMainFrame() && r.getUrl().toString().startsWith(ROOT+"play?")) play(r.getUrl());
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r) {
                try {
                    Uri u=r.getUrl();
                    if (!"https".equals(u.getScheme()) || !HOST.equals(u.getAuthority()) ||
                            !"GET".equals(r.getMethod())) return failure(403);
                    return serve(u);
                } catch (PhotosHttp.Refused e) {
                    return failure(403);
                } catch (Exception e) {
                    return failure(503);
                }
            }
        });
        FrameLayoutCompat frame=new FrameLayoutCompat(this);
        frame.addView(web);
        setContentView(frame);
        web.loadUrl(ROOT+"index.html");
    }

    private static class FrameLayoutCompat extends android.widget.FrameLayout {
        FrameLayoutCompat(Context context) {
            super(context);
            setBackgroundColor(0xff112f2d);
            if (Build.VERSION.SDK_INT>=35) setOnApplyWindowInsetsListener((v,i)->{
                Insets in=i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(in.left,in.top,in.right,in.bottom);
                return i;
            });
        }
    }
    // Do not let a new share change the active collection from under a child.
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!Intent.ACTION_SEND.equals(intent.getAction()) &&
                !Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) return;
        web.evaluateJavascript("typeof reading==='boolean' && !reading && !source", allowed->{
            if (web==null) return;
            if (!"true".equals(allowed)) {
                android.widget.Toast.makeText(this,"End this session before sharing another set.",android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            files.clear();
            try { accept(intent); }
            catch (Exception ignored) { initial="{\"error\":true}"; files.clear(); }
            web.reload();
        });
    }
    @Override protected void onResume() {
        super.onResume();
        if(web!=null) web.onResume();
    }
    @Override protected void onPause() {
        if(web!=null) web.onPause();
        closeMovie();
        super.onPause();
    }
    @Override public void onBackPressed() {
        if(player!=null) {closeMovie();return;}
        if(web!=null) web.evaluateJavascript("typeof handleBack==='function' && handleBack()",null);
    }
    private void requestExit(){
        if (isFinishing()) return;
        if (getSystemService(ActivityManager.class).getLockTaskModeState()!=ActivityManager.LOCK_TASK_MODE_NONE) {
            android.widget.Toast.makeText(this,"Unpin Glimpse before ending the session.",android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        finishAndRemoveTask();
    }
    @Override protected void onDestroy() {
        closeMovie();
        http.close();
        if(web!=null) {
            ((ViewGroup)web.getParent()).removeView(web);
            web.stopLoading();
            web.clearHistory();
            web.clearCache(true);
            web.destroy();
            web=null;
        }
        super.onDestroy();
    }
    private void accept(Intent intent) throws Exception {
        String action=intent.getAction(), type=intent.getType();
        boolean multi=Intent.ACTION_SEND_MULTIPLE.equals(action);
        if (!multi && !Intent.ACTION_SEND.equals(action)) return;
        if ("text/plain".equals(type) && !multi) {
            CharSequence text=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if(text==null || text.length()>8192) throw new IOException();
            initial=new JSONObject().put("text",text.toString()).toString();
            return;
        }
        if (type==null || (!type.startsWith("image/") && !type.startsWith("video/") && !multi)) throw new IOException();
        LinkedHashSet<Uri> selected=new LinkedHashSet<>();
        if (multi) {
            ArrayList<Uri> uris=intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris!=null) selected.addAll(uris);
        } else {
            Uri uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri!=null) selected.add(uri);
        }
        if (selected.isEmpty() && intent.getClipData()!=null) {
            ClipData clip=intent.getClipData();
            for(int i=0;i<clip.getItemCount();i++) selected.add(clip.getItemAt(i).getUri());
        }
        if(selected.isEmpty() || selected.size()>20000) throw new IOException();
        for(Uri u : selected) {
            if (u==null || !"content".equals(u.getScheme()) || u.getAuthority()==null) throw new IOException();
            files.add(u);
        }
        initial="{\"count\":"+files.size()+"}";
    }
    private WebResourceResponse serve(Uri u) throws Exception {
        String path=u.getPath();
        if ("/index.html".equals(path) || "/style.css".equals(path) || "/viewer.js".equals(path) || "/album.js".equals(path)) {
            String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":"text/html";
            return response(mime,200,getAssets().open(path.substring(1)));
        }
        if ("/init".equals(path)) {
            String json=initial.contains("\"count\"") && !files.isEmpty()
                    ? MediaSupport.describe(getContentResolver(),files) : initial;
            return bytes("application/json",json.getBytes(StandardCharsets.UTF_8));
        }
        if ("/stop".equals(path)) {
            runOnUiThread(this::closeMovie);
            return bytes("text/plain",new byte[0]);
        }
        if ("/motion".equals(path)) {
            Uri file=files.get(Integer.parseInt(u.getQueryParameter("index")));
            boolean motion=MediaSupport.motion(getContentResolver(),file);
            return bytes("text/plain",new byte[]{(byte)(motion?49:48)});
        }
        if ("/data".equals(path)) {
            String url=u.getQueryParameter("url");
            if(url==null) throw new IOException();
            byte[] raw=http.read(url,u.getQueryParameter("body"),u.getQueryParameter("referer"),false);
            return bytes("text/plain",raw);
        }
        if ("/image".equals(path)) {
            pictures.acquire();
            try {
                boolean detail="detail".equals(u.getQueryParameter("size"));
                int side="tile".equals(u.getQueryParameter("size")) ? 360 : detail?4096:1920;
                String index=u.getQueryParameter("index");
                ImageDecoder.Source source;
                if (index!=null) {
                    Uri uri=files.get(Integer.parseInt(index));
                    if ("1".equals(u.getQueryParameter("video"))) return compress(MediaSupport.poster(this,uri,side),84);
                    String mime=getContentResolver().getType(uri);
                    if (!"tile".equals(u.getQueryParameter("size")) && ("image/gif".equals(mime) || "image/webp".equals(mime))) {
                        try (InputStream in=getContentResolver().openInputStream(uri)) {
                            if(in!=null) return bytes(mime,http.bounded(in,16*1024*1024));
                        } catch (IOException ignored) {}
                    }
                    source=ImageDecoder.createSource(getContentResolver(),uri);
                } else {
                    String address=u.getQueryParameter("url");
                    PhotosHttp.check(address,true);
                    String resized=address+"=w"+side+"-h"+side;
                    byte[] data=http.read(resized,null,null,true);
                    source=ImageDecoder.createSource(java.nio.ByteBuffer.wrap(data));
                }
                Bitmap image=ImageDecoder.decodeBitmap(source,(decoder,info,src)->{
                    int w=info.getSize().getWidth(), h=info.getSize().getHeight();
                    float ratio=Math.min(1f, (float)side/Math.max(w,h));
                    long pixels=Math.min(12000000L,Runtime.getRuntime().maxMemory()/32);
                    ratio=Math.min(ratio,(float)Math.sqrt(pixels/((double)w*h)));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    decoder.setTargetSize(Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)));
                });
                return compress(image,side==360?83:detail?96:91);
            } finally { pictures.release(); }
        }
        return failure(404);
    }
    private WebResourceResponse compress(Bitmap image,int quality) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try { image.compress(image.hasAlpha()?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,quality,out);
            return bytes(image.hasAlpha()?"image/png":"image/jpeg",out.toByteArray());
        } finally { image.recycle(); }
    }
    private WebResourceResponse bytes(String type,byte[] data){
        return response(type,200,new ByteArrayInputStream(data));
    }
    private WebResourceResponse failure(int code) {
        return response("text/plain",code,new ByteArrayInputStream(new byte[0]));
    }
    private WebResourceResponse response(String type,int status,InputStream data) {
        Map<String,String> headers=new HashMap<>();
        headers.put("Cache-Control","no-store, max-age=0");
        headers.put("X-Content-Type-Options","nosniff");
        headers.put("Referrer-Policy","no-referrer");
        return new WebResourceResponse(type,type.startsWith("image")?null:"UTF-8",status,
                status==200?"OK":"Unavailable",headers,data);
    }
}
