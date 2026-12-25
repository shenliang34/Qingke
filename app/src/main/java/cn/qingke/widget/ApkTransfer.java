package cn.qingke.widget;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/** Reuse only byte-identical artwork. The finished APK still goes through Android signature checks. */
final class ApkTransfer {
    static HttpURLConnection open(URL url, String range) throws IOException {
        // Only the mutable Latest redirect needs a fresh URL. Never rewrite a signed asset URL.
        boolean latest = "github.com".equals(url.getHost()) && url.getQuery() == null
                && url.getPath().contains("/releases/latest/download/");
        if (latest) url = new URL(url, url.getPath() + "?check=" + UUID.randomUUID());
        for (int i = 0; i < 6; i++) {
            String host = url.getHost();
            if (!"https".equals(url.getProtocol()) || !(host.equals("github.com")
                    || host.endsWith(".githubusercontent.com") || host.endsWith(".github.com")))
                throw new IOException("Unexpected asset host");
            HttpURLConnection conn = (HttpURLConnection)url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            conn.setUseCaches(false);
            if (latest && i == 0) conn.setRequestProperty("Cache-Control","no-cache");
            conn.setRequestProperty("Accept-Encoding","identity");
            conn.setRequestProperty("User-Agent","Qingke Android");
            if (range != null) conn.setRequestProperty("Range","bytes=" + range);
            try {
                int status = conn.getResponseCode();
                if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308)
                    return conn;
                String location = conn.getHeaderField("Location");
                if (location == null) throw new IOException("Missing redirect");
                url = new URL(url,location);
            } catch (IOException e) { conn.disconnect(); throw e; }
            conn.disconnect();
        }
        throw new IOException("Too many redirects");
    }

    static String sha256(File file, long offset, long length) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
        try (RandomAccessFile in = new RandomAccessFile(file,"r")) {
            in.seek(offset);
            byte[] buf = new byte[65536];
            while (length > 0) {
                int n = (int)Math.min(buf.length,length);
                in.readFully(buf,0,n);
                digest.update(buf,0,n);
                length -= n;
            }
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest.digest())
            hex.append(Character.forDigit((b & 255) >>> 4,16)).append(Character.forDigit(b & 15,16));
        return hex.toString();
    }

    // Explicit start and end offsets work on GitHub's asset storage, including for the last range.
    private static URL part(URL url, OutputStream out, long start, long end, long size) throws IOException {
        String range = start + "-" + (end - 1);
        HttpURLConnection conn = open(url,range);
        try {
            if (conn.getResponseCode() != 206
                    || !("bytes " + range + "/" + size).equals(conn.getHeaderField("Content-Range")))
                throw new IOException("Unexpected response to range request");
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[32768];
                while (start < end) {
                    int n = in.read(buf,0,(int)Math.min(end-start,buf.length));
                    if (n < 0) throw new EOFException();
                    out.write(buf,0,n);
                    start += n;
                }
            }
            return conn.getURL();
        } finally { conn.disconnect(); }
    }

    static void rebuild(URL url, File target, File installed, long source, long size, String hash,
                        long offset, long length, String artHash) throws IOException {
        if (source < 0 || offset <= 0 || offset >= size || length <= 0 || length >= size - offset
                || length > installed.length() - source || !sha256(installed,source,length).equals(artHash))
            throw new IOException("Artwork unavailable or changed");
        try (OutputStream out = new FileOutputStream(target);
             RandomAccessFile in = new RandomAccessFile(installed,"r")) {
            URL asset = part(url,out,0,offset,size);
            in.seek(source);
            byte[] buf = new byte[65536];
            for (long remaining = length; remaining > 0;) {
                int n = (int)Math.min(buf.length,remaining);
                in.readFully(buf,0,n);
                out.write(buf,0,n);
                remaining -= n;
            }
            part(asset,out,offset+length,size,size);
        }
        if (target.length() != size || !sha256(target,0,size).equals(hash))
            throw new IOException("Reconstructed APK differs from release");
    }
}
