package cn.qingke.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.icu.util.ChineseCalendar;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.ZoneId;

/** The launcher ticks the time and Gregorian date. Lunar and weather labels refresh together. */
final class FourDays {
    private static final int WIDTH = 192, HEIGHT = 108;
    private static final String[] MONTHS = {"正","二","三","四","五","六","七","八","九","十","冬","腊"};
    private static final String NUMBERS = "一二三四五六七八九十";
    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final int text, accent, card, border, custom;
    private final boolean dark, transparent, square;
    private final Typeface dayNumber;

    FourDays(Context c,int theme,int custom) {
        this(c,theme,custom,false);
    }
    FourDays(Context c,int theme,int custom,boolean square) {
        context = c;
        this.square = square;
        dayNumber = square ? c.getResources().getFont(R.font.qingke_square) : Typeface.DEFAULT_BOLD;
        this.custom = custom;
        transparent = theme == ClockWidget.CLEAR;
        dark = theme == 0 || transparent;
        text = custom != 0 ? custom : ClockWidget.MAIN[theme];
        accent = custom != 0 ? custom : dark ? 0xFF79FAFA : 0xFF006069;
        card = dark ? 0x354D5967 : 0x82FFFFFF;
        border = dark ? 0x88FFFFFF : 0x66516167;
    }

    int hourColor() { return custom != 0 ? custom : dark ? 0xFF70A9F9 : 0xFF17528A; }
    int minuteColor() { return custom != 0 ? custom : dark ? 0xFFF29A69 : 0xFF9A390A; }
    int mutedColor() { return custom != 0 ? custom : transparent ? 0xFFADBBD0 : dark ? 0xFFD8E5FF : text; }
    int dateColor() { return custom == 0 && dark ? 0xFFE2F5FF : text; }

