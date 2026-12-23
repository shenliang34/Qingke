package cn.qingke.widget;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.*;

/** The only entry points are the foreground settings screen and its activity results. */
public final class AppUpdate {
    private static final int PICK = 71, AUTHORIZE = 72;
    private static final String PENDING = "pendingUpdate";
    private final MainActivity activity;
    private final SharedPreferences prefs;
    private final PackageInfo current;
    private final View row;
    private final TextView status;
    private File pending;

    AppUpdate(MainActivity activity, View row, TextView status, Bundle state) {
        this.activity = activity;
        this.row = row;
        this.status = status;
        prefs = activity.getSharedPreferences("updates", Context.MODE_PRIVATE);
        current = UpdatePackage.installed(activity);
        row.setOnClickListener(v -> options());
        String name = state == null ? null : state.getString(PENDING);
        if (name != null && name.matches("qingke-[0-9]+\\.apk"))
            pending = new File(activity.getCacheDir(), name);
        idle();
    }
    void save(Bundle state) {
        if (pending != null) state.putString(PENDING,pending.getName());
    }
    private boolean closed() { return activity.isFinishing() || activity.isDestroyed(); }
    private void idle() {
        row.setEnabled(true);
        status.setText(UpdatePackage.version(current));
    }
    private void notice(String message) {
        if (closed()) return;
        idle();
        activity.showDialogCard(new AlertDialog.Builder(activity).setTitle("应用更新")
                .setMessage(message).setPositiveButton("知道了",null).create());
    }
    private void options() {
        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine(true);
        input.setHint("用户名/仓库名");
        input.setTextSize(16);
        input.setText(prefs.getString("repo",activity.getString(R.string.update_repository)));
        input.setSelectAllOnFocus(true);
        int pad = Math.round(22 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setPadding(pad,0,pad,pad/2);
        box.addView(input,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("应用更新")
                .setMessage("当前版本 " + UpdatePackage.version(current)
                        + "\n\n从 GitHub 公开仓库下载最新正式版，或选择已保存的 APK。")
                .setView(box).setNeutralButton("本地 APK",(d,i) -> pick())
                .setNegativeButton("取消",null).setPositiveButton("检查更新",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String repo = UpdatePackage.repository(input.getText().toString());
            if (repo == null) {
                input.setError("请填入 GitHub 仓库网址或「用户名/仓库名」");
                return;
            }
            prefs.edit().putString("repo",repo).apply();
            dialog.dismiss();
            prepare(repo,null);
        }));
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        activity.showDialogCard(dialog);
    }
    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{
                        "application/vnd.android.package-archive","application/octet-stream"});
        try { activity.startActivityForResult(intent,PICK); }
        catch (ActivityNotFoundException e) { notice("系统文件选择器不可用。"); }
    }
    void onResult(int request, int result, Intent data) {
        if (request == PICK && result == Activity.RESULT_OK) {
            Uri uri = data == null ? null : data.getData();
            if (uri != null && "content".equals(uri.getScheme())) prepare(null,uri);
            else notice("无法读取文件，请在「下载」中选择 Qingke.apk。");
        } else if (request == AUTHORIZE && pending != null) {
            File file = pending;
            pending = null;
            if (activity.getPackageManager().canRequestPackageInstalls()) install(file);
            else { file.delete(); notice("未允许晴刻安装应用，当前版本已保留。"); }
        }
    }

    private void prepare(String repo, Uri uri) {
        row.setEnabled(false);
        status.setText(repo == null ? "读取安装包…" : "正在检查…");
        new Thread(() -> {
            File file = null;
            try {
                File cache = activity.getCacheDir();
                File[] expired = cache.listFiles(f -> f.getName().matches("qingke-[0-9]+\\.apk")
                        && f.lastModified() < System.currentTimeMillis() - 86400000L);
                if (expired != null) for (File old : expired) old.delete();
                file = File.createTempFile("qingke-", ".apk", cache);
                String etag = null;
                if (repo != null) {
                    String previous = (repo + "/" + UpdatePackage.code(current)).equals(prefs.getString("checked",""))
                            ? prefs.getString("etag",null) : null;
                    etag = UpdatePackage.download(activity,current,repo,file,previous,
                            text -> activity.runOnUiThread(() -> status.setText(text)));
                } else {
                    try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
                        UpdatePackage.copy(in,file,-1,null);
                    }
                }
                activity.runOnUiThread(() -> status.setText("校验中…"));
                PackageInfo next = UpdatePackage.inspect(activity,file,current);
                if (repo != null && etag != null) prefs.edit().putString("etag",etag)
                        .putString("checked",repo + "/" + UpdatePackage.code(next)).apply();
                if (UpdatePackage.code(next) == UpdatePackage.code(current))
                    throw new UpdatePackage.Notice(repo == null ? "已安装此版本。" : "已是最新版本。");
                File verified = file;
                activity.runOnUiThread(() -> confirm(verified,next));
                file = null; // The dialog now owns the verified copy, never the user's original.
            } catch (UpdatePackage.Notice e) {
                activity.runOnUiThread(() -> notice(e.getMessage()));
            } catch (IOException | RuntimeException e) {
                activity.runOnUiThread(() -> notice(repo == null
                        ? "无法读取安装包，请重新选择完整的 APK。"
                        : "下载失败，请检查网络和手机可用空间，或选择本地 APK。"));
            } finally { if (file != null) file.delete(); }
        },"qingke-check").start();
    }

    private void confirm(File file, PackageInfo next) {
        if (closed()) { file.delete(); return; }
        idle();
        boolean allowed = activity.getPackageManager().canRequestPackageInstalls();
        String message = "当前版本  " + UpdatePackage.version(current)
                + "\n新版本      " + UpdatePackage.version(next) + "\n\n安装包签名一致，更新将保留现有设置。";
        if (!allowed) message += "\n首次更新需要允许晴刻安装应用。开启后请返回此页，在系统界面确认更新。";
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("更新晴刻")
                .setMessage(message).setNegativeButton("取消",(d,i) -> file.delete())
                .setOnCancelListener(d -> file.delete())
                .setPositiveButton(allowed ? "更新" : "去授权",(d,i) -> {
                    if (allowed) { install(file); return; }
                    pending = file;
                    try {
                        activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())), AUTHORIZE);
                    } catch (RuntimeException e) {
                        pending = null; file.delete();
                        notice("请在系统设置中允许晴刻安装未知应用，然后重试。");
                    }
                }).create();
        activity.showDialogCard(dialog);
    }

    private void install(File file) {
        row.setEnabled(false);
        status.setText("准备安装…");
        new Thread(() -> {
            PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                // Check again after visiting system settings, including after process recreation.
                PackageInfo now = UpdatePackage.installed(activity);
                PackageInfo next = UpdatePackage.inspect(activity,file,now);
                if (UpdatePackage.code(next) <= UpdatePackage.code(now)) throw new IOException("Stale build");
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(activity.getPackageName());
                params.setSize(file.length());
                if (Build.VERSION.SDK_INT >= 31)
                    params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                id = installer.createSession(params);
                try (PackageInstaller.Session session = installer.openSession(id)) {
                    try (InputStream in = new FileInputStream(file);
                         OutputStream out = session.openWrite("base.apk",0,file.length())) {
                        byte[] buf = new byte[65536];
                        int count;
                        while ((count = in.read(buf)) != -1) out.write(buf,0,count);
                        session.fsync(out);
                    }
                    if (closed()) return;
                    Intent result = new Intent(activity,InstallResult.class);
                    int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
                    session.commit(PendingIntent.getBroadcast(activity,id,result,flags).getIntentSender());
                    id = -1;
                }
                activity.runOnUiThread(this::idle);
            } catch (Exception e) {
                activity.runOnUiThread(() -> notice("暂时无法启动安装，请检查安装权限和可用空间后重试。"));
            } finally {
                file.delete();
                if (id >= 0) try { installer.abandonSession(id); } catch (RuntimeException ignored) { }
            }
        },"qingke-install").start();
    }

    public static final class InstallResult extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent result) {
            int status = result.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = result.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) try {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (RuntimeException ignored) { }
            }
            if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED)
                Toast.makeText(context,"更新未完成，请检查系统安装提示后重试。",Toast.LENGTH_LONG).show();
        }
    }
}
