package uk.glimpse.viewer;

import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import org.json.JSONObject;
import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Every native call into the page. Calls other than Back wait while the viewer loads because the bridge does not exist
 * until then.
 */
final class Page {
    private static final String BRIDGE="window.GlimpseBridge&&GlimpseBridge.";
    private final Handler mainThread=new Handler(Looper.getMainLooper());
    // Touched on the main thread only, so held calls replay in the order they were made.
    private final Queue<Runnable> held=new ArrayDeque<>();
    private WebView web;
    private boolean ready;

    Page(WebView web) {
        this.web=web;
    }

    void loading() {
        onMainThread(()->ready=false);
    }

    void ready() {
        onMainThread(()->{
            ready=true;
            while(!held.isEmpty()) held.remove().run();
        });
    }

    void detach() {
        onMainThread(()->{
            web=null;
            held.clear();
        });
    }

    /** Points at a replacement WebView, holding calls until its viewer loads. */
    void attach(WebView replacement) {
        onMainThread(()->{
            web=replacement;
            ready=false;
        });
    }

    void collectionChanged(boolean picked) {
        call("collectionChanged("+picked+")",null);
    }

    void clipClosed(String clip) {
        call("clipClosed("+JSONObject.quote(clip)+")",null);
    }

    void setSafeArea(float top,float right,float bottom,float left) {
        call("setSafeArea("+top+","+right+","+bottom+","+left+")",null);
    }

    void move(int direction) {
        call("move("+direction+")",null);
    }

    void showTip(String text) {
        call("showTip("+JSONObject.quote(text)+")",null);
    }

    void canAcceptShare(ValueCallback<Boolean> answer) {
        call("canAcceptShare()",result->answer.onReceiveValue("true".equals(result)));
    }

    /** Dropped while the viewer loads: replayed afterwards it would land on the new page's home and end the session. */
    void handleBack() {
        String script=BRIDGE+"handleBack()";
        onMainThread(()->{
            if(ready) evaluate(script,null);
        });
    }

    private void call(String expression,ValueCallback<String> result) {
        String script=BRIDGE+expression;
        onMainThread(()->{
            if(ready) evaluate(script,result);
            else if(web!=null) held.add(()->evaluate(script,result));
        });
    }

    private void evaluate(String script,ValueCallback<String> result) {
        if(web!=null) web.evaluateJavascript(script,result);
    }

    // Main-thread calls run inline to keep their order. A call posted from another thread can run after a later inline one.
    private void onMainThread(Runnable action) {
        if(Looper.myLooper()==Looper.getMainLooper()) action.run();
        else mainThread.post(action);
    }
}
