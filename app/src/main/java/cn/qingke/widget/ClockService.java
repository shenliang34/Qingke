package cn.qingke.widget;

import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.os.*;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.time.*;

/** Opt-in ticker for launchers that cannot load a font from another application's APK. */
public final class ClockService extends Service {
    static final String ENABLED = "paintSquareClock";
    private static final String CHANNEL = "square_clock";
    private static boolean painting;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private PaintedClock clock;
    private LocalDateTime last;
    private int[] ids;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) { refresh(); }
    };

    static boolean painting() { return painting; }
    private static boolean enabled(Context c) {
        SharedPreferences p = Weather.prefs(c);
        return ClockWidget.square(p) && p.getBoolean(ENABLED,false);
    }
    private static int[] widgets(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(ClockWidget.provider(c));
    }
    static void sync(Context c) {
        Intent intent = new Intent(c,ClockService.class);
        if (!enabled(c) || widgets(c).length == 0) {
            c.stopService(intent);
            return;
        }
        try { c.startForegroundService(intent); }
        catch (IllegalStateException | SecurityException denied) {
            // Some launchers cannot start an FGS when a widget is pinned in the background.
            if (c instanceof Activity) Toast.makeText(c,"无法启动方形时钟，暂用系统时钟",Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"方形时钟",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        startForeground(41,new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_clock)
                .setContentTitle("晴刻 · 方形时钟").setContentText("熄屏暂停刷新，切换到默认字体可关闭")
                .setContentIntent(open).setOngoing(true).setShowWhen(false).build());
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_ON);
        events.addAction(Intent.ACTION_SCREEN_OFF);
        events.addAction(Intent.ACTION_TIME_CHANGED);
        events.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        events.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen,events,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screen,events);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        refresh();
        return painting || (enabled(this) && ids.length > 0) ? START_STICKY : START_NOT_STICKY;
    }
    private void refresh() {
        handler.removeCallbacks(tick);
        ids = widgets(this);
        if (!enabled(this) || ids.length == 0) { stopSelf(); return; }
        boolean awake = getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
        if (!awake && !painting) return;
        painting = awake;
        SharedPreferences p = Weather.prefs(this);
        int theme = p.getInt("theme",0);
        clock = new PaintedClock(this,ClockWidget.fourDays(p),p.getBoolean("seconds",true),theme,p.getInt(ClockWidget.colorKey(theme),0));
        long start = System.currentTimeMillis();
        last = local(start);
        ClockWidget.updateAll(this);
        if (painting) schedule(start);
    }
    private static LocalDateTime local(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis),ZoneId.systemDefault());
    }
    private void schedule(long start) {
        // Base the deadline on the time actually drawn, even if a render crossed a minute.
        long period = clock.seconds ? 1000 : 60000;
        handler.postDelayed(tick,Math.max(1,start - start%period + period - System.currentTimeMillis()));
    }
    private void tick() {
        long start = System.currentTimeMillis();
        LocalDateTime now = local(start);
        if (!now.toLocalDate().equals(last.toLocalDate())) { refresh(); return; }
        boolean minute = now.getMinute()!=last.getMinute() || now.getHour()!=last.getHour();
        RemoteViews delta = new RemoteViews(getPackageName(),clock.four ? R.layout.widget_four_square : R.layout.widget_square);
        clock.tick(delta,now,minute || !clock.seconds);
        AppWidgetManager.getInstance(this).partiallyUpdateAppWidget(ids,delta);
        last = now;
        schedule(start);
    }
    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        unregisterReceiver(screen);
        if (painting) {
            painting = false;
            ClockWidget.updateAll(this);
        }
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
