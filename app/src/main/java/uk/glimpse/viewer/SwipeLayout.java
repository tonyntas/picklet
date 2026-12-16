package uk.glimpse.viewer;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/** Reports horizontal swipes while still letting the children, such as player controls, receive every touch. */
final class SwipeLayout extends FrameLayout {
    interface Listener { void onSwipe(int direction); }

    private static final int MINIMUM_DISTANCE_DP=60;
    private static final int MINIMUM_VELOCITY_DP=300;
    private final GestureDetector detector;
    private final int[] excludedOrigin=new int[2];
    private View excluded;
    private boolean startedInExcludedArea;

    SwipeLayout(Context context,Listener listener) {
        super(context);
        float density=context.getResources().getDisplayMetrics().density;
        float minimumDistance=MINIMUM_DISTANCE_DP*density, minimumVelocity=MINIMUM_VELOCITY_DP*density;
        detector=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent event) {
                startedInExcludedArea=excluded!=null && excluded.isShown() && onExcludedView(event);
                return false;
            }
            @Override public boolean onFling(MotionEvent start,MotionEvent end,float velocityX,float velocityY) {
                if(start==null || startedInExcludedArea) return false;
                float distanceX=end.getX()-start.getX(), distanceY=end.getY()-start.getY();
                if(Math.abs(distanceX)<minimumDistance || Math.abs(distanceX)<Math.abs(distanceY)*1.5f ||
                        Math.abs(velocityX)<minimumVelocity) return false;
                listener.onSwipe(distanceX<0?1:-1);
                return true;
            }
        });
    }

    /** Swipes that start on this view, such as the seek bar, are left alone. */
    void excludeFromSwipes(View view) {
        excluded=view;
    }

    /** Raw touch positions are screen coordinates, so the window-relative global visible rectangle misses in split screen. */
    private boolean onExcludedView(MotionEvent event) {
        excluded.getLocationOnScreen(excludedOrigin);
        float x=event.getRawX()-excludedOrigin[0], y=event.getRawY()-excludedOrigin[1];
        return x>=0 && y>=0 && x<excluded.getWidth() && y<excluded.getHeight();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        detector.onTouchEvent(event);
        return super.dispatchTouchEvent(event);
    }
}
