package cn.qingke.widget;

import android.app.PendingIntent;
import android.app.AlarmManager;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class ClockWidget extends AppWidgetProvider {
    static final String FOUR_DAYS = "fourDays";
    static final String SQUARE = "squareClock";
    private static final String ROLLOVER = "cn.qingke.widget.ROLLOVER";
    static boolean fourDays(SharedPreferences p) { return p.getBoolean(FOUR_DAYS,false); }
    static boolean square(SharedPreferences p) { return p.getBoolean(SQUARE,false); }
    static final int CLEAR = 3;
    static final int[] ART = {R.drawable.dusk, R.drawable.mist, R.drawable.dawn, 0};
    static final String[] NAMES = {"星夜", "江南", "晨曦", "透明"};
    static final int[] MAIN = {0xFFFFFFFF, 0xFF123C40, 0xFF482F38, Color.WHITE};
    private static final int[] SUB = {0xFFF1F4FF, 0xFF234D4E, 0xFF634438, Color.WHITE};
    static final int[] ACCENT = {0xFFFFD399, 0xFF087775, 0xFFB44823, Color.WHITE};
    static String colorKey(int theme) { return "textColor_" + theme; }
    private static Bitmap bitmap;
    private static int lastArt = -1;

    // Clip once, then pass a bounded-size bitmap to the launcher. TextClock owns the ticks.
    private static Bitmap roundedArt(Context c, int theme) {
        if (theme == lastArt && bitmap != null) return bitmap;
        Bitmap source = BitmapFactory.decodeResource(c.getResources(), ART[theme]);
        int w = Math.min(1140, c.getResources().getDisplayMetrics().widthPixels);
        int h = Math.round(w * 0.45f);
        Bitmap target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(target);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Shader shader = new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.MIRROR);
        Matrix transform = new Matrix();
        // Keep the lighthouse and gulls below the second line on shallow launchers.
        float sky = theme == 2 ? 0.14f : 0f;
        transform.setScale(w / (float) source.getWidth(), (1f - sky) * h / source.getHeight());
        transform.postTranslate(0, sky * h);
        shader.setLocalMatrix(transform);
        paint.setShader(shader);
        canvas.drawRoundRect(0, 0, w, h, w * 0.076f, w * 0.076f, paint);
        source.recycle();
        bitmap = target;
        lastArt = theme;
        return target;
    }

    private static void size(RemoteViews rv, int id, float dp) {
        rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp);
    }
    static RemoteViews render(Context c, int width, int height, boolean preview) {
        return render(c, width, height, preview, Weather.prefs(c).getInt("theme", 0));
    }
    static RemoteViews render(Context c, int width, int height, boolean preview, int theme) {
        return render(c, width, height, preview, theme, Weather.prefs(c).getInt(colorKey(theme), 0));
    }
    // Custom colors are always opaque. Zero keeps the theme's original palette.
    static RemoteViews render(Context c, int width, int height, boolean preview, int theme, int custom) {
        return render(c,width,height,preview,theme,custom,fourDays(Weather.prefs(c)));
    }
    static RemoteViews render(Context c, int width, int height, boolean preview, int theme, int custom, boolean four) {
        return render(c,width,height,preview,theme,custom,four,square(Weather.prefs(c)));
    }
    static RemoteViews render(Context c, int width, int height, boolean preview, int theme, int custom,
                              boolean four, boolean square) {
        return render(c,width,height,preview,theme,custom,four,square,null);
    }
    static RemoteViews render(Context c,int width,int height,boolean preview,int theme,int custom,
                              boolean four,boolean square,LocalDateTime paintedTime) {
        SharedPreferences p = Weather.prefs(c);
        int layout = four ? R.layout.widget_four_days : R.layout.widget;
        if (square) layout = four ? R.layout.widget_four_square : R.layout.widget_square;
        PaintedClock clock = square && paintedTime != null
                ? new PaintedClock(c,four,p.getBoolean("seconds",true),theme,custom) : null;
        RemoteViews rv = new RemoteViews(c.getPackageName(),clock == null ? layout : clock.layout());
        // A merged partial update can replay removeAllViews. Never use it in the ticking layout.
        if (clock != null) clock.bind(rv,paintedTime);
        else if (square) {
            rv.removeAllViews(R.id.clock_area);
            rv.addView(R.id.clock_area,new RemoteViews(c.getPackageName(),
                    four ? R.layout.clock_four_square : R.layout.clock_classic_square));
        }
        if (theme == CLEAR) rv.setImageViewResource(R.id.art, 0);
        else rv.setImageViewBitmap(R.id.art, roundedArt(c, theme));
        if (four) FourDays.render(c,rv,width,height,theme,custom,p,square);
        else classic(c,rv,width,height,theme,custom,p,square);
        if (!preview) clicks(c,rv,p,four);
        return rv;
    }
    private static void classic(Context c, RemoteViews rv, int width, int height, int theme, int custom, SharedPreferences p, boolean square) {
        rv.setViewVisibility(R.id.seconds, p.getBoolean("seconds",true) ? View.VISIBLE : View.GONE);
        int main = custom != 0 ? custom : MAIN[theme];
        int sub = custom != 0 ? custom : SUB[theme];
        rv.setTextColor(R.id.time, main);
        rv.setTextColor(R.id.seconds, custom != 0 ? custom : ACCENT[theme]);
        rv.setTextColor(R.id.temp, main);
        rv.setTextColor(R.id.date, sub);
        rv.setTextColor(R.id.weather_text, sub);

        boolean valid = !Weather.expired(p);
        int code = p.getInt("code", -1);
        String city = Weather.displayCity(p);
        String condition = valid ? p.getString("miCondition",Weather.label(code)) : (p.contains("updated") ? "待刷新" : "待更新");
        String temperature = valid ? p.getInt("temp", 0) + "°" : "–°";
        rv.setTextViewText(R.id.temp, temperature);
        rv.setImageViewResource(R.id.weather_icon, Weather.icon(valid ? code : -1, p.getBoolean("day",true)));
        rv.setContentDescription(R.id.weather_area, city + "，" + condition + "，" + temperature);
        if (city.length() > 6) city = city.substring(0,5) + "…";
        if (condition.length() > 5) condition = condition.substring(0,4) + "…";
        String forecast = city + " · " + condition;
        rv.setTextViewText(R.id.weather_text, forecast);

        float scale = Math.min(1.22f, Math.min(width / 352f, height / 162f));
        scale = Math.max(0.54f, scale);
        float density = c.getResources().getDisplayMetrics().density;
        int inset = Math.round(20 * scale * density);
        float center = theme == CLEAR ? .5f : .30f;
        int top = Math.round(Math.max(3, (height * center - 39 * scale)) * density);
        rv.setViewPadding(R.id.content, inset, top, inset, 0);
        rv.setViewPadding(R.id.reading, 0, Math.round(11 * scale * density), 0, 0);
        float clockSize = (square ? 45 : 56) * scale;
        if (Build.VERSION.SDK_INT < 31) clockSize = Math.min(44,clockSize);
        size(rv, R.id.time, clockSize);
        size(rv, R.id.seconds, clockSize/2);
        size(rv, R.id.date, 14 * scale);
        size(rv, R.id.temp, (temperature.length() >= 4 ? 31 : 37) * scale);
        float units = forecast.length() - 1.95f;
        size(rv, R.id.weather_text, Math.min(14, 111 / units) * scale);
        if (Build.VERSION.SDK_INT >= 31) {
            for (int id : new int[]{R.id.digits, R.id.reading}) {
                rv.setViewLayoutHeight(id, 65 * scale, TypedValue.COMPLEX_UNIT_DIP);
            }
            rv.setViewLayoutWidth(R.id.weather_icon, 41 * scale, TypedValue.COMPLEX_UNIT_DIP);
            rv.setViewLayoutHeight(R.id.weather_icon, 41 * scale, TypedValue.COMPLEX_UNIT_DIP);
        } else {
            size(rv, R.id.temp, Math.min(29, 32 * scale));
        }
    }
    private static void clicks(Context c, RemoteViews rv, SharedPreferences p, boolean four) {
        Intent settings = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Intent alarms = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
        if (alarms.resolveActivity(c.getPackageManager()) == null) alarms = settings;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(c, 0, settings, flags);
        rv.setOnClickPendingIntent(android.R.id.background, open);
        Intent launch = Weather.automatic(p) ? new Intent(c, OpenWeatherActivity.class) : weatherIntent(c);
        rv.setOnClickPendingIntent(R.id.weather_area, PendingIntent.getActivity(c, 2, launch, flags));
        rv.setOnClickPendingIntent(R.id.digits, PendingIntent.getActivity(c, 1, alarms, flags));
        Intent calendar = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR);
        if (calendar.resolveActivity(c.getPackageManager()) == null)
            calendar = new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build());
        PendingIntent dates = calendar.resolveActivity(c.getPackageManager()) == null ? open
                : PendingIntent.getActivity(c,3,calendar,flags);
        rv.setOnClickPendingIntent(four ? R.id.date_area : R.id.date,dates);
        if (four) rv.setOnClickPendingIntent(R.id.lunar,dates);
    }

    static Intent weatherIntent(Context context) {
        Intent weather = context.getPackageManager().getLaunchIntentForPackage("com.miui.weather2");
        if (weather != null) return weather;
        Uri url = Uri.parse("https://www.bing.com/search").buildUpon()
                .appendQueryParameter("q", Weather.city(Weather.prefs(context)) + "天气").build();
        Intent forecast = new Intent(Intent.ACTION_VIEW, url);
        if (forecast.resolveActivity(context.getPackageManager()) != null) return forecast;
        return new Intent(context, MainActivity.class);
    }

    static ComponentName provider(Context c) { return new ComponentName(c, ClockWidget.class); }
    private static void update(Context c, AppWidgetManager manager, int id, Bundle options) {
        int w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300);
        int h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 138);
        if (w <= 0) w = 300;
        if (h <= 0) h = 138;
        SharedPreferences p = Weather.prefs(c);
        int theme = p.getInt("theme",0);
        manager.updateAppWidget(id,render(c,w,h,false,theme,p.getInt(colorKey(theme),0),
                fourDays(p),square(p),ClockService.painting() ? LocalDateTime.now() : null));
    }
    static void updateAll(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        int[] ids = manager.getAppWidgetIds(provider(c));
        for (int id : ids) update(c, manager, id, manager.getAppWidgetOptions(id));
        schedule(c,ids.length > 0);
    }
    private static long midnight(ZoneId zone) {
        return LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
    }
    // Inexact and non-waking. The regular launcher update is a fallback after sleep/reboot.
    private static void schedule(Context c, boolean active) {
        SharedPreferences p = Weather.prefs(c);
        AlarmManager alarms = c.getSystemService(AlarmManager.class);
        PendingIntent intent = PendingIntent.getBroadcast(c,0,new Intent(c,ClockWidget.class).setAction(ROLLOVER),
                PendingIntent.FLAG_IMMUTABLE);
        if (!active || !fourDays(p)) { alarms.cancel(intent); return; }
        Forecast f = Forecast.read(p);
        long time = midnight(ZoneId.systemDefault());
        if (f != null) time = Math.min(time,midnight(f.zone));
        alarms.set(AlarmManager.RTC,time,intent);
    }
    @Override public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (ROLLOVER.equals(action) || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)) {
            AppWidgetManager manager = AppWidgetManager.getInstance(c);
            int[] ids = manager.getAppWidgetIds(provider(c));
            if (ids.length > 0 && fourDays(Weather.prefs(c))) onUpdate(c,manager,ids);
        } else super.onReceive(c,intent);
    }
    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(c, manager, id, manager.getAppWidgetOptions(id));
        schedule(c,ids.length > 0);
        // Recollect all IDs when a second instance is added or the launcher restores widgets.
        ClockService.sync(c);
        SharedPreferences p = Weather.prefs(c);
        if (p.contains("coords") && (Forecast.needed(p)
                || System.currentTimeMillis() - p.getLong("updated",0) > 45 * 60_000L))
            WeatherJob.request(c);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle options) {
        update(c, manager, id, options);
    }
    @Override public void onDeleted(Context c,int[] ids) { ClockService.sync(c); }
    @Override public void onDisabled(Context c) {
        c.stopService(new Intent(c,ClockService.class));
        schedule(c,false);
        WeatherJob.cancel(c);
    }
}
