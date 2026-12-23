package cn.qingke.widget;

import android.app.Instrumentation;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;

// Test-only entry point. Never changes city, theme or pin preferences.
public final class RenderCheck extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle out = new Bundle();
        Context context = getTargetContext();
        android.content.SharedPreferences prefs = Weather.prefs(context);
        XiaomiWeather available = XiaomiWeather.read(context);
        if (available == null && PhoneLocation.permission(context)) {
            String[] columns = {"city_name","description","temperature","publish_time","temperature_unit"};
            try (android.database.Cursor cur = context.getContentResolver().query(android.net.Uri.parse(
                    "content://weather/actualWeatherData/1"),columns,null,null,null)) {
                String meta = cur == null ? "No cursor" : "rows="+cur.getCount();
                if (cur!=null && cur.moveToFirst()) {
                    for(String column:columns) {
                        int k=cur.getColumnIndex(column);
                        meta += " "+column+"="+(k<0 ? "absent" : cur.isNull(k) ? "null" :
                                "publish_time".equals(column) ? cur.getString(k) : "length "+cur.getString(k).length());
                    }
                }
                out.putString("providerResponse",meta);
            } catch(Exception e) { out.putString("providerResponse",e.getClass().getSimpleName()); }
        }
        out.putString("sync","permission="+ PhoneLocation.permission(context)+", auto="+Weather.automatic(prefs)
                +", hasName="+!"当前位置".equals(Weather.city(prefs))+", namedDistrict="+!prefs.getString("region","").isEmpty()
                +", recent="+!Weather.expired(prefs)+", Xiaomi reports weather="+(available!=null));
        if (available != null && Weather.automatic(prefs)) {
            java.util.concurrent.CountDownLatch wait = new java.util.concurrent.CountDownLatch(1);
            Weather.refresh(context,ok -> wait.countDown());
            try { wait.await(4,java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) {Thread.currentThread().interrupt();}
            out.putBoolean("matchesXiaomi",available.city.equals(Weather.displayCity(prefs))
                    && available.temp == prefs.getInt("temp",-999)
                    && available.condition.equals(prefs.getString("miCondition","")));
        }
        runOnMainSync(() -> {
            try {
                Context c = getTargetContext();
                checkLocation(c,out);
                for (int i=0; i<ClockWidget.NAMES.length; i++) draw(c,356,166,i,"theme"+i,out);
                draw(c,340,184,ClockWidget.CLEAR,"transparent",out);
                testPalette(c,out);
                out.putString("weather",ClockWidget.weatherIntent(c).resolveActivity(c.getPackageManager()).flattenToShortString());
                draw(c,250,110,0,"small",out);
                draw(c,288,132,0,"medium",out);
                draw(c,360,192,1,"tall",out);
                android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(c);
                for (int id : m.getAppWidgetIds(ClockWidget.provider(c))) {
                    Bundle options = m.getAppWidgetOptions(id);
                    int w = options.getInt("appWidgetMinWidth",300);
                    int h = options.getInt("appWidgetMaxHeight",138);
                    out.putString("options", options.toString());
                    if (w>0 && h>0) draw(c,w,h,Weather.prefs(c).getInt("theme",0),"launcher",out);
                }
            } catch(Exception e) { out.putString("failure", e.toString()); }
        });
        finish(out.containsKey("failure") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, out);
    }
    private void checkLocation(Context c,Bundle result) throws Exception {
        android.location.Address city = new android.location.Address(java.util.Locale.CHINA);
        city.setLocality("上海市"); city.setSubLocality("浦东新区");
        Weather.Place district = PhoneLocation.fromAddress(city,"31.23,121.47");
        if (!"浦东新区".equals(district.name)) throw new Exception("District not preferred");
        if (!"上海".equals(PhoneLocation.nearby(c,31.23,121.47).name)) throw new Exception("Offline name");
        if (!"当前位置".equals(PhoneLocation.nearby(c,0,0).name)) throw new Exception("Label out of range");
        if (!"31.23,121.47".equals(PhoneLocation.coordinates(31.2312,121.4678))) throw new Exception("Rounding");
        android.location.Location fake = new android.location.Location("test");
        fake.setElapsedRealtimeNanos(android.os.SystemClock.elapsedRealtimeNanos()-600_000_000_000L);
        if (PhoneLocation.usable(fake)) throw new Exception("Old fix");
        result.putString("location","OK, system geocoder=" + android.location.Geocoder.isPresent());
        android.content.pm.ProviderInfo info = c.getPackageManager().resolveContentProvider("weather",0);
        if (info != null) result.putString("weatherProvider","exported="+info.exported+" readPermission="+info.readPermission);
    }
    private void testPalette(Context c,Bundle result) throws Exception {
        View root = ClockWidget.render(c,340,184,false,0).apply(c,new FrameLayout(c));
        int chosen = 0xFF65F7CA;
        ClockWidget.render(c,340,184,false,ClockWidget.CLEAR,chosen).reapply(c,root);
        if (((ImageView)root.findViewById(R.id.art)).getDrawable() != null) throw new Exception("Artwork still visible");
        for (int id : new int[]{R.id.time,R.id.seconds,R.id.date,R.id.temp,R.id.weather_text}) {
            if (((TextView)root.findViewById(id)).getCurrentTextColor()!=chosen)
                throw new Exception("Color was not applied");
        }
        if (!root.findViewById(R.id.weather_area).hasOnClickListeners()) throw new Exception("No weather tap target");
        ClockWidget.render(c,340,184,false,1,0).reapply(c,root);
        if (((ImageView)root.findViewById(R.id.art)).getDrawable() == null ||
                ((TextView)root.findViewById(R.id.time)).getCurrentTextColor()!=ClockWidget.MAIN[1])
            throw new Exception("Theme not restored");
        result.putString("palette","OK");
    }
    private void draw(Context c,int width,int height,int theme,String name,Bundle result) throws Exception {
        RemoteViews rv = ClockWidget.render(c,width,height,false,theme);
        View root = rv.apply(c,new FrameLayout(c));
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round(d*width), h = Math.round(d*height);
        for (int id : new int[]{R.id.time,R.id.seconds,R.id.date}) ((TextClock)root.findViewById(id)).refreshTime();
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
        root.getViewTreeObserver().dispatchOnPreDraw();
        TextView sec = root.findViewById(R.id.seconds);
        if (sec.getVisibility() == View.VISIBLE && !sec.getText().toString().matches(":[0-9]{2}"))
            throw new Exception("Unexpected seconds format: " + sec.getText());
        for(int id:new int[]{R.id.time,R.id.seconds,R.id.date,R.id.temp,R.id.weather_text}) {
            TextView v = root.findViewById(id);
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v.getLayout().getLineWidth(0)>v.getWidth()-v.getPaddingLeft()-v.getPaddingRight()+1
                    || v.getLayout().getEllipsisCount(0)>0) throw new Exception("Clipping in "+name+": "+v.getText());
        }
        Bitmap b = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        if (theme == ClockWidget.CLEAR) {
            if (b.getPixel(w/2,h/8) != 0 || b.getPixel(w/2,h*7/8) != 0)
                throw new Exception("Non-transparent background");
        }
        try(FileOutputStream f = new FileOutputStream(new File(c.getExternalFilesDir(null),name+".png"))) {
            b.compress(Bitmap.CompressFormat.PNG,100,f);
        }
        result.putString(name,"OK " + w + " x " + h);
    }
}
