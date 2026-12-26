package cn.qingke.widget;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Keep the digit views and their drawables in the host across merged RemoteViews updates. */
final class PaintedClock {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy MM dd",Locale.ROOT);
    private static final DateTimeFormatter WITH_SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss",Locale.ROOT);
    private static final DateTimeFormatter WITHOUT_SECONDS = DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT);
    private final Context context;
    private final int hour, minute, secondary, date;
    final boolean four, seconds;

    PaintedClock(Context c,boolean four,boolean seconds,int theme,int custom) {
        context = c;
        this.four = four;
        this.seconds = seconds;
        if (four) {
            FourDays palette = new FourDays(c,theme,custom);
            hour = palette.hourColor();
            minute = palette.minuteColor();
            secondary = palette.mutedColor();
            date = palette.dateColor();
        } else {
            hour = minute = date = custom != 0 ? custom : ClockWidget.MAIN[theme];
            secondary = custom != 0 ? custom : ClockWidget.ACCENT[theme];
        }
    }

    int layout() { return four ? R.layout.paint_four : R.layout.paint_classic; }

    void bind(RemoteViews rv,LocalDateTime now) {
        rv.setViewVisibility(R.id.paint_second,seconds ? View.VISIBLE : View.GONE);
        tint(rv,hour,R.id.hour_tens,R.id.hour_units);
        tint(rv,minute,R.id.minute_tens,R.id.minute_units);
        tint(rv,secondary,R.id.second_tens,R.id.second_units);
        if (four) bindDate(rv,DATE.format(now));
        else {
            tint(rv,hour,R.id.hour_colon);
            tint(rv,secondary,R.id.second_colon);
            rv.setInt(R.id.hour_colon,"setImageLevel",10);
            rv.setInt(R.id.second_colon,"setImageLevel",10);
        }
        tick(rv,now,true);
    }

    private static void tint(RemoteViews rv,int color,int... ids) {
        for (int id : ids) rv.setInt(id,"setColorFilter",color);
    }

    private static void pair(RemoteViews rv,int tens,int units,int value) {
        rv.setInt(tens,"setImageLevel",value/10);
        rv.setInt(units,"setImageLevel",value%10);
    }

    // Each tick is self-contained even if the launcher skips an intermediate update.
    void tick(RemoteViews rv,LocalDateTime now,boolean newMinute) {
        if (newMinute) {
            pair(rv,R.id.hour_tens,R.id.hour_units,now.getHour());
            pair(rv,R.id.minute_tens,R.id.minute_units,now.getMinute());
        }
        if (seconds) pair(rv,R.id.second_tens,R.id.second_units,now.getSecond());
        rv.setContentDescription(R.id.digits,now.format(seconds ? WITH_SECONDS : WITHOUT_SECONDS));
    }

    private void bindDate(RemoteViews rv,String value) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setTypeface(context.getResources().getFont(R.font.qingke_square));
        paint.setTextSize(100);
        paint.setColor(date);
        Bitmap b = Bitmap.createBitmap(124*3,27*3,Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        // Qingke Square has a 700/1000 cap height.
        canvas.translate(0,5*3);
        canvas.scale(b.getWidth()/paint.measureText(value),3*17/70f);
        canvas.drawText(value,0,70,paint);
        rv.setImageViewBitmap(R.id.date_area,b);
        rv.setContentDescription(R.id.date_area,value);
    }
}
