package uk.glimpse.viewer;

import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

/** Session-local, cookie-free transport. No browser, account tokens or third-party proxy. */
public final class PhotosHttp {
    static final String RPC = "https://photos.google.com/u/0/_/PhotosUi/data/batchexecute";
    static final Pattern SHORT = Pattern.compile("https://photos\\.app\\.goo\\.gl/[\\w-]+/?(?:\\?[^#\\s\\\\]*)?");
    static final Pattern LONG = Pattern.compile("https://photos\\.google\\.com/(?:u/\\d+/)?share/[\\w-]+/?(?:\\?[^#\\s\\\\]*)?");
    static final Pattern MEDIA = Pattern.compile("https://lh\\d+\\.googleusercontent\\.com/[^?#\\s\\\\]+");
    static final Pattern MORE = Pattern.compile(Pattern.quote(RPC) + "\\?rpcids=snAcKc&source-path=%2Fshare%2F[\\w-]+");
    static final Pattern REF = Pattern.compile("https://photos\\.google\\.com/share/[\\w-]+\\?key=[\\w-]+");
    private final Semaphore metadata = new Semaphore(1);
    private volatile boolean closed;

    public static class Refused extends IOException {}
    public void close() { closed=true; }
    static void check(String url, boolean image) throws IOException {
        if (url == null || url.length()>6000 || !(image ? MEDIA.matcher(url).matches()
                : LONG.matcher(url).matches() || SHORT.matcher(url).matches())) throw new Refused();
        try {
            URI u = new URI(url);
            if (u.getHost()==null || u.getUserInfo()!=null || u.getPort()!=-1 ||
                    !u.normalize().equals(u)) throw new Refused();
        } catch (URISyntaxException e) { throw new Refused(); }
    }
    public byte[] read(String url, String body, String referer, boolean image) throws IOException, InterruptedException {
        if (!image) metadata.acquire();
        try {
            if (body!=null) {
                if (image || !MORE.matcher(url).matches() || referer==null || !REF.matcher(referer).matches()
                        || body.length()>48000 || !body.startsWith("f.req=")) throw new Refused();
            } else check(url,image);
            for (int step=0; step<=5 && !closed; step++) {
                HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
                try {
                    c.setConnectTimeout(12000);
                    c.setReadTimeout(18000);
                    c.setUseCaches(false);
                    c.setInstanceFollowRedirects(false);
                    c.setRequestProperty("Cache-Control","no-store");
                    c.setRequestProperty("Accept-Language","en-GB,en;q=0.9");
                    c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36");
                    if (body!=null) {
                        c.setDoOutput(true);
                        c.setRequestMethod("POST");
                        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded;charset=UTF-8");
                        c.setRequestProperty("Origin","https://photos.google.com");
                        c.setRequestProperty("Referer",referer);
                        try (OutputStream out=c.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
                    }
                    int code=c.getResponseCode();
                    if (body==null && code>=300 && code<400 && c.getHeaderField("Location")!=null) {
                        url=new URL(c.getURL(),c.getHeaderField("Location")).toString();
                        check(url,image);
                        continue;
                    }
                    if (code==401 || code==403 || code==404 || code==410) throw new Refused();
                    if (code!=200) throw new IOException();
                    if (image && (c.getContentType()==null || !c.getContentType().startsWith("image/"))) throw new Refused();
                    try (InputStream in=c.getInputStream()) {
                        return bounded(in, image ? 8*1024*1024 : 12*1024*1024);
                    }
                } finally { c.disconnect(); }
            }
            throw new IOException();
        } finally { if (!image) metadata.release(); }
    }
    byte[] bounded(InputStream in,int limit) throws IOException {
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        byte[] block=new byte[16384];
        int n;
        while ((n=in.read(block))!=-1) {
            if (closed || buf.size()+n>limit) throw new IOException();
            buf.write(block,0,n);
        }
        return buf.toByteArray();
    }
}
