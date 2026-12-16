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
import android.util.Log;
import android.view.*;
import android.webkit.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/** This WebView renders bundled assets only. No JS interface, external navigation or remote HTML. */
public final class MainActivity extends Activity {
    private static final String HOST="appassets.androidplatform.net", ROOT="https://"+HOST+"/";
    private static final String TAG="Glimpse", PREFERENCES="settings", AUTOPLAY="autoplay";
    private static final String NO_CLIP="";
    private ExoPlayer player;
    private android.widget.FrameLayout movie;
    private String currentClip=NO_CLIP;
    private int safeTop, safeRight, safeBottom, safeLeft;
    private void closeMovie() {
        if(movie!=null) {
            ((ViewGroup)movie.getParent()).removeView(movie);
            movie=null;
        }
        if(player!=null) {player.release();player=null;}
        if(!currentClip.isEmpty()) {
            String closed=currentClip;
            currentClip=NO_CLIP;
            if(web!=null) web.evaluateJavascript("typeof clipClosed==='function' && clipClosed("+JSONObject.quote(closed)+")",null);
        }
    }
    private void stopClip(String clip) {
        if(clip==null || clip.equals(currentClip)) closeMovie();
    }
    /** Motion clips sit over the still without controls so swipes still reach the viewer underneath. */
    private void play(Uri request) {
        closeMovie();
        try {
            String index=request.getQueryParameter("index");
            Uri media;
            if(index!=null) media=mediaAt(Integer.parseInt(index));
            else {
                String base=request.getQueryParameter("url");
                PhotosHttp.check(base,true);
                media=Uri.parse(base+"=dv");
            }
            boolean motion="motion".equals(request.getQueryParameter("mode"));
            String clip=request.getQueryParameter("clip");
            currentClip=clip==null?NO_CLIP:clip;
            PlayerView controls=new PlayerView(this);
            controls.setShowNextButton(false);
            controls.setShowPreviousButton(false);
            if(motion) {
                movie=new android.widget.FrameLayout(this);
                controls.setUseController(false);
                controls.setShutterBackgroundColor(Color.TRANSPARENT);
                controls.setClickable(false);
                movie.addView(controls);
            } else {
                SwipeLayout overlay=new SwipeLayout(this,this::moveFromClip);
                movie=overlay;
                movie.setBackgroundColor(Color.BLACK);
                movie.setClickable(true);
                movie.addView(controls);
                android.widget.Button close=new android.widget.Button(this);
                close.setText("Done");
                close.setOnClickListener(v->closeMovie());
                movie.addView(close,new android.widget.FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END));
                movie.setPadding(safeLeft,safeTop,safeRight,safeBottom);
                overlay.excludeFromSwipes(controls.findViewById(androidx.media3.ui.R.id.exo_progress));
            }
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
    private void moveFromClip(int direction) {
        closeMovie();
        if(web!=null) web.evaluateJavascript("typeof go==='function' && go(position+("+direction+"))",null);
    }
    private void unavailable() {
        closeMovie();
        if(web!=null) web.evaluateJavascript("tip('This clip cannot be played on this device')",null);
    }
    private WebView web;
    private final PhotosHttp http=new PhotosHttp();
    private static final String TILE="tile";
    private static final int TILE_SIDE=360, PICTURE_SIDE=1920, DETAIL_SIDE=4096;
    private static final int TILE_CACHE_BYTES=32*1024*1024;
    private final Semaphore pictures=new Semaphore(2);
    // Tiles get their own permits so a screen of thumbnails never queues behind full-size decodes.
    private final Semaphore tilePermits=new Semaphore(4);
    // Memory only, so revisiting the grid is instant without writing pictures to storage.
    private final android.util.LruCache<String,EncodedImage> tiles=new android.util.LruCache<>(TILE_CACHE_BYTES){
        @Override protected int sizeOf(String key,EncodedImage image) { return image.data.length; }
    };
    private static final int PICK_REQUEST=1;
    private static final String SAVED_SET_FILE="saved-set";
    private final ExecutorService background=Executors.newSingleThreadExecutor();
    // Guarded by this activity's monitor: requests are served on WebView threads, picks arrive on the main thread.
    private SavedSet collection;
    private final ArrayList<Uri> pendingShare=new ArrayList<>();
    private String launchMessage;
    private int generation, lostOnLaunch;
    private List<String> lastBatch=Collections.emptyList();
    private boolean photoPickerUsed;
    // Taken before the activity's monitor, never while holding it, so file writes stay in snapshot order.
    private final Object fileLock=new Object();
    private final java.util.concurrent.atomic.AtomicBoolean positionSavePending=new java.util.concurrent.atomic.AtomicBoolean();
    private static final int PHOTO_PICKER_GRANT_LIMIT=5000;
    private static final int DOCUMENT_GRANT_LIMIT_BEFORE_ANDROID_11=128, DOCUMENT_GRANT_LIMIT=512;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
        }
        collection=SavedSet.load(new File(getFilesDir(),SAVED_SET_FILE));
        reconcileGrants();
        receiveShare(getIntent());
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
            @Override public void onPageFinished(WebView view, String url) { publishSafeArea(); }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest r) {
                if (r.isForMainFrame() && r.getUrl().toString().equals(ROOT+"finish")) requestExit();
                if (r.isForMainFrame() && r.getUrl().toString().startsWith(ROOT+"play?")) play(r.getUrl());
                if (r.isForMainFrame() && r.getUrl().toString().equals(ROOT+"pick")) pickMedia();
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
                    Log.w(TAG,"Could not serve "+r.getUrl().getPath()+": "+e.getClass().getSimpleName());
                    return failure(503);
                }
            }
        });
        android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        frame.addView(web);
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R) frame.setOnApplyWindowInsetsListener((view,insets)->{
            Insets safe=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            safeTop=safe.top;safeRight=safe.right;safeBottom=safe.bottom;safeLeft=safe.left;
            if(movie!=null && movie.isClickable()) movie.setPadding(safeLeft,safeTop,safeRight,safeBottom);
            publishSafeArea();
            return insets;
        });
        setContentView(frame);
        loadViewer();
    }

    private void loadViewer() {
        Uri.Builder address=Uri.parse(ROOT+"index.html").buildUpon().appendQueryParameter("version",versionName());
        int shared=pendingShareCount();
        if(shared>0) address.appendQueryParameter("shared",String.valueOf(shared));
        web.loadUrl(address.build().toString());
    }

    private synchronized int pendingShareCount() {
        return pendingShare.size();
    }

    private void receiveShare(Intent intent) {
        try { accept(intent); }
        catch(Exception unreadable) {
            synchronized(this) { launchMessage="{\"error\":true}"; pendingShare.clear(); }
        }
    }

    private void collectionChanged(boolean picked) {
        if(web!=null) web.evaluateJavascript("typeof collectionChanged==='function' && collectionChanged("+picked+")",null);
    }

    private static boolean photoPickerAvailable() {
        return Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU ||
                (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R &&
                        android.os.ext.SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R)>=2);
    }

    /** Android may drop old grants once its cap is reached, and a failed clear can leave grants behind. */
    private void reconcileGrants() {
        Set<String> granted=new HashSet<>();
        for(UriPermission permission : getContentResolver().getPersistedUriPermissions())
            if(permission.isReadPermission()) granted.add(permission.getUri().toString());
        Set<String> inSet=new HashSet<>();
        synchronized(this) {
            Log.i(TAG,"Persisted grants: "+granted.size()+", saved items: "+collection.size());
            // Losing every grant at once is far likelier to be a platform quirk than real revocation.
            if(granted.isEmpty() && collection.size()>0) return;
            lostOnLaunch=collection.reconcile(granted);
            for(SavedSet.Entry entry : collection.entries()) inSet.add(entry.uri);
        }
        for(String uri : granted) if(!inSet.contains(uri)) release(uri);
        if(lostOnLaunch>0) {
            Log.w(TAG,lostOnLaunch+" saved items lost their access since the last visit");
            saveCollection();
        }
    }

    private void release(String uri) {
        try { getContentResolver().releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch(SecurityException alreadyReleased) {}
    }

    private int grantLimit() {
        if(photoPickerUsed) return PHOTO_PICKER_GRANT_LIMIT;
        return Build.VERSION.SDK_INT>=Build.VERSION_CODES.R?DOCUMENT_GRANT_LIMIT:DOCUMENT_GRANT_LIMIT_BEFORE_ANDROID_11;
    }

    private void saveCollection() {
        synchronized(fileLock) {
            List<String> lines;
            File file;
            synchronized(this) { lines=collection.serialise(); file=collection.file(); }
            try { SavedSet.write(file,lines); }
            catch(IOException failure) { Log.w(TAG,"Could not save the set: "+failure.getClass().getSimpleName()); }
        }
    }

    private void pickMedia() {
        photoPickerUsed=photoPickerAvailable();
        if(photoPickerUsed) {
            int limit=android.provider.MediaStore.getPickImagesMaxLimit();
            Log.i(TAG,"Photo picker allows "+limit+" items per pick");
            Intent picker=new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES)
                    .putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX,limit);
            try { startActivityForResult(picker,PICK_REQUEST); return; }
            catch(ActivityNotFoundException unavailable) {
                Log.w(TAG,"Photo picker unavailable, using the document picker");
                photoPickerUsed=false;
            }
        }
        Intent documents=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        startActivityForResult(documents,PICK_REQUEST);
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=PICK_REQUEST || result!=RESULT_OK || data==null) return;
        ArrayList<Uri> picked=new ArrayList<>();
        if(data.getClipData()!=null) {
            ClipData clip=data.getClipData();
            for(int i=0;i<clip.getItemCount();i++) if(clip.getItemAt(i).getUri()!=null) picked.add(clip.getItemAt(i).getUri());
        } else if(data.getData()!=null) picked.add(data.getData());
        if(picked.isEmpty()) return;
        ArrayList<Uri> remembered=new ArrayList<>();
        // Past the cap Android silently evicts the oldest grants, so extra items stay for this visit instead.
        int available=grantLimit()-getContentResolver().getPersistedUriPermissions().size();
        for(Uri uri : picked) {
            if(remembered.size()>=available) break;
            try {
                getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                remembered.add(uri);
            } catch(SecurityException notPersistable) {
                Log.w(TAG,"Picked item cannot be remembered, keeping it for this visit");
            }
        }
        background.execute(()->{
            try {
                addToCollection(picked,remembered);
                Log.i(TAG,"Picked "+picked.size()+" items, "+remembered.size()+" remembered");
            } catch(Exception failure) {
                Log.w(TAG,"Could not add picked items: "+failure.getClass().getSimpleName());
            }
            runOnUiThread(()->collectionChanged(true));
        });
    }

    /** Returns how many items were new to the set. */
    private int addToCollection(List<Uri> items,Collection<Uri> remembered) throws Exception {
        List<String[]> descriptions=MediaSupport.describe(getContentResolver(),items);
        ArrayList<String> added=new ArrayList<>();
        synchronized(this) {
            for(int i=0;i<items.size();i++) {
                String[] description=descriptions.get(i);
                String uri=items.get(i).toString();
                if(description==null) continue;
                if(collection.add(uri,description[0],description[1],remembered.contains(items.get(i)))==1) added.add(uri);
            }
            lastBatch=added;
        }
        saveCollection();
        return added.size();
    }

    private synchronized Uri mediaAt(int index) {
        return Uri.parse(collection.get(index).uri);
    }

    private String collectionJson(int shared) throws org.json.JSONException {
        JSONArray media=new JSONArray();
        synchronized(this) {
            List<SavedSet.Entry> entries=collection.entries();
            for(int i=0;i<entries.size();i++) {
                SavedSet.Entry entry=entries.get(i);
                media.put(new JSONObject().put("local",i).put("name",entry.name).put("mime",entry.mime));
            }
            JSONObject result=new JSONObject().put("media",media).put("position",collection.position())
                    .put("visitOnly",collection.visitOnlyCount()).put("shared",shared)
                    .put("generation",generation).put("lost",lostOnLaunch);
            lostOnLaunch=0;
            return result.toString();
        }
    }

    /** Photos draw behind the system bars, so the page needs the obscured edges to keep controls reachable. */
    private void publishSafeArea() {
        if(web==null) return;
        float density=getResources().getDisplayMetrics().density;
        web.evaluateJavascript("typeof setSafeArea==='function' && setSafeArea("+
                safeTop/density+","+safeRight/density+","+safeBottom/density+","+safeLeft/density+")",null);
    }

    private void showSystemBars(boolean visible) {
        if (Build.VERSION.SDK_INT<Build.VERSION_CODES.R) return;
        WindowInsetsController controller=getWindow().getInsetsController();
        if(controller==null) return;
        if(visible) controller.show(WindowInsets.Type.systemBars());
        else {
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsets.Type.systemBars());
        }
    }

    private SharedPreferences preferences() {
        return getSharedPreferences(PREFERENCES,MODE_PRIVATE);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(),0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    // Do not let a new share change the set from under a child. Otherwise a share adds to the set.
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
            receiveShare(intent);
            collectionChanged(false);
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
        tiles.evictAll();
        background.shutdownNow();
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
            synchronized(this) { launchMessage=new JSONObject().put("text",text.toString()).toString(); }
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
        for(Uri u : selected)
            if (u==null || !"content".equals(u.getScheme()) || u.getAuthority()==null) throw new IOException();
        synchronized(this) { pendingShare.clear(); pendingShare.addAll(selected); }
    }
    private WebResourceResponse serve(Uri u) throws Exception {
        String path=u.getPath();
        if ("/index.html".equals(path) || "/style.css".equals(path) || "/viewer.js".equals(path) || "/album.js".equals(path)) {
            String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":"text/html";
            return response(mime,200,getAssets().open(path.substring(1)));
        }
        if ("/init".equals(path)) {
            String message;
            ArrayList<Uri> shared;
            synchronized(this) {
                message=launchMessage;
                launchMessage=null;
                shared=new ArrayList<>(pendingShare);
                pendingShare.clear();
            }
            if(message==null && !shared.isEmpty()) addToCollection(shared,Collections.emptySet());
            String json=message!=null?message:collectionJson(shared.size());
            return bytes("application/json",json.getBytes(StandardCharsets.UTF_8));
        }
        if ("/position".equals(path)) {
            int index=Integer.parseInt(u.getQueryParameter("index"));
            synchronized(this) { collection.position(index); }
            if(positionSavePending.compareAndSet(false,true)) background.execute(()->{
                positionSavePending.set(false);
                saveCollection();
            });
            return bytes("text/plain",new byte[0]);
        }
        if ("/clear".equals(path)) {
            List<String> released;
            synchronized(this) { released=collection.clear(); generation++; lastBatch=Collections.emptyList(); }
            for(String uri : released) release(uri);
            tiles.evictAll();
            saveCollection();
            return bytes("text/plain",new byte[0]);
        }
        if ("/discard".equals(path)) {
            List<String> released;
            synchronized(this) { released=collection.remove(lastBatch); generation++; lastBatch=Collections.emptyList(); }
            for(String uri : released) release(uri);
            tiles.evictAll();
            saveCollection();
            return bytes("text/plain",new byte[0]);
        }
        if ("/stop".equals(path)) {
            String clip=u.getQueryParameter("clip");
            runOnUiThread(()->stopClip(clip));
            return bytes("text/plain",new byte[0]);
        }
        if ("/system-bars".equals(path)) {
            boolean visible=!"0".equals(u.getQueryParameter("visible"));
            runOnUiThread(()->showSystemBars(visible));
            return bytes("text/plain",new byte[0]);
        }
        if ("/preferences".equals(path)) {
            String autoplay=u.getQueryParameter(AUTOPLAY);
            if(autoplay!=null) preferences().edit().putBoolean(AUTOPLAY,"1".equals(autoplay)).apply();
            String json=new JSONObject().put(AUTOPLAY,preferences().getBoolean(AUTOPLAY,true)).toString();
            return bytes("application/json",json.getBytes(StandardCharsets.UTF_8));
        }
        if ("/motion".equals(path)) {
            Uri file=mediaAt(Integer.parseInt(u.getQueryParameter("index")));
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
            if (TILE.equals(u.getQueryParameter("size"))) return tile(u);
            pictures.acquire();
            try {
                boolean detail="detail".equals(u.getQueryParameter("size"));
                EncodedImage image=decode(u,detail?DETAIL_SIDE:PICTURE_SIDE,detail?96:91);
                return bytes(image.mime,image.data);
            } finally { pictures.release(); }
        }
        return failure(404);
    }
    /** The gallery provider usually has a ready-made thumbnail, which is far faster than decoding the original. */
    private WebResourceResponse tile(Uri request) throws Exception {
        String key=request.getEncodedQuery();
        EncodedImage cached=tiles.get(key);
        if (cached!=null) return bytes(cached.mime,cached.data);
        tilePermits.acquire();
        try {
            EncodedImage image=null;
            String index=request.getQueryParameter("index");
            if (index!=null && !"1".equals(request.getQueryParameter("video"))) {
                Bitmap thumbnail=MediaSupport.thumbnail(this,mediaAt(Integer.parseInt(index)),TILE_SIDE);
                if (thumbnail!=null) image=encode(thumbnail,83);
            }
            if (image==null) image=decode(request,TILE_SIDE,83);
            tiles.put(key,image);
            return bytes(image.mime,image.data);
        } finally { tilePermits.release(); }
    }
    private EncodedImage decode(Uri request,int side,int quality) throws Exception {
        String index=request.getQueryParameter("index");
        ImageDecoder.Source source;
        if (index!=null) {
            Uri uri=mediaAt(Integer.parseInt(index));
            if ("1".equals(request.getQueryParameter("video"))) return encode(MediaSupport.poster(this,uri,side),84);
            String mime=getContentResolver().getType(uri);
            if (side>TILE_SIDE && ("image/gif".equals(mime) || "image/webp".equals(mime))) {
                try (InputStream in=getContentResolver().openInputStream(uri)) {
                    if(in!=null) return new EncodedImage(mime,http.bounded(in,16*1024*1024));
                } catch (IOException ignored) {}
            }
            source=ImageDecoder.createSource(getContentResolver(),uri);
        } else {
            String address=request.getQueryParameter("url");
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
        return encode(image,quality);
    }
    private static EncodedImage encode(Bitmap image,int quality) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try {
            boolean transparent=image.hasAlpha();
            image.compress(transparent?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,quality,out);
            return new EncodedImage(transparent?"image/png":"image/jpeg",out.toByteArray());
        } finally { image.recycle(); }
    }
    private static final class EncodedImage {
        final String mime;
        final byte[] data;
        EncodedImage(String mime,byte[] data) { this.mime=mime; this.data=data; }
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
