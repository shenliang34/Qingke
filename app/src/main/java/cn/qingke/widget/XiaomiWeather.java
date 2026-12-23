package cn.qingke.widget;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Published Xiaomi theme weather contract. Some builds restrict third-party queries. */
final class XiaomiWeather {
    private static final Uri URI = Uri.parse("content://weather/actualWeatherData/1");
    private static final String[] COLUMNS = {"city_name","description","temperature","publish_time","temperature_unit"};
    private static final Pattern NUMBER = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?");
    final String city, condition;
    final int temp, code;
    final boolean day;
    final long time;

    private XiaomiWeather(String city,String condition,int temp,long time) {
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
    static XiaomiWeather read(Context c) {
        if (!PhoneLocation.permission(c)) return null;
        try (Cursor cur = c.getContentResolver().query(URI,COLUMNS,null,null,null)) {
            if (cur == null || !cur.moveToFirst()) return null;
            String city = field(cur,"city_name"), cond = field(cur,"description");
            String temp = field(cur,"temperature").replace('−','-');
            Matcher m = NUMBER.matcher(temp);
            if (city.isEmpty() || cond.isEmpty() || !m.find() || "--".equals(city) || "--".equals(cond)) return null;
            double degrees = Double.parseDouble(m.group());
            if (temp.contains("℉") || temp.contains("°F") || (!temp.contains("℃") && "2".equals(field(cur,"temperature_unit"))))
                degrees = (degrees-32)*5/9;
            long publish = Long.parseLong(field(cur,"publish_time"));
            if (publish < 100_000_000_000L) publish *= 1000;
            long age = System.currentTimeMillis()-publish;
            if (degrees < -100 || degrees > 70 || age < -300000L || age > 3*Weather.HOUR) return null;
            return new XiaomiWeather(city,cond,(int)Math.round(degrees),publish);
        } catch (RuntimeException ignored) { return null; }
    }
}
