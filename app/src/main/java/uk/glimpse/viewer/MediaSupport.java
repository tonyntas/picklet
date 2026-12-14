package uk.glimpse.viewer;

import android.content.ContentResolver;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class MediaSupport {
    static String describe(ContentResolver resolver,List<Uri> files) throws JSONException {
        JSONArray list=new JSONArray();
        for(int i=0;i<files.size();i++) {
            Uri uri=files.get(i);
            String mime=null,name="";
            try {mime=resolver.getType(uri);} catch(RuntimeException ignored){}
            try(Cursor cursor=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(cursor!=null && cursor.moveToFirst()) name=cursor.getString(0);
            }catch(RuntimeException ignored){}
            if(name==null || name.length()>512) name="";
            if(mime!=null && !mime.startsWith("video/") && !mime.startsWith("image/") &&
                !mime.equals("application/octet-stream")) continue;
            list.put(new JSONObject().put("local",i).put("name",name).put("mime",mime==null?"":mime));
        }
        return new JSONObject().put("media",list).toString();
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
    static Bitmap poster(android.content.Context context,Uri file,int side) throws IOException {
        MediaMetadataRetriever reader=new MediaMetadataRetriever();
        try {
            reader.setDataSource(context,file);
            int w=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            double factor=Math.min(1d,(double)side/Math.max(w,h));
            Bitmap poster=reader.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    Math.max(1,(int)(w*factor)),Math.max(1,(int)(h*factor)));
            if(poster==null) throw new IOException();
            return poster;
        } finally {reader.release();}
    }
}
