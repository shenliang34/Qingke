package cn.qingke.widget;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class PhoneLocation {
    private static final ExecutorService NAMES = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final Context app;
    private final LocationManager manager;
    private final Consumer<Weather.Place> callback;
    private final CancellationSignal cancel = new CancellationSignal();
    private final Runnable timeout = () -> finish(null);
    private boolean resolving, finished;
    private LocationListener legacy;
    private Runnable nameTimeout;

    PhoneLocation(Context c, Consumer<Weather.Place> callback) {
        app = c.getApplicationContext();
        manager = c.getSystemService(LocationManager.class);
        this.callback = callback;
    }
    static boolean permission(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }
    static boolean enabled(Context c) {
        LocationManager m = c.getSystemService(LocationManager.class);
        return m != null && (Build.VERSION.SDK_INT >= 28 ? m.isLocationEnabled() :
                m.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
    }
    static boolean due(SharedPreferences p) {
        long age = System.currentTimeMillis()-p.getLong("located",0);
        return age < 0 || age > 10*60_000L;
    }
    private static long ageMs(Location loc) {
        return (SystemClock.elapsedRealtimeNanos()-loc.getElapsedRealtimeNanos())/1_000_000;
    }
    static boolean usable(Location loc) {
        return loc != null && ageMs(loc) >= 0 && ageMs(loc) <= 5*60_000L
                && (!loc.hasAccuracy() || loc.getAccuracy() < 20000);
    }
    void start(int timeoutMs) {
        if (!permission(app) || !enabled(app)) { finish(null); return; }
        MAIN.postDelayed(timeout,timeoutMs);
        List<String> providers = new ArrayList<>();
        Location last = null;
        for (String id : new String[]{"network","fused","passive"}) {
            try {
                if (!manager.isProviderEnabled(id)) continue;
                if (!id.equals("passive")) providers.add(id);
                Location fix = manager.getLastKnownLocation(id);
                if (usable(fix) && (last == null || ageMs(fix)<ageMs(last))) last = fix;
            } catch (SecurityException | IllegalArgumentException ignored) {}
        }
        if (last != null) { resolve(last); return; }
        if (providers.isEmpty()) { finish(null); return; }
        if (Build.VERSION.SDK_INT >= 30) {
            for(String id:providers) {
                try {
                    manager.getCurrentLocation(id,cancel,app.getMainExecutor(),this::resolve);
                } catch (SecurityException | IllegalArgumentException ignored) {}
            }
        } else {
            legacy = new LocationListener() {
                public void onLocationChanged(Location l) { resolve(l); }
                public void onProviderEnabled(String id) {}
                public void onProviderDisabled(String id) {}
                public void onStatusChanged(String id,int status,Bundle extras) {}
            };
            try { manager.requestSingleUpdate(providers.get(0),legacy,Looper.getMainLooper()); }
            catch(SecurityException | IllegalArgumentException e) { finish(null); }
        }
    }
    // Keep a city-scale coordinate, not a street address or a location history.
    static String coordinates(double lat,double lon) {
        return String.format(Locale.ROOT,"%.2f,%.2f",lat,lon);
    }
    private void resolve(Location loc) {
        if (finished || resolving || !usable(loc)) return;
        resolving = true;
        stopSensors();
        MAIN.removeCallbacks(timeout);
        double lat = Math.round(loc.getLatitude()*100)/100d;
        double lon = Math.round(loc.getLongitude()*100)/100d;
        String coords = coordinates(lat,lon);
        SharedPreferences p = Weather.prefs(app);
        if (Weather.automatic(p) && coords.equals(p.getString("coords",""))
                && !"当前位置".equals(Weather.city(p))) {
            finish(new Weather.Place(Weather.city(p),p.getString("region",""),coords)); return;
        }
        nameTimeout = () -> finish(new Weather.Place("当前位置","",coords));
        MAIN.postDelayed(nameTimeout,4200);
        NAMES.execute(() -> {
            Weather.Place backup = nearby(app,lat,lon);
            MAIN.post(() -> {
                if (finished) return;
                MAIN.removeCallbacks(nameTimeout);
                nameTimeout = () -> finish(backup);
                MAIN.postDelayed(nameTimeout,3200);
            });
            try {
                if (Geocoder.isPresent()) {
                    List<Address> addresses = new Geocoder(app,Locale.SIMPLIFIED_CHINESE).getFromLocation(lat,lon,1);
                    if (addresses != null && !addresses.isEmpty()) {
                        Weather.Place place = fromAddress(addresses.get(0),coords);
                        if (place != null) { MAIN.post(() -> finish(place)); return; }
                    }
                }
            } catch (Exception ignored) {}
            MAIN.post(() -> finish(backup));
        });
    }
    private static String clean(String s) { return s == null ? "" : s.trim(); }
    static Weather.Place fromAddress(Address a,String coords) {
        String city = clean(a.getLocality()), district = clean(a.getSubLocality());
        if (city.isEmpty()) city = clean(a.getSubAdminArea());
        if (city.isEmpty()) city = clean(a.getAdminArea());
        if (district.isEmpty() && clean(a.getSubAdminArea()).matches(".+[区县旗]"))
            district = clean(a.getSubAdminArea());
        if (!district.matches(".+[区县旗]")) district = "";
        if (city.isEmpty() && district.isEmpty()) return null;
        String region = city;
        if (!district.isEmpty() && !city.equals(district)) region = city + " " + district;
        String name = district.isEmpty() ? city : district;
        if (name.endsWith("市") && name.length() > 2) name = name.substring(0,name.length()-1);
        return new Weather.Place(name,region.trim(),coords);
    }
    // Offline fallback when the ROM has no geocoder. Never replace weather coordinates
    // with the nearest city centre. Limit the label to a nearby city.
    static Weather.Place nearby(Context c,double lat,double lon) {
        String best = "当前位置";
        double distance = 35*35;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                c.getResources().openRawResource(R.raw.cities),"UTF-8"))) {
            double k = 111.32 * Math.cos(Math.toRadians(lat));
            for (String row; (row=r.readLine())!=null;) {
                String[] v = row.split(",");
                double dx = (lon-Double.parseDouble(v[2]))*k;
                double dy = (lat-Double.parseDouble(v[1]))*111.32;
                if (dx*dx+dy*dy < distance) { best=v[0]; distance=dx*dx+dy*dy; }
            }
        } catch (Exception ignored) {}
        return new Weather.Place(best,"",coordinates(lat,lon));
    }
    private void stopSensors() {
        cancel.cancel();
        if (legacy != null) { manager.removeUpdates(legacy); legacy=null; }
    }
    void stop() {
        finished = true; stopSensors();
        MAIN.removeCallbacks(timeout);
        if (nameTimeout != null) MAIN.removeCallbacks(nameTimeout);
    }
    private void finish(Weather.Place place) {
        if (finished) return;
        stop();
        callback.accept(place);
    }
}
