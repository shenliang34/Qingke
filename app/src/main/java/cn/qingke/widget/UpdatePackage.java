package cn.qingke.widget;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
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

    // GitHub redirects this stable URL to a time-limited asset URL. Never store the redirect.
    static String download(String repo, File target, String previousETag, Progress progress)
            throws IOException, Notice {
        if (!repo.equals(repository(repo))) throw new Notice("请检查 GitHub 仓库地址。");
        URL url = new URL("https://github.com/" + repo + "/releases/latest/download/Qingke.apk");
        for (int i = 0; i < 6; i++) {
            String host = url.getHost();
            if (!url.getProtocol().equals("https") || !(host.equals("github.com")
                    || host.endsWith(".githubusercontent.com") || host.endsWith(".github.com")))
                throw new Notice("下载地址不属于 GitHub，已停止更新。");
            HttpURLConnection conn = (HttpURLConnection)url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept-Encoding","identity");
            conn.setRequestProperty("User-Agent","Qingke Android");
            try {
                int status = conn.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing redirect");
                    url = new URL(url,location);
                    continue;
                }
                if (status == 404) throw new Notice("未找到安装包。请确认仓库公开，且最新正式版已附上 Qingke.apk。");
                if (status != 200) throw new Notice("GitHub 返回 " + status + "，请稍后重试或选择本地 APK。");
                String etag = conn.getHeaderField("ETag");
                if (etag != null && !etag.isEmpty() && etag.equals(previousETag))
                    throw new Notice("已是最新版本。");
                try (InputStream in = conn.getInputStream()) {
                    copy(in, target, conn.getContentLengthLong(), progress);
                }
                return etag;
            } finally { conn.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }
}
