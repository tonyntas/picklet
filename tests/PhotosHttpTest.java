package uk.glimpse.viewer;
import java.io.*;
public final class PhotosHttpTest {
    public static void main(String[] args) throws Exception {
        PhotosHttp.check("https://photos.app.goo.gl/abc-xyz",false);
        PhotosHttp.check("https://photos.google.com/share/Fake123?key=test",false);
        PhotosHttp.check("https://lh3.googleusercontent.com/pw/abc=w320-h320",true);
        for (String value : new String[]{
                "https://photos.app.goo.gl.evil.test/abc","http://photos.google.com/share/abc",
                "file:///photo","https://photos.google.com@evil.test/share/abc",
                "https://photos.google.com/share/abc/../def","https://photos.google.com/album/private",
                "https://lh3.googleusercontent.com.fake.test/pw/abc","https://photos.google.com:9999/share/album"}) {
            for (boolean image:new boolean[]{true,false}) {
                try {PhotosHttp.check(value,image);throw new AssertionError();}
                catch(PhotosHttp.Refused expected) {}
            }
        }
        PhotosHttp http=new PhotosHttp();
        byte[] bytes=new byte[4096];
        if(http.bounded(new ByteArrayInputStream(bytes),4096).length!=4096)throw new AssertionError();
        try {http.bounded(new ByteArrayInputStream(bytes),4095);throw new AssertionError();}
        catch(IOException expected){}
        http.close();
        try {http.bounded(new ByteArrayInputStream(bytes),5000);throw new AssertionError();}
        catch(IOException expected){}
        System.out.println("PASS: album, redirect and image origin checks, byte limits and cancellation");
    }
}
