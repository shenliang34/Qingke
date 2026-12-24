package cn.qingke.widget;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Published Xiaomi theme weather contract. Some builds restrict third-party queries. */
final class XiaomiWeather {
    private static final Uri URI = Uri.parse("content://weather/actualWeatherData/1");
    private static final String[] COLUMNS = {"city_name","description","temperature","publish_time","temperature_unit"};
    private static final String[] DAILY = {"city_name","description","temperature","publish_time","temperature_unit",
            "tmphighs","tmplows","weathernamesfrom"};
    private static final Pattern NUMBER = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?");
    final String city, condition;
    final int temp, code;
    final boolean day;
    final long time;
    final Forecast forecast;

    private XiaomiWeather(String city,String condition,int temp,long time,Forecast forecast) {
        this.forecast=forecast;
        this.city=city; this.condition=condition; this.temp=temp; this.time=time;
        code = codeFor(condition);
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        day = hour >= 6 && hour < 18;
    }
    private static int codeFor(String s) {
        if (s.contains("雷")) return 95;
        if (s.contains("雪")) return 71;
        if (s.contains("雨")) return 61;
        if (s.contains("雾") || s.contains("霾") || s.contains("沙")) return 45;
        if (s.contains("多云")) return 2;
        if (s.contains("晴")) return 0;
        return 3;
    }
    private static String field(Cursor cur,String name) {
        int idx = cur.getColumnIndex(name);
        return idx < 0 || cur.isNull(idx) ? "" : cur.getString(idx).trim();
    }
    private static int degrees(String value, String unit) {
        String text = value.replace('−','-');
        Matcher m = NUMBER.matcher(text);
        if (!m.find()) throw new IllegalArgumentException("No temperature");
        double temp = Double.parseDouble(m.group());
        if (text.contains("℉") || text.contains("°F") ||
                (!text.contains("℃") && !text.contains("°C") && ("0".equals(unit) || "2".equals(unit))))
            temp = (temp-32)*5/9;
        if (temp < -100 || temp > 70) throw new IllegalArgumentException("Temperature out of range");
        return (int)Math.round(temp);
    }
    static Forecast daily(Cursor cur, String city, String unit, LocalDate today) {
        Forecast forecast = new Forecast(ZoneId.systemDefault(), today);
        for (int i=0; i<4; i++) {
            if (i > 0 && !cur.moveToNext()) return null;
            String location = field(cur,"city_name");
            String name = field(cur,"weathernamesfrom");
            if ((!location.isEmpty() && !city.equals(location)) || name.isEmpty() || "--".equals(name)) return null;
            forecast.set(i,new Forecast.Day(codeFor(name),degrees(field(cur,"tmplows"),unit),
                    degrees(field(cur,"tmphighs"),unit)));
        }
        return forecast;
    }
    static XiaomiWeather read(Context c, boolean fourDays) {
        if (!PhoneLocation.permission(c)) return null;
        try (Cursor cur = c.getContentResolver().query(URI,fourDays ? DAILY : COLUMNS,null,null,null)) {
            if (cur == null || !cur.moveToFirst()) return null;
            String city = field(cur,"city_name"), cond = field(cur,"description");
            if (city.isEmpty() || cond.isEmpty() || "--".equals(city) || "--".equals(cond)) return null;
            String unit = field(cur,"temperature_unit");
            int temp = degrees(field(cur,"temperature"),unit);
            long publish = Long.parseLong(field(cur,"publish_time"));
            if (publish < 100_000_000_000L) publish *= 1000;
            long age = System.currentTimeMillis()-publish;
            if (age < -300000L || age > 3*Weather.HOUR) return null;
            Forecast f = fourDays ? daily(cur,city,unit,LocalDate.now()) : null;
            if (fourDays && f == null) return null;
            return new XiaomiWeather(city,cond,temp,publish,f);
        } catch (RuntimeException ignored) { return null; }
    }
}
