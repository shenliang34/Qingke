package cn.qingke.widget;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.*;

// A user tap can refresh the approximate location while this activity is visible.
// The system weather app still opens promptly when the provider is slow or disabled.
public final class OpenWeatherActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private PhoneLocation location;
    private boolean launched;
    @Override protected void onResume() {
        super.onResume();
        if (launched || location != null) return;
        SharedPreferences p = Weather.prefs(this);
        if (!Weather.automatic(p) || !PhoneLocation.permission(this) || !PhoneLocation.due(p)) {
            open(); return;
        }
        main.postDelayed(this::open,1500);
        location = new PhoneLocation(this, place -> {
            if (place != null && Weather.automatic(p)) {
                Weather.select(this, place, true);
                WeatherJob.request(this);
            }
            open();
        });
        location.start(1250);
    }
    private void open() {
        if (launched || isFinishing()) return;
        launched=true;
        if (location != null) location.stop();
        main.removeCallbacksAndMessages(null);
        try { startActivity(ClockWidget.weatherIntent(this)); }
        catch (android.content.ActivityNotFoundException ignored) {}
        finish();
    }
    @Override protected void onStop() {
        main.removeCallbacksAndMessages(null);
        if (location != null) location.stop();
        super.onStop();
        if (!isFinishing()) finish();
    }
}
