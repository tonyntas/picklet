package uk.glimpse.viewer;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.util.LruCache;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.Semaphore;

/** Decodes pictures for the page. Decoded pictures are kept in memory only, never in storage. */
final class ImageService {
    private static final String TILE="tile", DETAIL="detail";
    private static final int PICTURE_SIDE=1920, DETAIL_SIDE=4096;
    private static final int TILE_QUALITY=83, POSTER_QUALITY=84, PICTURE_QUALITY=91, DETAIL_QUALITY=96;
    private static final int TILE_CACHE_BYTES=32*1024*1024;
    private static final int ANIMATED_PICTURE_BYTES=16*1024*1024, ANIMATED_PICTURE_SIDE=4096;
    private static final long DECODED_PIXELS=12000000L;
    private final Context context;
    private final MediaLibrary library;
    private final PhotosHttp http;
    private final Semaphore picturePermits=new Semaphore(2);
    // Tiles get their own permits so a screen of thumbnails never queues behind full-size decodes.
    private final Semaphore tilePermits=new Semaphore(4);
    // Memory only, so revisiting the grid is instant without writing pictures to storage.
    private final LruCache<String,EncodedImage> tiles=new LruCache<>(TILE_CACHE_BYTES){
        @Override protected int sizeOf(String key,EncodedImage image) { return image.data.length; }
    };

    static final class EncodedImage {
        final String mime;
        final byte[] data;
        EncodedImage(String mime,byte[] data) { this.mime=mime; this.data=data; }
    }

    ImageService(Context context,MediaLibrary library,PhotosHttp http) {
        this.context=context;
        this.library=library;
        this.http=http;
    }

    EncodedImage image(Uri request) throws Exception {
        String size=request.getQueryParameter("size");
        if(TILE.equals(size)) return tile(request);
        boolean detail=DETAIL.equals(size);
        picturePermits.acquire();
        try {
            return decode(request,detail?DETAIL_SIDE:PICTURE_SIDE,detail?DETAIL_QUALITY:PICTURE_QUALITY);
        } finally { picturePermits.release(); }
    }

    void evictAll() {
        tiles.evictAll();
    }

    /** The gallery provider usually has a ready-made thumbnail, which is far faster than decoding the original. */
    private EncodedImage tile(Uri request) throws Exception {
        String key=request.getEncodedQuery();
        EncodedImage cached=tiles.get(key);
        if(cached!=null) return cached;
        tilePermits.acquire();
        try {
            EncodedImage image=null;
            if(request.getQueryParameter("index")!=null && !"1".equals(request.getQueryParameter("video"))) {
                Bitmap thumbnail=MediaSupport.thumbnail(context,RequestParameters.localMedia(library,request),MediaSupport.TILE_SIDE);
                if(thumbnail!=null) image=encode(thumbnail,TILE_QUALITY);
            }
            if(image==null) image=decode(request,MediaSupport.TILE_SIDE,TILE_QUALITY);
            tiles.put(key,image);
            return image;
        } finally { tilePermits.release(); }
    }

    private EncodedImage decode(Uri request,int side,int quality) throws Exception {
        ImageDecoder.Source source;
        if(request.getQueryParameter("index")!=null) {
            Uri file=RequestParameters.localMedia(library,request);
            if("1".equals(request.getQueryParameter("video"))) return encode(MediaSupport.poster(context,file,side),POSTER_QUALITY);
            ContentResolver resolver=context.getContentResolver();
            String mime=resolver.getType(file);
            if(side>MediaSupport.TILE_SIDE && ("image/gif".equals(mime) || "image/webp".equals(mime)) &&
                    animationFits(resolver,file)) {
                try(InputStream stream=resolver.openInputStream(file)) {
                    if(stream!=null) return new EncodedImage(mime,http.bounded(stream,ANIMATED_PICTURE_BYTES));
                } catch(IOException unreadable) {}
            }
            source=ImageDecoder.createSource(resolver,file);
        } else {
            String address=request.getQueryParameter("url");
            PhotosHttp.check(address,true);
            String resized=address+"=w"+side+"-h"+side;
            byte[] data=http.read(resized,null,null,true);
            source=ImageDecoder.createSource(ByteBuffer.wrap(data));
        }
        Bitmap image=ImageDecoder.decodeBitmap(source,(decoder,information,decodedSource)->{
            int width=information.getSize().getWidth(), height=information.getSize().getHeight();
            float ratio=Math.min(1f,(float)side/Math.max(width,height));
            long pixels=Math.min(DECODED_PIXELS,Runtime.getRuntime().maxMemory()/32);
            ratio=Math.min(ratio,(float)Math.sqrt(pixels/((double)width*height)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetSize(Math.max(1,Math.round(width*ratio)),Math.max(1,Math.round(height*ratio)));
        });
        return encode(image,quality);
    }

    /** The page decodes animations at full size, so a huge one would exhaust the renderer's memory. */
    private static boolean animationFits(ContentResolver resolver,Uri file) {
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        try(InputStream stream=resolver.openInputStream(file)) {
            if(stream==null) return false;
            BitmapFactory.decodeStream(stream,null,bounds);
        } catch(IOException unreadable) {
            return false;
        }
        return bounds.outWidth>0 && bounds.outHeight>0 &&
                bounds.outWidth<=ANIMATED_PICTURE_SIDE && bounds.outHeight<=ANIMATED_PICTURE_SIDE;
    }

    private static EncodedImage encode(Bitmap image,int quality) {
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        try {
            boolean transparent=image.hasAlpha();
            image.compress(transparent?Bitmap.CompressFormat.PNG:Bitmap.CompressFormat.JPEG,quality,output);
            return new EncodedImage(transparent?"image/png":"image/jpeg",output.toByteArray());
        } finally { image.recycle(); }
    }
}
