package uk.glimpse.viewer;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.util.Log;
import android.util.Size;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

final class MediaSupport {
    private static final String TAG="Glimpse";
    private static final int TILE_SIDE=360;
    // Each shared item costs two provider round trips, so large shares are described in parallel.
    private static final int DESCRIBE_THREADS=8;

    static String describe(ContentResolver resolver,List<Uri> files)
            throws JSONException, InterruptedException, ExecutionException {
        long started=System.nanoTime();
        ExecutorService pool=Executors.newFixedThreadPool(DESCRIBE_THREADS);
        try {
            List<Future<JSONObject>> pending=new ArrayList<>(files.size());
            for(int i=0;i<files.size();i++) {
                int index=i;
                pending.add(pool.submit(()->describe(resolver,files.get(index),index)));
            }
            JSONArray list=new JSONArray();
            for(Future<JSONObject> entry : pending) {
                JSONObject description=entry.get();
                if(description!=null) list.put(description);
            }
            Log.i(TAG,"Described "+files.size()+" shared items in "+
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started)+" ms");
            return new JSONObject().put("media",list).toString();
        } finally {
            pool.shutdownNow();
        }
    }

    private static JSONObject describe(ContentResolver resolver,Uri uri,int index) throws JSONException {
        String mime=null,name="";
        try {mime=resolver.getType(uri);} catch(RuntimeException ignored){}
        try(Cursor cursor=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null && cursor.moveToFirst()) name=cursor.getString(0);
        }catch(RuntimeException ignored){}
        if(name==null || name.length()>512) name="";
        if(mime!=null && !mime.startsWith("video/") && !mime.startsWith("image/") &&
            !mime.equals("application/octet-stream")) return null;
        return new JSONObject().put("local",index).put("name",name).put("mime",mime==null?"":mime);
    }

    static boolean motion(ContentResolver resolver,Uri file) throws IOException {
        byte[] buf=new byte[128*1024];
        int n=0;
        try(InputStream in=resolver.openInputStream(file)){
            if(in==null)return false;
            while(n<buf.length) {
                int read=in.read(buf,n,buf.length-n);
                if(read<=0)break;
                n+=read;
            }
        }
        String xmp=new String(buf,0,n,StandardCharsets.ISO_8859_1);
        return xmp.contains(":MotionPhoto=\"1\"") || xmp.contains(":MicroVideo=\"1\"") ||
            xmp.contains(":Semantic=\"MotionPhoto\"") || xmp.contains(":MicroVideoOffset=\"");
    }

    /** Tiles prefer the provider's ready-made thumbnail because decoding a 4K frame per tile is slow. */
    static Bitmap poster(Context context,Uri file,int side) throws IOException {
        if(side<=TILE_SIDE) {
            Bitmap thumbnail=providerThumbnail(context,file,side);
            return thumbnail!=null?thumbnail:frame(context,file,side);
        }
        try {
            return frame(context,file,side);
        } catch(IOException|RuntimeException frameFailure) {
            Log.w(TAG,"Video frame unavailable, trying provider thumbnail: "+frameFailure.getClass().getSimpleName());
            Bitmap thumbnail=providerThumbnail(context,file,side);
            if(thumbnail==null) throw new IOException("No poster available",frameFailure);
            return thumbnail;
        }
    }

    private static Bitmap providerThumbnail(Context context,Uri file,int side) {
        if(Build.VERSION.SDK_INT<Build.VERSION_CODES.Q) return null;
        try {
            return context.getContentResolver().loadThumbnail(file,new Size(side,side),null);
        } catch(IOException|RuntimeException e) {
            Log.w(TAG,"Provider thumbnail unavailable: "+e.getClass().getSimpleName());
            return null;
        }
    }

    private static Bitmap frame(Context context,Uri file,int side) throws IOException {
        MediaMetadataRetriever reader=new MediaMetadataRetriever();
        try {
            reader.setDataSource(context,file);
            int width=dimension(reader,MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            int height=dimension(reader,MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            Bitmap poster;
            if(width>0 && height>0) {
                double factor=Math.min(1d,(double)side/Math.max(width,height));
                poster=reader.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        Math.max(1,(int)(width*factor)),Math.max(1,(int)(height*factor)));
            } else {
                poster=scaled(reader.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC),side);
            }
            if(poster==null) throw new IOException("Video frame could not be decoded");
            return poster;
        } finally {
            reader.release();
        }
    }

    private static int dimension(MediaMetadataRetriever reader,int key) {
        String value=reader.extractMetadata(key);
        try {
            return value==null?0:Integer.parseInt(value);
        } catch(NumberFormatException e) {
            return 0;
        }
    }

    private static Bitmap scaled(Bitmap frame,int side) {
        if(frame==null) return null;
        double factor=(double)side/Math.max(frame.getWidth(),frame.getHeight());
        if(factor>=1) return frame;
        Bitmap result=Bitmap.createScaledBitmap(frame,Math.max(1,(int)(frame.getWidth()*factor)),
                Math.max(1,(int)(frame.getHeight()*factor)),true);
        if(result!=frame) frame.recycle();
        return result;
    }
}
