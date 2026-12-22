package uk.picklet.viewer;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.os.ext.SdkExtensions;
import android.provider.MediaStore;
import android.util.Log;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** This WebView renders bundled assets only. No JS interface, external navigation or remote HTML. */
public final class MainActivity extends Activity {
    private static final String HOST="appassets.androidplatform.net", ROOT="https://"+HOST+"/";
    private static final String PREFERENCES="settings", AUTOPLAY="autoplay";
    private static final Set<String> PAGE_ASSETS=Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "index.html","style.css","common.js","state.js","bridge.js",
            "media.js","reader.js","grid.js","panels.js","main.js")));
    private static final int PICK_REQUEST=1;
    private static final String SAVED_SET_FILE="saved-set";
    private static final String VIEWING_STATE="viewing";
    private static final String ALLOW_SCREENSHOTS="allowScreenshots";
    private static final long STABLE_REPLACEMENT_MILLISECONDS=10000, NOT_READY=-1;
    private static final int PHOTO_PICKER_GRANT_LIMIT=5000;
    private static final int DOCUMENT_GRANT_LIMIT_BEFORE_ANDROID_11=128, DOCUMENT_GRANT_LIMIT=512;
    private final ExecutorService background=Executors.newSingleThreadExecutor();
    private MediaLibrary library;
    private ImageService images;
    private FrameLayout frame;
    private WebView web;
    private Page page;
    private ClipPlayer clips;
    private OnBackInvokedCallback backCallback;
    private int safeTop, safeRight, safeBottom, safeLeft;
    // Main thread only. Remembered so a recreated or reloaded viewer returns the child to the set, not to home.
    private boolean viewing;
    // Main thread only.
    private boolean resumed;
    private int renderersReplaced;
    // Main thread only. Panel changes are served on separate WebView threads, so they can arrive out of order.
    private int lastSystemBarsRequest;
    private long readySince=NOT_READY;
    // Guarded by this activity's monitor: requests are served on WebView threads, shares arrive on the main thread.
    private boolean shareUnreadable;

    @Override protected void onCreate(Bundle state) {
        viewing=state!=null && state.getBoolean(VIEWING_STATE);
        super.onCreate(null);
        silenceMediaLogs();
        // Store screenshots need the flag off, and only debug builds may drop it so a release can never expose the photos.
        if(!(BuildConfig.SCREENSHOT_MODE_AVAILABLE && getIntent().getBooleanExtra(ALLOW_SCREENSHOTS,false)))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R) getWindow().setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R && Build.VERSION.SDK_INT<Build.VERSION_CODES.VANILLA_ICE_CREAM)
            makeSystemBarsTransparent();
        library=new MediaLibrary(new File(getFilesDir(),SAVED_SET_FILE),new PersistedGrants(),background);
        library.open();
        images=new ImageService(this,library);
        // A recreated activity still holds its launch intent, and that share was already added the first time.
        if(state==null) receiveShare(getIntent());
        setIntent(new Intent());
        CookieManager.getInstance().setAcceptCookie(false);
        web=createWebView();
        page=new Page(web);
        frame=new FrameLayout(this);
        frame.setBackgroundColor(getColor(R.color.page_background));
        frame.addView(web);
        clips=new ClipPlayer(this,frame,library,page);
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU) {
            backCallback=this::handleBackRequest;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,backCallback);
        }
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R) frame.setOnApplyWindowInsetsListener((view,insets)->{
            Insets safe=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            safeTop=safe.top;safeRight=safe.right;safeBottom=safe.bottom;safeLeft=safe.left;
            clips.setSafeArea(safeLeft,safeTop,safeRight,safeBottom);
            publishSafeArea();
            return insets;
        });
        setContentView(frame);
        matchSystemBarIcons(!viewing);
        loadViewer(viewing);
    }

    // Android 15 and later draw the bars transparent themselves and ignore these calls.
    @SuppressWarnings("deprecation")
    private void makeSystemBarsTransparent() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
    }

    @OptIn(markerClass=UnstableApi.class)
    private static void silenceMediaLogs() {
        // Media3 error logs can include media addresses.
        androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF);
    }

    private WebView createWebView() {
        WebView created=new WebView(this);
        created.setBackgroundColor(getColor(R.color.page_background));
        created.setLongClickable(false);
        created.setOnLongClickListener(view->true);
        created.setOverScrollMode(View.OVER_SCROLL_NEVER);
        created.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        WebSettings settings=created.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccess(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSaveFormData(false);
        settings.setGeolocationEnabled(false);
        // Page console messages can include picture addresses, so they never reach the system log.
        created.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onConsoleMessage(ConsoleMessage message) { return true; }
        });
        created.setWebViewClient(new WebViewClient(){
            @Override public void onPageFinished(WebView view,String url) {
                if(view!=web) return;
                readySince=SystemClock.elapsedRealtime();
                page.ready();
                publishSafeArea();
            }
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail) {
                if(view==web) replaceWebView(detail.didCrash());
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                String address=request.getUrl().toString();
                if (request.isForMainFrame() && address.equals(ROOT+"finish")) requestExit();
                if (request.isForMainFrame() && address.startsWith(ROOT+"play?")) clips.play(request.getUrl());
                if (request.isForMainFrame() && address.equals(ROOT+"pick")) pickMedia();
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request) {
                try {
                    Uri address=request.getUrl();
                    if (!"https".equals(address.getScheme()) || !HOST.equals(address.getAuthority()) ||
                            !"GET".equals(request.getMethod())) return failure(403);
                    return serve(view,address);
                } catch (RequestParameters.BadRequest malformed) {
                    return failure(400);
                } catch (MediaLibrary.StaleReference stale) {
                    return failure(404);
                } catch (Exception unexpected) {
                    Log.w(MediaSupport.TAG,"Could not serve "+request.getUrl().getPath()+": "+unexpected.getClass().getSimpleName());
                    return failure(503);
                }
            }
        });
        return created;
    }

    /** Without this the app would be killed with its renderer, dropping the child on the parent's home screen. */
    private void replaceWebView(boolean crashed) {
        // A picture that crashes the renderer, or exhausts its memory while on screen, would do so again on resume, so a
        // replacement that fails quickly goes home. Memory kills in the background say nothing about the picture.
        boolean failureCausedByPage=crashed || resumed;
        boolean replacementFailedQuickly=failureCausedByPage && renderersReplaced>0 && (readySince==NOT_READY ||
                SystemClock.elapsedRealtime()-readySince<STABLE_REPLACEMENT_MILLISECONDS);
        if(replacementFailedQuickly) viewing=false;
        renderersReplaced++;
        Log.w(MediaSupport.TAG,"Page renderer stopped, reloading (crashed: "+crashed+", replacements: "+renderersReplaced+
                ", resuming: "+viewing+")");
        page.detach();
        clips.close();
        discard(web);
        web=createWebView();
        frame.addView(web,0);
        if(!resumed) web.onPause();
        page.attach(web);
        loadViewer(viewing);
    }

    private static void discard(WebView view) {
        ((ViewGroup)view.getParent()).removeView(view);
        view.destroy();
    }

    private void loadViewer(boolean resume) {
        Uri.Builder address=Uri.parse(ROOT+"index.html").buildUpon().appendQueryParameter("version",versionName());
        int shared=library.pendingShareCount();
        if(shared>0) address.appendQueryParameter("shared",String.valueOf(shared));
        if(resume) address.appendQueryParameter("resume","1");
        readySince=NOT_READY;
        // Each page load counts its requests from one again.
        lastSystemBarsRequest=0;
        page.loading();
        web.loadUrl(address.build().toString());
    }

    private void receiveShare(Intent intent) {
        try { accept(intent); }
        catch(Exception unreadable) {
            synchronized(this) { shareUnreadable=true; }
            library.dropShare();
        }
    }

    private static boolean photoPickerAvailable() {
        return Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU ||
                (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R &&
                        SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R)>=2);
    }

    private final class PersistedGrants implements MediaLibrary.Grants {
        @Override public Set<String> persisted() {
            Set<String> granted=new HashSet<>();
            for(UriPermission permission : getContentResolver().getPersistedUriPermissions())
                if(permission.isReadPermission()) granted.add(permission.getUri().toString());
            return granted;
        }

        @Override public boolean take(String uri) {
            try {
                getContentResolver().takePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION);
                return true;
            } catch(SecurityException notPersistable) {
                return false;
            }
        }

        @Override public void release(String uri) {
            try { getContentResolver().releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch(SecurityException alreadyReleased) {}
        }
    }

    private void pickMedia() {
        if(photoPickerAvailable()) {
            int limit=MediaStore.getPickImagesMaxLimit();
            Log.i(MediaSupport.TAG,"Photo picker allows "+limit+" items per pick");
            Intent picker=new Intent(MediaStore.ACTION_PICK_IMAGES).putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,limit);
            try { startActivityForResult(picker,PICK_REQUEST); return; }
            catch(ActivityNotFoundException unavailable) {
                Log.w(MediaSupport.TAG,"Photo picker unavailable, using the document picker");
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
            for(int item=0;item<clip.getItemCount();item++)
                if(clip.getItemAt(item).getUri()!=null) picked.add(clip.getItemAt(item).getUri());
        } else if(data.getData()!=null) picked.add(data.getData());
        if(picked.isEmpty()) return;
        // The picker kind is not remembered because process death while the picker is open would lose it.
        int grantLimit=photoPickerAvailable()?PHOTO_PICKER_GRANT_LIMIT:
                Build.VERSION.SDK_INT>=Build.VERSION_CODES.R?DOCUMENT_GRANT_LIMIT:DOCUMENT_GRANT_LIMIT_BEFORE_ANDROID_11;
        background.execute(()->{
            try {
                List<MediaLibrary.Description> descriptions=MediaSupport.describe(getContentResolver(),picked);
                int remembered=library.addPicked(addresses(picked),descriptions,grantLimit);
                Log.i(MediaSupport.TAG,"Picked "+picked.size()+" items, "+remembered+" remembered");
            } catch(Exception failure) {
                Log.w(MediaSupport.TAG,"Could not add picked items: "+failure.getClass().getSimpleName());
            }
            page.collectionChanged(true);
        });
    }

    private static List<String> addresses(Collection<Uri> uris) {
        List<String> addresses=new ArrayList<>(uris.size());
        for(Uri uri : uris) addresses.add(uri.toString());
        return addresses;
    }

    private static List<Uri> parsed(List<String> addresses) {
        List<Uri> uris=new ArrayList<>(addresses.size());
        for(String address : addresses) uris.add(Uri.parse(address));
        return uris;
    }

    private String collectionJson(int shared) throws JSONException {
        MediaLibrary.Snapshot snapshot=library.snapshot();
        JSONArray media=new JSONArray();
        for(int position=0;position<snapshot.entries.size();position++) {
            SavedSet.Entry entry=snapshot.entries.get(position);
            media.put(new JSONObject().put("local",position).put("name",entry.name).put("mime",entry.mime));
        }
        return new JSONObject().put("media",media).put("position",snapshot.position)
                .put("visitOnly",snapshot.visitOnly).put("shared",shared)
                .put("generation",snapshot.generation).put("lost",snapshot.lost).toString();
    }

    /** Photos draw behind the system bars, so the page needs the obscured edges to keep controls reachable. */
    private void publishSafeArea() {
        float density=getResources().getDisplayMetrics().density;
        page.setSafeArea(safeTop/density,safeRight/density,safeBottom/density,safeLeft/density);
    }

    private void showSystemBars(boolean visible) {
        matchSystemBarIcons(visible);
        if (Build.VERSION.SDK_INT<Build.VERSION_CODES.R) return;
        WindowInsetsController controller=getWindow().getInsetsController();
        if(controller==null) return;
        if(visible) controller.show(WindowInsets.Type.systemBars());
        else {
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsets.Type.systemBars());
        }
    }

    /** The parent's screens are cream and need dark bar icons. The viewer is dark and keeps light ones. */
    private void matchSystemBarIcons(boolean lightScreen) {
        if (Build.VERSION.SDK_INT>=Build.VERSION_CODES.R) {
            WindowInsetsController controller=getWindow().getInsetsController();
            int lightBars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(controller!=null) controller.setSystemBarsAppearance(lightScreen?lightBars:0,lightBars);
        }
        // Android 11 lets the theme's light bar flags override the controller, so both must agree.
        if (Build.VERSION.SDK_INT<=Build.VERSION_CODES.R) matchLegacySystemBarIcons(lightScreen);
    }

    @SuppressWarnings("deprecation")
    private void matchLegacySystemBarIcons(boolean lightScreen) {
        View decor=getWindow().getDecorView();
        int lightBars=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags=decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(lightScreen?flags | lightBars:flags & ~lightBars);
        // Before Android 11 the viewer does not draw behind the bars, so they stay opaque and follow the screen's colour.
        if (Build.VERSION.SDK_INT<Build.VERSION_CODES.R) {
            int background=lightScreen?getColor(R.color.page_background):Color.BLACK;
            getWindow().setStatusBarColor(background);
            getWindow().setNavigationBarColor(background);
        }
    }

    private SharedPreferences preferences() {
        return getSharedPreferences(PREFERENCES,MODE_PRIVATE);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(),0).versionName;
        } catch (PackageManager.NameNotFoundException missing) {
            return "?";
        }
    }

    // Do not let a new share change the set from under a child. Otherwise a share adds to the set.
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!Intent.ACTION_SEND.equals(intent.getAction()) &&
                !Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) return;
        page.canAcceptShare(allowed->{
            if (web==null) return;
            if (!allowed) {
                Toast.makeText(this,"End this session before sharing another set.",Toast.LENGTH_SHORT).show();
                return;
            }
            receiveShare(intent);
            page.collectionChanged(false);
        });
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        if(web!=null) web.onResume();
    }
    @Override protected void onPause() {
        resumed=false;
        if(web!=null) web.onPause();
        clips.close();
        library.flush();
        super.onPause();
    }
    // Kept for Android 9 to 12. Android 13 and later deliver Back to the registered callback and never call this.
    @SuppressWarnings({"deprecation","GestureBackNavigation"})
    @Override public void onBackPressed() {
        handleBackRequest();
    }
    private void handleBackRequest() {
        if(clips.isOpen()) {clips.close();return;}
        page.handleBack();
    }
    private void requestExit(){
        if (isFinishing()) return;
        if (getSystemService(ActivityManager.class).getLockTaskModeState()!=ActivityManager.LOCK_TASK_MODE_NONE) {
            Toast.makeText(this,"Unpin Picklet before ending the session.",Toast.LENGTH_SHORT).show();
            return;
        }
        finishAndRemoveTask();
    }
    @Override protected void onDestroy() {
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU) getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        clips.close();
        images.evictAll();
        background.shutdown();
        page.detach();
        if(web!=null) {
            web.stopLoading();
            web.clearHistory();
            web.clearCache(true);
            discard(web);
            web=null;
        }
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(VIEWING_STATE,viewing);
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_RUNNING_LOW) images.evictAll();
    }
    private void accept(Intent intent) throws Exception {
        String action=intent.getAction(), type=intent.getType();
        boolean multiple=Intent.ACTION_SEND_MULTIPLE.equals(action);
        if (!multiple && !Intent.ACTION_SEND.equals(action)) return;
        if (type==null || (!type.startsWith("image/") && !type.startsWith("video/") && !multiple)) throw new IOException();
        LinkedHashSet<Uri> selected=new LinkedHashSet<>();
        if (multiple) {
            ArrayList<Uri> uris=intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris!=null) selected.addAll(uris);
        } else {
            Uri uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri!=null) selected.add(uri);
        }
        if (selected.isEmpty() && intent.getClipData()!=null) {
            ClipData clip=intent.getClipData();
            for(int item=0;item<clip.getItemCount();item++) selected.add(clip.getItemAt(item).getUri());
        }
        if(selected.isEmpty() || selected.size()>20000) throw new IOException();
        for(Uri uri : selected)
            if (uri==null || !"content".equals(uri.getScheme()) || uri.getAuthority()==null) throw new IOException();
        library.holdShare(addresses(selected));
    }

    private WebResourceResponse serve(WebView source,Uri request) throws Exception {
        String path=request.getPath();
        if(path==null) return failure(404);
        switch(path) {
            case "/init": return launchState();
            case "/position": return rememberPosition(request);
            case "/clear": return clearSet();
            case "/discard": return discardLastBatch();
            case "/stop": return stopClip(request);
            case "/system-bars": return systemBars(source,request);
            case "/preferences": return autoplayPreference(request);
            case "/motion": return motion(request);
            case "/image": return image(request);
            default: return pageAsset(path);
        }
    }

    private WebResourceResponse pageAsset(String path) throws IOException {
        String asset=path.startsWith("/")?path.substring(1):"";
        if(!PAGE_ASSETS.contains(asset)) return failure(404);
        String mime=asset.endsWith(".js")?"application/javascript":asset.endsWith(".css")?"text/css":"text/html";
        return response(mime,200,getAssets().open(asset));
    }

    private WebResourceResponse launchState() throws Exception {
        boolean unreadable;
        synchronized(this) {
            unreadable=shareUnreadable;
            shareUnreadable=false;
        }
        List<String> shared=library.takeShare();
        if(unreadable) return json("{\"error\":true}");
        if(!shared.isEmpty()) library.addShared(shared,MediaSupport.describe(getContentResolver(),parsed(shared)));
        return json(collectionJson(shared.size()));
    }

    private WebResourceResponse rememberPosition(Uri request) throws RequestParameters.BadRequest {
        library.rememberPosition(RequestParameters.integerParameter(request,"index"));
        return empty();
    }

    private WebResourceResponse clearSet() {
        library.clear();
        images.evictAll();
        return empty();
    }

    private WebResourceResponse discardLastBatch() {
        library.discardLastBatch();
        images.evictAll();
        return empty();
    }

    private WebResourceResponse stopClip(Uri request) {
        String clip=request.getQueryParameter("clip");
        runOnUiThread(()->clips.stop(clip));
        return empty();
    }

    private WebResourceResponse systemBars(WebView source,Uri request) throws RequestParameters.BadRequest {
        boolean visible=!"0".equals(request.getQueryParameter("visible"));
        int sequence=RequestParameters.integerParameter(request,"sequence");
        runOnUiThread(()->{
            if(source!=web || sequence<=lastSystemBarsRequest) return;
            lastSystemBarsRequest=sequence;
            viewing=!visible;
            showSystemBars(visible);
        });
        return empty();
    }

    private WebResourceResponse autoplayPreference(Uri request) throws JSONException {
        String autoplay=request.getQueryParameter(AUTOPLAY);
        if(autoplay!=null) preferences().edit().putBoolean(AUTOPLAY,"1".equals(autoplay)).apply();
        return json(new JSONObject().put(AUTOPLAY,preferences().getBoolean(AUTOPLAY,true)).toString());
    }

    private WebResourceResponse motion(Uri request) throws Exception {
        boolean motion=MediaSupport.motion(getContentResolver(),RequestParameters.localMedia(library,request));
        return bytes("text/plain",new byte[]{(byte)(motion?'1':'0')});
    }

    private WebResourceResponse image(Uri request) throws Exception {
        ImageService.EncodedImage image=images.image(request);
        return bytes(image.mime,image.data);
    }

    private WebResourceResponse json(String json) {
        return bytes("application/json",json.getBytes(StandardCharsets.UTF_8));
    }
    private WebResourceResponse empty() {
        return bytes("text/plain",new byte[0]);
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
