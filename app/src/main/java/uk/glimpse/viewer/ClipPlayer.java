package uk.glimpse.viewer;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.R;

/** Plays clips in an overlay above the page. Main thread only. */
final class ClipPlayer {
    private static final String NO_CLIP="";
    private static final String UNPLAYABLE="This clip cannot be played on this device";
    private final Activity activity;
    private final ViewGroup host;
    private final MediaLibrary library;
    private final Page page;
    private ExoPlayer player;
    private FrameLayout overlay;
    private String currentClip=NO_CLIP;
    private int safeLeft, safeTop, safeRight, safeBottom;

    ClipPlayer(Activity activity,ViewGroup host,MediaLibrary library,Page page) {
        this.activity=activity;
        this.host=host;
        this.library=library;
        this.page=page;
    }

    /** Motion clips sit over the still without controls so swipes still reach the viewer underneath. */
    void play(Uri request) {
        close();
        try {
            Uri media=media(request);
            boolean motion="motion".equals(request.getQueryParameter("mode"));
            String clip=request.getQueryParameter("clip");
            currentClip=clip==null?NO_CLIP:clip;
            PlayerView controls=controls(motion);
            overlay=motion?motionOverlay(controls):clipOverlay(controls);
            host.addView(overlay);
            player=new ExoPlayer.Builder(activity).build();
            controls.setPlayer(player);
            player.addListener(new Player.Listener(){
                @Override public void onPlayerError(PlaybackException error) { unavailable(); }
                @Override public void onPlaybackStateChanged(int state) {
                    if(state==Player.STATE_ENDED) close();
                }
            });
            player.setMediaItem(MediaItem.fromUri(media));
            player.prepare();
            player.play();
        } catch(Exception unplayable) {
            Log.w(MediaSupport.TAG,"Could not play clip: "+unplayable.getClass().getSimpleName());
            unavailable();
        }
    }

    void stop(String clip) {
        if(clip==null || clip.equals(currentClip)) close();
    }

    void close() {
        if(overlay!=null) {
            host.removeView(overlay);
            overlay=null;
        }
        if(player!=null) {
            player.release();
            player=null;
        }
        if(!currentClip.isEmpty()) {
            String closed=currentClip;
            currentClip=NO_CLIP;
            page.clipClosed(closed);
        }
    }

    boolean isOpen() {
        return player!=null;
    }

    void setSafeArea(int left,int top,int right,int bottom) {
        safeLeft=left;
        safeTop=top;
        safeRight=right;
        safeBottom=bottom;
        if(overlay!=null && overlay.isClickable()) overlay.setPadding(left,top,right,bottom);
    }

    private Uri media(Uri request) throws Exception {
        if(request.getQueryParameter("index")!=null) return RequestParameters.localMedia(library,request);
        String address=request.getQueryParameter("url");
        PhotosHttp.check(address,true);
        return Uri.parse(address+"=dv");
    }

    @OptIn(markerClass=UnstableApi.class)
    private PlayerView controls(boolean motion) {
        PlayerView controls=new PlayerView(activity);
        controls.setShowNextButton(false);
        controls.setShowPreviousButton(false);
        if(motion) {
            controls.setUseController(false);
            controls.setShutterBackgroundColor(Color.TRANSPARENT);
            controls.setClickable(false);
        }
        return controls;
    }

    private FrameLayout motionOverlay(PlayerView controls) {
        FrameLayout motion=new FrameLayout(activity);
        motion.addView(controls);
        return motion;
    }

    private FrameLayout clipOverlay(PlayerView controls) {
        SwipeLayout swipes=new SwipeLayout(activity,this::moveFromClip);
        swipes.setBackgroundColor(Color.BLACK);
        swipes.setClickable(true);
        swipes.addView(controls);
        Button done=new Button(activity);
        done.setText("Done");
        done.setOnClickListener(view->close());
        swipes.addView(done,new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.TOP|Gravity.END));
        swipes.setPadding(safeLeft,safeTop,safeRight,safeBottom);
        swipes.excludeFromSwipes(controls.findViewById(R.id.exo_progress));
        return swipes;
    }

    /** Deferred because removing the overlay inside its own touch dispatch is unsafe. */
    private void moveFromClip(int direction) {
        FrameLayout swiped=overlay;
        host.post(()->{
            if(overlay!=swiped) return;
            close();
            page.move(direction);
        });
    }

    private void unavailable() {
        close();
        page.showTip(UNPLAYABLE);
    }
}
