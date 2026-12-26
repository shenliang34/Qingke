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
import java.time.LocalDate;
import java.time.ZoneId;
import org.json.JSONObject;

// Test-only entry point. Never changes city, theme or pin preferences.
public final class RenderCheck extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() {
        Bundle out = new Bundle();
        Context context = getTargetContext();
        android.content.SharedPreferences prefs = Weather.prefs(context);
        XiaomiWeather available = XiaomiWeather.read(context,ClockWidget.fourDays(prefs));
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
                draw(c,233,104,0,"classicSquare",out,true);
                testPalette(c,out);
                checkFourDays(c,out);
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
        View root = ClockWidget.render(c,340,184,false,0,0,false).apply(c,new FrameLayout(c));
        int chosen = 0xFF65F7CA;
        ClockWidget.render(c,340,184,false,ClockWidget.CLEAR,chosen,false).reapply(c,root);
        if (((ImageView)root.findViewById(R.id.art)).getDrawable() != null) throw new Exception("Artwork still visible");
        for (int id : new int[]{R.id.time,R.id.seconds,R.id.date,R.id.temp,R.id.weather_text}) {
            if (((TextView)root.findViewById(id)).getCurrentTextColor()!=chosen)
                throw new Exception("Color was not applied");
        }
        if (!root.findViewById(R.id.weather_area).hasOnClickListeners()) throw new Exception("No weather tap target");
        ClockWidget.render(c,340,184,false,1,0,false).reapply(c,root);
        if (((ImageView)root.findViewById(R.id.art)).getDrawable() == null ||
                ((TextView)root.findViewById(R.id.time)).getCurrentTextColor()!=ClockWidget.MAIN[1])
            throw new Exception("Theme not restored");
        result.putString("palette","OK");
    }
    static void checkFourDays(Context c,Bundle result) throws Exception {
        LocalDate date = LocalDate.of(2026,12,24);
        if (!"农历 冬月十六 周四".equals(FourDays.lunar(date))
                || !"农历 闰六月初一 周五".equals(FourDays.lunar(LocalDate.of(2025,7,25)))
                || !"农历 正月初一 周二".equals(FourDays.lunar(LocalDate.of(2026,2,17))))
            throw new Exception("Bad lunar date");
        JSONObject response = new JSONObject("{'timezone':'Asia/Shanghai','daily':{"
                + "'time':['2026-12-30','2026-12-31','2027-01-01','2027-01-02'],"
                + "'weather_code':[3,2,0,0],'temperature_2m_min':[1,-2.2,-3,-2],"
                + "'temperature_2m_max':[8,6.8,1,5]}}");
        Forecast parsed = Forecast.parse(response);
        if (parsed.on(LocalDate.of(2027,1,1)).low != -3 || parsed.on(LocalDate.of(2026,12,31)).high != 7
                || parsed.on(LocalDate.of(2027,1,3)) != null) throw new Exception("Forecast date shift");
        response.getJSONObject("daily").getJSONArray("time").put(2,"2027-01-03");
        try { Forecast.parse(response); throw new Exception("Missing day accepted"); }
        catch (org.json.JSONException expected) { }
        android.database.MatrixCursor rows = new android.database.MatrixCursor(
                new String[]{"city_name","weathernamesfrom","tmplows","tmphighs"});
        for (int i=0;i<4;i++) rows.addRow(new String[]{"宝山区","晴","23","41"});
        rows.moveToFirst();
        Forecast mi = XiaomiWeather.daily(rows,"宝山区","0",date);
        if (mi.on(date.plusDays(3)).low != -5 || mi.on(date).high != 5) throw new Exception("Fahrenheit");
        rows.moveToPosition(1);
        if (XiaomiWeather.daily(rows,"宝山区","0",date) != null) throw new Exception("Short Xiaomi forecast");
        rows.close();
        Forecast sample = new Forecast(ZoneId.of("Asia/Shanghai"),date);
        for (int i=0;i<4;i++) sample.set(i,parsed.on(parsed.start.plusDays(i)));
        for (int theme=0;theme<4;theme++)
            drawFour(c,340,184,theme,true,0,sample,"four"+theme,result);
        drawFour(c,233,104,3,true,0,sample,"fourSmall",result);
        drawFour(c,250,110,2,false,0,sample,"fourNoSeconds",result);
        drawFour(c,360,192,0,true,0xFFB8F4FF,null,"fourOffline",result);
        drawFour(c,340,184,0,true,0,sample,"fourWideDigits",result,true);
        drawFour(c,233,104,3,false,0,sample,"fourWideNoSeconds",result,true);
        drawFour(c,340,184,0,true,0,sample,"square",result,false,true);
        drawFour(c,233,104,3,true,0,sample,"squareSmall",result,false,true);
        drawFour(c,250,110,2,false,0xFF302050,sample,"squareNoSeconds",result,false,true);
        for (boolean four:new boolean[]{false,true}) for (boolean seconds:new boolean[]{false,true})
            painted(c,four,seconds,result);
    }
    private static void painted(Context c,boolean four,boolean seconds,Bundle result) throws Exception {
        Context host = new android.content.ContextWrapper(c) {
            @Override public boolean isRestricted() { return true; }
        };
        int width = seconds ? 340 : 233, height = seconds ? 184 : 104;
        java.time.LocalDateTime now = java.time.LocalDateTime.of(2026,12,26,17,41,58);
        RemoteViews full = ClockWidget.render(c,width,height,false,3,0,four,true,now);
        PaintedClock clock = new PaintedClock(c,four,seconds,3,0);
        clock.bind(full,now);
        View root = full.apply(host,new FrameLayout(host));
        if (!four) refreshClock(root.findViewById(R.id.date));
        View hr = root.findViewById(R.id.paint_hour), sec = root.findViewById(R.id.paint_second);
        if ((sec.getVisibility()==View.VISIBLE)!=seconds || root.findViewById(R.id.time)!=null)
            throw new Exception("Missing square clock");
        checkTaps(root,four);
        ImageView units = root.findViewById(R.id.second_units);
        android.graphics.drawable.Drawable digits = units.getDrawable();
        // A host can reapply the whole merged view. The digit and drawable must survive it.
        full.reapply(host,root);
        for (int i=1;i<=2;i++) {
            RemoteViews delta = new RemoteViews(c.getPackageName(),clock.layout());
            clock.tick(delta,now.plusSeconds(i),i==2);
            delta.reapply(host,root);
            if (root.findViewById(R.id.second_units)!=units || units.getDrawable()!=digits || digits.getCurrent()==null)
                throw new Exception("Replaced or empty seconds view");
            if (seconds && (digits.getLevel()!=now.plusSeconds(i).getSecond()%10 ||
                    root.<ImageView>findViewById(R.id.second_tens).getDrawable().getLevel()!=now.plusSeconds(i).getSecond()/10))
                throw new Exception("Second tick");
        }
        if (root.<ImageView>findViewById(R.id.minute_units).getDrawable().getLevel()!=2)
            throw new Exception("Minute tick");
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round(width*d), h = Math.round(height*d);
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
        if (hr.getHeight()<=0 || hr.getWidth()<=0 || (seconds && sec.getHeight()<=0)) throw new Exception("Empty clock");
        if (four && seconds) {
            View minuteDigit = root.findViewById(R.id.minute_units);
            if (hr.getHeight() <= minuteDigit.getHeight() || minuteDigit.getHeight() < units.getHeight()*1.5f
                    || units.getHeight() <= 0 || minuteDigit.getWidth() != units.getWidth())
                throw new Exception("Wrong painted minute/second proportions");
        }
        save(root,w,h,3,"paint"+(four ? "Four" : "Classic")+(seconds ? "Seconds" : ""),c,result);
    }
    private static void drawFour(Context c,int width,int height,int theme,boolean seconds,int color,
                                 Forecast data,String name,Bundle result) throws Exception {
        drawFour(c,width,height,theme,seconds,color,data,name,result,false);
    }
    private static void drawFour(Context c,int width,int height,int theme,boolean seconds,int color,
                                 Forecast data,String name,Bundle result,boolean wide) throws Exception {
        drawFour(c,width,height,theme,seconds,color,data,name,result,wide,false);
    }
    private static void drawFour(Context c,int width,int height,int theme,boolean seconds,int color,
                                 Forecast data,String name,Bundle result,boolean wide,boolean square) throws Exception {
        RemoteViews rv = ClockWidget.render(c,width,height,false,theme,color,true,square);
        LocalDate date = wide ? LocalDate.of(2025,7,25) : LocalDate.of(2026,12,24);
        new FourDays(c,theme,color,square).bind(rv,width,height,seconds,date,date,
                data == null ? "未定位  待更新" : "宝山区  阴",data == null ? -1 : 3,true,data == null ? "–℃":"8℃",data);
        View root = rv.apply(c,new FrameLayout(c));
        checkTaps(root,true);
        if ((root.findViewById(R.id.minute_stack).getVisibility()==View.VISIBLE) != seconds ||
                (root.findViewById(R.id.full_minutes).getVisibility()==View.VISIBLE) == seconds)
            throw new Exception("Seconds switch");
        int[] ids = {R.id.time,R.id.minutes,R.id.seconds,R.id.full_minutes,R.id.date};
        String[] values = {"23","40","03","40",wide ? "2025 07 25" : "2026 12 24"};
        if (wide) {
            // Some launchers override the condensed face and allocate less than the reported width.
            width = Math.round(width * .91f);
            for (int id:ids) {
                TextView v = root.findViewById(id);
                v.setTextScaleX(Math.max(1f, v.getTextScaleX()) * 1.2f);
            }
        }
        for (int i=0;i<values.length;i++) {
            TextClock clock = root.findViewById(ids[i]);
            refreshClock(clock);
            if (clock.getText().length()!=values[i].length()) throw new Exception("Wrong clock format");
            clock.setText(values[i]);
        }
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round(d*width), h = Math.round(d*height);
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
        root.getViewTreeObserver().dispatchOnPreDraw();
        for (int id:ids) {
            TextView v = root.findViewById(id);
            if (id==R.id.full_minutes ? seconds : !seconds && (id==R.id.minutes || id==R.id.seconds)) continue;
            if (v.getHeight() <= 0 || v.getLayout().getLineWidth(0)>v.getWidth()+1
                    || v.getLayout().getLineCount() != 1
                    || v.getLayout().getLineEnd(0) != v.getText().length()
                    || v.getLayout().getLineLeft(0)-v.getScrollX() >= v.getWidth()
                    || v.getLayout().getEllipsisCount(0)>0 || (color!=0 && v.getCurrentTextColor()!=color))
                throw new Exception("Clipping or color in "+name+": "+v.getText());
            float left = v.getLayout().getLineLeft(0)-v.getScrollX();
            float right = v.getWidth()-v.getLayout().getLineRight(0)+v.getScrollX();
            if (Math.abs(left-right)>2)
                throw new Exception("Misaligned in "+name+": "+v.getText());
        }
        View row = (View)root.findViewById(R.id.time).getParent();
        ImageView lunar = root.findViewById(R.id.lunar);
        if (!FourDays.lunar(date).contentEquals(lunar.getContentDescription()) || lunar.getDrawable()==null)
            throw new Exception("Missing lunar line in "+name);
        View calendar = (View)root.findViewById(R.id.date).getParent();
        for (View line:new View[]{calendar,lunar}) {
            if (line.getLeft()!=row.getLeft() || line.getRight()!=row.getRight())
                throw new Exception("Unequal date and time columns in "+name);
        }
        TextView hour = root.findViewById(R.id.time);
        TextView min = root.findViewById(seconds ? R.id.minutes : R.id.full_minutes);
        if (hour.getTextSize()*hour.getScaleY() <= min.getTextSize()*min.getScaleY())
            throw new Exception("Hour must be larger than minutes in "+name);
        if (seconds) {
            TextView sec = root.findViewById(R.id.seconds);
            if (min.getTextSize()*min.getScaleY() <= sec.getTextSize()*sec.getScaleY())
                throw new Exception("Wrong clock size order in "+name);
            for (TextView v:new TextView[]{min,sec,root.<TextView>findViewById(R.id.date)}) {
                View cell = (View)v.getParent();
                if (Math.abs(v.getWidth()*v.getScaleX()-cell.getWidth())>3 ||
                        Math.abs(v.getLeft()+v.getRight()-cell.getWidth())>1)
                    throw new Exception("Misaligned clock cell in "+name);
            }
        }
        // Compare the actual visible edges. Equal parent widths alone missed the launcher issue.
        if (theme==ClockWidget.CLEAR) {
            for (View line:new View[]{row,calendar,lunar}) {
                Bitmap ink = Bitmap.createBitmap(line.getWidth(),line.getHeight(),Bitmap.Config.ARGB_8888);
                line.draw(new Canvas(ink));
                int left=ink.getWidth(), right=-1;
                for (int y=0;y<ink.getHeight();y++) for (int x=0;x<ink.getWidth();x++) {
                    if ((ink.getPixel(x,y)>>>24)<128) continue;
                    left=Math.min(left,x);
                    right=Math.max(right,x);
                }
                int tolerance=Math.max(4,ink.getWidth()/16);
                if (left>tolerance || ink.getWidth()-1-right>tolerance)
                    throw new Exception("Short "+(line==row ? "time" : line==calendar ? "date" : "lunar")
                            +" line in "+name+": "+left+".."+right+"/"+ink.getWidth());
            }
        }
        save(root,w,h,theme,name,c,result);
    }
    private static void checkTaps(View root,boolean four) throws Exception {
        if (!root.hasOnClickListeners() || !root.findViewById(R.id.digits).hasOnClickListeners() ||
                !root.findViewById(four ? R.id.date_area : R.id.date).hasOnClickListeners() ||
                (four && !root.findViewById(R.id.lunar).hasOnClickListeners()) ||
                !root.findViewById(R.id.weather_area).hasOnClickListeners()) throw new Exception("Missing tap targets");
    }
    private static void refreshClock(TextClock clock) {
        if (android.os.Build.VERSION.SDK_INT >= 30) clock.refreshTime();
        else clock.setTimeZone(java.util.TimeZone.getDefault().getID());
    }
    private void draw(Context c,int width,int height,int theme,String name,Bundle result) throws Exception {
        draw(c,width,height,theme,name,result,false);
    }
    private void draw(Context c,int width,int height,int theme,String name,Bundle result,boolean square) throws Exception {
        RemoteViews rv = ClockWidget.render(c,width,height,false,theme,0,false,square);
        View root = rv.apply(c,new FrameLayout(c));
        checkTaps(root,false);
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round(d*width), h = Math.round(d*height);
        for (int id : new int[]{R.id.time,R.id.seconds,R.id.date}) refreshClock(root.findViewById(id));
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
        save(root,w,h,theme,name,c,result);
    }
    private static void save(View root,int w,int h,int theme,String name,Context c,Bundle result) throws Exception {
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