    static String weekday(LocalDate date) {
        return "周" + "一二三四五六日".charAt(date.getDayOfWeek().getValue()-1);
    }
    static String lunar(LocalDate date) {
        ChineseCalendar cal = new ChineseCalendar();
        cal.setTimeInMillis(date.atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        int d = cal.get(ChineseCalendar.DAY_OF_MONTH);
        String prefix = d <= 10 ? "初" : d < 20 ? "十" : d == 20 ? "二" : d < 30 ? "廿" : "三";
        return "农历 " + (cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1 ? "闰" : "")
                + MONTHS[cal.get(ChineseCalendar.MONTH)] + "月" + prefix + NUMBERS.charAt((d-1)%10)
                + " " + weekday(date);
    }

    static void render(Context c,RemoteViews rv,int width,int height,int theme,int custom,SharedPreferences p,boolean square) {
        boolean valid = !Weather.expired(p);
        Forecast forecast = valid ? Forecast.read(p) : null;
        int code = valid ? p.getInt("code",-1) : -1;
        String condition = valid ? p.getString("miCondition",Weather.label(code))
                : p.contains("updated") ? "待刷新" : "待更新";
        String temp = valid ? p.getInt("temp",0) + "℃" : "–℃";
        LocalDate today = LocalDate.now();
        new FourDays(c,theme,custom,square).bind(rv,width,height,p.getBoolean("seconds",true),today,
                forecast == null ? today : LocalDate.now(forecast.zone),Weather.displayCity(p) + "  " + condition,
                code,p.getBoolean("day",true),temp,forecast);
    }

    void bind(RemoteViews rv,int width,int height,boolean seconds,LocalDate today,LocalDate first,
              String title,int code,boolean day,String temp,Forecast forecast) {
        float scale = Math.min(1.45f,Math.min(width/340f,height/118f));
        float density = context.getResources().getDisplayMetrics().density;
        float pixels = density*scale;
        int side = Math.round((width-320*scale)*density/2);
        // Keep the readings above the detailed horizon in the illustrated themes.
        int bottom = transparent ? 0 : Math.round((height-HEIGHT*scale)*density*.62f);
        rv.setViewPadding(R.id.content,side,0,side,bottom);
        rv.setViewPadding(R.id.clock_area,0,0,Math.round(4*pixels),0);
        if (square) {
            int pad = Math.round(3*pixels);
            rv.setViewPadding(R.id.minute_stack,0,pad,0,pad);
        }
        rv.setViewVisibility(R.id.minute_stack,seconds ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.full_minutes,seconds ? View.GONE : View.VISIBLE);
        rv.setTextColor(R.id.time,hourColor());
        rv.setTextColor(R.id.full_minutes,minuteColor());
        rv.setTextColor(R.id.minutes,minuteColor());
        rv.setTextColor(R.id.seconds,mutedColor());
        rv.setTextColor(R.id.date,dateColor());
        bindLunar(rv,lunar(today),mutedColor(),pixels);

        Bitmap strip = Bitmap.createBitmap(context.getResources().getDisplayMetrics(),
                Math.max(1,Math.round(WIDTH*pixels)), Math.max(1,Math.round(HEIGHT*pixels)),Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(strip);
        canvas.scale(pixels,pixels);
        StringBuilder description = new StringBuilder(title).append("，").append(temp);
        panel(canvas,1,1,40,106,true);
        label(canvas,title,51,7,13,140,text,false,false);
        for (int i=0; i<4; i++) {
            LocalDate date = first.plusDays(i);
            float x = i==0 ? 21 : 71+(i-1)*49;
            if (i!=0) panel(canvas,x-20,18,40,42,false);
            label(canvas,String.valueOf(date.getDayOfMonth()),x,32,18,37,accent,true,true);
            label(canvas,weekday(date),x,50,10.5f,37,text,false,true);
            Forecast.Day next = forecast == null ? null : forecast.on(date);
            int icon = i==0 ? code : next == null ? -1 : next.code;
            if (icon >= 0) {
                Drawable image = context.getDrawable(Weather.icon(icon,i!=0 || day));
                image.setBounds((int)x-11,62,(int)x+11,84);
                image.draw(canvas);
            } else label(canvas,"–",x,73,14,40,text,false,true);
            String range = i==0 ? temp : next == null ? "–/–" : next.low+"°/"+next.high+"°";
            label(canvas,range,x,95,12, i==0 ? 37 : 45,text,false,true);
            if (i!=0) description.append("，").append(weekday(date)).append(" ")
                    .append(next == null ? "待更新" : Weather.label(icon)+" "+range);
        }
        rv.setImageViewBitmap(R.id.weather_area,strip);
        rv.setContentDescription(R.id.weather_area,description.toString());
    }
    // Fit the complete line, including leap months, before the launcher substitutes its own font.
    private void bindLunar(RemoteViews rv,String value,int color,float pixels) {
        Bitmap line = Bitmap.createBitmap(context.getResources().getDisplayMetrics(),
                Math.max(1,Math.round(124*pixels)),Math.max(1,Math.round(16*pixels)),Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(line);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setColor(color);
        p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        p.setTextSize(12.5f*pixels);
        p.setLetterSpacing(.06f);
        float inset = 1.5f*pixels;
        p.setTextScaleX((line.getWidth()-2*inset)/p.measureText(value));
        Rect bounds = new Rect();
        p.getTextBounds(value,0,value.length(),bounds);
        if (dark) p.setShadowLayer(pixels,0,.5f*pixels,0x66000000);
        canvas.drawText(value,inset,(line.getHeight()-bounds.top-bounds.bottom)/2f,p);
        rv.setImageViewBitmap(R.id.lunar,line);
        rv.setContentDescription(R.id.lunar,value);
    }
    private void panel(Canvas canvas,float x,float y,float w,float h,boolean current) {
        paint.setColor(current && dark ? 0x40FFFFFF : card);
        canvas.drawRoundRect(x,y,x+w,y+h,9,9,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(current && dark ? 0xABFFFFFF : border);
        paint.setStrokeWidth(current ? 1.25f : 0.9f);
        canvas.drawRoundRect(x,y,x+w,y+h,9,9,paint);
        paint.setStyle(Paint.Style.FILL);
    }
    private void label(Canvas canvas,String value,float x,float y,float size,float width,int color,
                       boolean bold,boolean center) {
        paint.setTextAlign(center ? Paint.Align.CENTER : Paint.Align.LEFT);
        paint.setTypeface(bold ? dayNumber : Typeface.create("sans-serif-medium",Typeface.NORMAL));
        paint.setColor(color);
        paint.setTextSize(size);
        float measured = paint.measureText(value);
        if (measured > width) {
            paint.setTextSize(Math.max(8,size*width/measured));
            if (paint.measureText(value) > width) {
                int count = paint.breakText(value,true,width-paint.measureText("…"),null);
                value = value.substring(0,count)+"…";
            }
        }
        if (dark) paint.setShadowLayer(1,0,.5f,0x66000000);
        canvas.drawText(value,x,y-(paint.ascent()+paint.descent())/2,paint);
        paint.clearShadowLayer();
    }
}
