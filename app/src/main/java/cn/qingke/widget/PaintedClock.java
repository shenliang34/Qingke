package cn.qingke.widget;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.widget.RemoteViews;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Only bitmaps cross into the launcher's restricted context. Dimensions are in design units. */
final class PaintedClock {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy MM dd",Locale.ROOT);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final int hour, minute, secondary, date;
    final boolean four, seconds;

    PaintedClock(Context c,boolean four,boolean seconds,int theme,int custom) {
        this.four = four;
        this.seconds = seconds;
        paint.setTypeface(c.getResources().getFont(R.font.qingke_square));
        paint.setTextSize(100);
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
        if (four) image(rv,R.id.paint_date,DATE.format(now),date,124,27,5,17);
        tick(rv,now,true);
    }

    private static String pair(int n) { return n < 10 ? "0"+n : Integer.toString(n); }

    // Do not resend weather, artwork or even HH:mm on a seconds-only update.
    void tick(RemoteViews rv,LocalDateTime now,boolean newMinute) {
        if (newMinute) {
            String h = pair(now.getHour()), m = pair(now.getMinute());
            if (four) {
                image(rv,R.id.paint_hour,h,hour,74,62,6,51);
                image(rv,R.id.paint_minute,m,minute,50,seconds ? 35 : 62,seconds ? 5 : 13,seconds ? 27 : 37);
            } else image(rv,R.id.paint_hour,h+":"+m,hour,seconds ? 148 : 186,65,9,40);
        }
        if (seconds) {
            String s = pair(now.getSecond());
            if (four) image(rv,R.id.paint_second,s,secondary,50,27,2,20);
            else image(rv,R.id.paint_second,":"+s,secondary,41,65,29,20);
        }
    }

    private void image(RemoteViews rv,int id,String value,int color,int w,int h,int top,int height) {
        Bitmap b = Bitmap.createBitmap(w*3,h*3,Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        paint.setColor(color);
        // The tabular font has a 700/1000 cap height. Scale the advance, not the ink of
        // each pair, so a change from 11 to 12 never moves the tens digit.
        canvas.scale(3*w/paint.measureText(value),3*height/70f);
        canvas.drawText(value,0,70f*(top+height)/height,paint);
        rv.setImageViewBitmap(id,b);
        rv.setContentDescription(id,value);
    }
}
