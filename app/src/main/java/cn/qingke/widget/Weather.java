package cn.qingke.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.JSONArray;
import org.json.JSONObject;

final class Weather {
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static final long HOUR = 3_600_000L;

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("qingke", Context.MODE_PRIVATE);
    }

    static String city(SharedPreferences p) { return p.getString("city", "未定位"); }
    static String displayCity(SharedPreferences p) { return p.getString("miCity",city(p)); }
    static boolean automatic(SharedPreferences p) { return p.getBoolean("autoCity",false); }
    static void select(Context context, Place place, boolean automatic) {
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor edit = p.edit().putBoolean("autoCity",automatic)
                .putString("city",place.name).putString("coords",place.coords)
                .putString("region",place.region).putBoolean("locationOffered",true);
        if (automatic) edit.putLong("located",System.currentTimeMillis());
        else edit.remove("located");
        if (!place.coords.equals(p.getString("coords",null)) || automatic != automatic(p)
                || !place.name.equals(city(p)))
            edit.remove("updated").remove("temp").remove("code").remove("day")
                    .remove("miCity").remove("miCondition").remove("published").remove(Forecast.KEY);
        edit.remove("pendingLocation");
        edit.apply();
        ClockWidget.updateAll(context);
    }
    static boolean expired(SharedPreferences p) {
        long age = System.currentTimeMillis() - p.getLong("published",p.getLong("updated",0));
        return age < 0 || age > 6 * HOUR;
    }
    static class Place {
        final String name, region, coords;
        Place(String n, String r, String c) { name = n; region = r; coords = c; }
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(7000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "Qingke/1.4 Android widget");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                StringBuilder body = new StringBuilder();
                for (String line; (line = r.readLine()) != null;) body.append(line);
                return new JSONObject(body.toString());
            }
        } finally { c.disconnect(); }
    }

    interface SearchResult { void found(List<Place> places); }
    static void search(String query, SearchResult callback) {
        IO.execute(() -> {
            try {
                JSONObject obj = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=zh&name="
                        + URLEncoder.encode(query, "UTF-8"));
                JSONArray items = obj.optJSONArray("results");
                List<Place> list = new ArrayList<>();
                for (int i = 0; items != null && i < items.length(); i++) {
                    JSONObject v = items.getJSONObject(i);
                    if ("ISL".equals(v.optString("feature_code"))) continue;
                    LinkedHashSet<String> parts = new LinkedHashSet<>();
                    if (!"CN".equals(v.optString("country_code"))) parts.add(v.optString("country"));
                    parts.add(v.optString("admin1"));
                    parts.add(v.optString("admin2"));
                    parts.add(v.optString("admin3"));
                    parts.remove("");
                    String region = android.text.TextUtils.join(" · ", parts);
                    list.add(new Place(v.getString("name"), region,
                            v.getDouble("latitude") + "," + v.getDouble("longitude")));
                }
                MAIN.post(() -> callback.found(list));
            } catch (Exception e) { MAIN.post(() -> callback.found(null)); }
        });
    }

    interface Result { void done(boolean ok); }
    static void refresh(Context context, Result result) {
        Context app = context.getApplicationContext();
        SharedPreferences p = prefs(app);
        String coords = p.getString("coords", "");
        String selected = city(p);
        boolean follow = automatic(p);
        boolean fourDays = ClockWidget.fourDays(p);
        if (coords.isEmpty()) { result.done(false); return; }
        IO.execute(() -> {
            try {
                XiaomiWeather local = follow ? XiaomiWeather.read(app,fourDays) : null;
                SharedPreferences.Editor edit = p.edit();
                Forecast forecast;
                if (local != null) {
                    forecast = local.forecast;
                    edit.putInt("temp",local.temp).putInt("code",local.code).putBoolean("day",local.day)
                            .putString("miCity",local.city).putString("miCondition",local.condition)
                            .putLong("published",Math.min(local.time,System.currentTimeMillis()));
                } else {
                    String[] parts = coords.split(",");
                    String daily = fourDays ? "&forecast_days=4&daily=weather_code,temperature_2m_min,temperature_2m_max"
                            : "&forecast_days=1";
                    JSONObject response = get("https://api.open-meteo.com/v1/forecast?latitude=" + parts[0]
                            + "&longitude=" + parts[1] + "&current=temperature_2m,weather_code,is_day"
                            + daily + "&timezone=auto");
                    JSONObject now = response.getJSONObject("current");
                    forecast = fourDays ? Forecast.parse(response) : null;
                    edit.remove("miCity").remove("miCondition").remove("published")
                            .putInt("temp",(int)Math.round(now.getDouble("temperature_2m")))
                            .putInt("code",now.getInt("weather_code")).putBoolean("day",now.getInt("is_day")==1);
                }
                if (forecast == null) edit.remove(Forecast.KEY);
                else edit.putString(Forecast.KEY,forecast.encode());
                MAIN.post(() -> {
                    if (follow != automatic(p) || !coords.equals(p.getString("coords", "")) || !selected.equals(city(p))
                            || fourDays != ClockWidget.fourDays(p)) {
                        result.done(false);
                        return;
                    }
                    edit.putLong("updated",System.currentTimeMillis()).apply();
                    ClockWidget.updateAll(app);
                    result.done(true);
                });
            } catch (Exception e) {
                android.util.Log.w("Qingke", "Weather unavailable: " + e.getClass().getSimpleName());
                MAIN.post(() -> { ClockWidget.updateAll(app); result.done(false); });
            }
        });
    }

    static int icon(int code, boolean day) {
        if (code == 0) return day ? R.drawable.sun : R.drawable.moon;
        if (code == 1 || code == 2) return day ? R.drawable.partly : R.drawable.partly_night;
        if (code <= 3) return R.drawable.cloud;
        if (code <= 48) return R.drawable.fog;
        if (code >= 95) return R.drawable.storm;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.drawable.snow;
        return R.drawable.rain;
    }
    static String label(int code) {
        switch(code) {
            case 0: return "晴";
            case 1: return "晴间多云";
            case 2: return "多云";
            case 3: return "阴";
            case 45: case 48: return "雾";
            case 51: case 53: case 55: return "毛毛雨";
            case 56: case 57: case 66: case 67: return "冻雨";
            case 61: return "小雨";
            case 63: return "中雨";
            case 65: return "大雨";
            case 71: return "小雪";
            case 73: return "中雪";
            case 75: return "大雪";
            case 77: return "雪粒";
            case 80: case 81: case 82: return "阵雨";
            case 85: case 86: return "阵雪";
            case 95: case 96: case 99: return "雷雨";
            default: return "未知";
        }
    }
}
