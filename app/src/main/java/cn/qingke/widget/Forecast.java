package cn.qingke.widget;

import android.content.SharedPreferences;
import java.time.LocalDate;
import java.time.ZoneId;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** A single city's calendar days. Never shift a temperature into another date's slot. */
final class Forecast {
    static final String KEY = "daily";
    final ZoneId zone;
    final LocalDate start;
    private final Day[] days = new Day[4];

    static final class Day {
        final int code, low, high;
        Day(int code, int low, int high) {
            if (code < 0 || code > 99 || low < -100 || high > 70 || low > high)
                throw new IllegalArgumentException("Invalid forecast");
            this.code = code;
            this.low = low;
            this.high = high;
        }
    }

    Forecast(ZoneId zone, LocalDate start) {
        this.zone = zone;
        this.start = start;
    }
    void set(int index, Day day) { days[index] = day; }
    Day on(LocalDate date) {
        long index = date.toEpochDay() - start.toEpochDay();
        return index >= 0 && index < days.length ? days[(int)index] : null;
    }

    static Forecast parse(JSONObject response) throws JSONException {
        JSONObject daily = response.getJSONObject("daily");
        JSONArray dates = daily.getJSONArray("time");
        Forecast result = new Forecast(ZoneId.of(response.getString("timezone")),
                LocalDate.parse(dates.getString(0)));
        for (int i = 0; i < result.days.length; i++) {
            if (!result.start.plusDays(i).toString().equals(dates.getString(i)))
                throw new JSONException("Missing forecast date");
            result.set(i, new Day(daily.getJSONArray("weather_code").getInt(i),
                    (int)Math.round(daily.getJSONArray("temperature_2m_min").getDouble(i)),
                    (int)Math.round(daily.getJSONArray("temperature_2m_max").getDouble(i))));
        }
        return result;
    }

    String encode() {
        JSONArray data = new JSONArray().put(zone.getId()).put(start.toString());
        for (Day day : days) data.put(new JSONArray().put(day.code).put(day.low).put(day.high));
        return data.toString();
    }
    static Forecast read(SharedPreferences prefs) {
        String value = prefs.getString(KEY,null);
        if (value == null) return null;
        try {
            JSONArray data = new JSONArray(value);
            Forecast f = new Forecast(ZoneId.of(data.getString(0)), LocalDate.parse(data.getString(1)));
            for (int i = 0; i < f.days.length; i++) {
                JSONArray row = data.getJSONArray(i + 2);
                f.set(i, new Day(row.getInt(0),row.getInt(1),row.getInt(2)));
            }
            return f;
        } catch (JSONException | RuntimeException invalid) { return null; }
    }
    static boolean needed(SharedPreferences p) {
        if (!ClockWidget.fourDays(p)) return false;
        Forecast f = read(p);
        return f == null || !f.start.equals(LocalDate.now(f.zone)) || Weather.expired(p);
    }
}
