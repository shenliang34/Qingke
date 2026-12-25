package cn.qingke.widget;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.content.res.AssetFileDescriptor;
import org.json.JSONObject;
import org.json.JSONException;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only a signed, newer, single APK for this app may reach PackageInstaller. */
final class UpdatePackage {
    private static final Pattern REPO = Pattern.compile(
            "(?i)^(?:https://github\\.com/)?([a-z0-9][a-z0-9-]{0,38})/([a-z0-9._-]{1,100})(?:/releases(?:/latest)?)?/?$");
    private static final int SIGNERS = Build.VERSION.SDK_INT >= 28
            ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    private static final int LIMIT = 64 * 1024 * 1024;

    static final class Notice extends Exception {
        Notice(String message) { super(message); }
    }
    interface Progress { void show(String message); }

    static String repository(String input) {
        Matcher m = REPO.matcher(input.trim());
        if (!m.matches()) return null;
        String name = m.group(2).replaceFirst("(?i)\\.git$", "");
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return null;
        return m.group(1) + "/" + name;
    }

    static PackageInfo installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), SIGNERS);
        } catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
    }

    static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    static String version(PackageInfo p) {
        return p.versionName + " (" + code(p) + ")";
    }

    private static Signature[] signers(PackageInfo p) {
        if (Build.VERSION.SDK_INT < 28) return p.signatures;
        return p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners();
    }

    static PackageInfo inspect(Context c, File apk, PackageInfo current) throws Notice {
        PackageInfo next = c.getPackageManager().getPackageArchiveInfo(
                apk.getPath(), SIGNERS | PackageManager.GET_INSTRUMENTATION);
        if (next == null) throw new Notice("无法验证安装包，请重新下载完整的 Qingke.apk。");
        if (!current.packageName.equals(next.packageName)) throw new Notice("请选择晴刻的安装包 Qingke.apk。");
        Signature[] expected = signers(current);
        if (expected == null || expected.length == 0 || !Arrays.equals(expected, signers(next)))
            throw new Notice("签名与手机上的晴刻不一致，已停止更新。");
        if (next.instrumentation != null && next.instrumentation.length != 0)
            throw new Notice("这是测试包，请使用常规版 Qingke.apk。");
        if (next.applicationInfo == null || next.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT)
            throw new Notice("此版本不支持当前 Android 系统。");
        if (code(next) < code(current)) throw new Notice("安装包比当前版本旧，已保留 " + version(current) + "。");
        return next;
    }

    static void copy(InputStream in, File target, long length, Progress progress) throws IOException, Notice {
        if (length > LIMIT) throw new Notice("安装包超过 64 MB，已停止更新。");
        if (in == null) throw new IOException("No data");
        try (OutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[65536];
            int n, total = 0, last = -1;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > LIMIT) throw new Notice("安装包超过 64 MB，已停止更新。");
                out.write(buf,0,n);
                if (length > 0) {
                    int percent = (int)(100L * total / length);
                    if (percent != last) progress.show("正在下载 " + percent + "%");
                    last = percent;
                }
            }
            if (total == 0 || (length >= 0 && total != length)) throw new Notice("安装包不完整，请重新下载。");
        }
    }

    private static JSONObject metadata(URL url) throws IOException, JSONException {
        HttpURLConnection conn = ApkTransfer.open(url,null);
        try {
            if (conn.getResponseCode() == 404) return null; // APK-only releases still work.
            if (conn.getResponseCode() != 200) throw new IOException("Metadata unavailable");
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int count = 0, n;
                while (count < buf.length && (n = in.read(buf,count,buf.length-count)) != -1) count += n;
                if (count == buf.length) throw new IOException("Oversized metadata");
                return new JSONObject(new String(buf,0,count,"UTF-8"));
            }
        } finally { conn.disconnect(); }
    }

    private static long artOffset(Context context) throws IOException {
        long start = Long.MAX_VALUE;
        for (int id : new int[]{R.drawable.dawn,R.drawable.dusk,R.drawable.mist}) {
            try (AssetFileDescriptor fd = context.getResources().openRawResourceFd(id)) {
                if (fd == null) throw new IOException("Compressed resource");
                start = Math.min(start,fd.getStartOffset());
            }
        }
        return start;
    }

    static String download(Context context, PackageInfo current, String repo, File target,
                           String previousETag, Progress progress)
            throws IOException, Notice {
        if (!repo.equals(repository(repo))) throw new Notice("请检查 GitHub 仓库地址。");
        String base = "https://github.com/" + repo + "/releases/latest/download/";
        URL url = new URL(base + "Qingke.apk");
        String hash = null;
        try {
            JSONObject info = metadata(new URL(base + "Qingke.json"));
            if (info != null) {
                long version = info.getLong("versionCode");
                if (version == code(current)) throw new Notice("已是最新版本。当前版本 " + version(current) + "。");
                if (version < code(current)) throw new Notice("当前安装的版本比发布版更新。");
                hash = info.getString("sha256");
                long size = info.getLong("size");
                if (size <= 0 || size > LIMIT) throw new Notice("安装包大小异常。");
                if (info.has("artStart")) {
                    progress.show("正在下载更新…");
                    ApkTransfer.rebuild(url,target,new File(context.getPackageCodePath()),artOffset(context),
                            size,hash,info.getLong("artStart"),info.getLong("artLength"),info.getString("artSha256"));
                    return null;
                }
            }
        } catch (IOException | JSONException | android.content.res.Resources.NotFoundException e) {
            progress.show("下载完整安装包…");
        }
        HttpURLConnection conn = ApkTransfer.open(url,null);
        try {
            int status = conn.getResponseCode();
            if (status == 404) throw new Notice("未找到安装包。请确认仓库公开，且最新正式版已附上 Qingke.apk。");
            if (status != 200) throw new Notice("GitHub 返回 " + status + "，请稍后重试或选择本地 APK。");
            String etag = conn.getHeaderField("ETag");
            // An old ETag must never override a manifest that advertises a newer build.
            if (hash == null && etag != null && !etag.isEmpty() && etag.equals(previousETag))
                throw new Notice("已是最新版本。");
            try (InputStream in = conn.getInputStream()) {
                copy(in,target,conn.getContentLengthLong(),progress);
            }
            if (hash != null && !hash.equals(ApkTransfer.sha256(target,0,target.length())))
                throw new Notice("安装包校验失败，请稍后重新检查。");
            return etag;
        } finally { conn.disconnect(); }
    }
}
