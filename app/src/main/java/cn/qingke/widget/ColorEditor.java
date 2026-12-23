package cn.qingke.widget;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;

final class ColorEditor extends Dialog {
    private static final int MATCH = -1, WRAP = -2;
    private static final int INK = 0xFFF4F6FF, ACCENT = 0xFFB4C9FF;
    private static final int[] PRESETS = {
            Color.WHITE, 0xFF10131B, 0xFFFFD69C, 0xFFFFA7B1, 0xFFD0BAFF, 0xFF99D4FF, 0xFF92EACE};
    private final float[] hsv = new float[3];
    private final IntConsumer preview, commit;
    private final EditText input;
    private final View chip;
    private final TextView done;
    private final Spectrum plane, hue;
    private final ImageView[] ticks = new ImageView[PRESETS.length];
    private boolean writing, ready;
    private int color;

    static String hex(int c) { return String.format(Locale.ROOT,"#%06X",c & 0xFFFFFF); }
    private int dp(float value) { return Math.round(value * getContext().getResources().getDisplayMetrics().density); }
    private GradientDrawable pill(int tint,int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radius));
        bg.setColor(tint);
        return bg;
    }
    private TextView text(String title,int size,int tint) {
        TextView t = new TextView(getContext());
        t.setTextSize(size); t.setTextColor(tint); t.setText(title);
        t.setGravity(Gravity.CENTER); t.setTypeface(Typeface.create("sans-serif-medium",0));
        return t;
    }
    private LinearLayout row() {
        LinearLayout v = new LinearLayout(getContext());
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private void add(LinearLayout parent, View view, int w, int h, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w > 0 ? dp(w) : w,
                h > 0 ? dp(h) : h, w == 0 ? 1 : 0);
        lp.topMargin = dp(top);
        parent.addView(view,lp);
    }

    ColorEditor(Activity activity,int initial,IntConsumer preview,IntConsumer commit) {
        super(activity,android.R.style.Theme_Material_NoActionBar);
        this.preview = preview;
        this.commit = commit;
        Window win = getWindow();
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setGravity(Gravity.BOTTOM);
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setCanceledOnTouchOutside(true);
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(12),dp(20),dp(20));
        body.setFocusableInTouchMode(true);
        GradientDrawable bg = pill(0xFF1C2230,0);
        float r = dp(28);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        bg.setStroke(1,0x33FFFFFF);
        body.setBackground(bg);
        ScrollView container = new ScrollView(getContext());
        container.addView(body,new ScrollView.LayoutParams(MATCH,WRAP));
        setContentView(container);
        win.setLayout(Math.min(dp(500),activity.getResources().getDisplayMetrics().widthPixels), WRAP);
        LinearLayout top = row();
        TextView cancel = text("取消",15,0xFFB8C2D6);
        cancel.setOnClickListener(v -> cancel());
        add(top,cancel,54,46,0);
        add(top,text("文字颜色",18,INK),0,46,0);
        done = text("完成",15,ACCENT);
        done.setOnClickListener(v -> save());
        add(top,done,54,46,0);
        add(body,top,MATCH,46,0);

        plane = new Spectrum(false);
        hue = new Spectrum(true);
        add(body,plane,MATCH,142,10);
        add(body,hue,MATCH,44,2);

        LinearLayout presets = row();
        for(int i=0;i<PRESETS.length;i++) {
            int c = PRESETS[i];
            FrameLayout tap = new FrameLayout(getContext());
            tap.setContentDescription(hex(c));
            tap.setOnClickListener(v -> select(c, true));
            ImageView dot = ticks[i] = new ImageView(getContext());
            GradientDrawable circle = pill(c,17); circle.setStroke(dp(1),0x38FFFFFF);
            dot.setBackground(circle); dot.setPadding(dp(6),dp(6),dp(6),dp(6));
            dot.setColorFilter(Color.luminance(c) > .4f ? 0xFF111C33 : INK);
            tap.addView(dot, new FrameLayout.LayoutParams(dp(32),dp(32),Gravity.CENTER));
            add(presets,tap,0,46,0);
        }
        add(body,presets,MATCH,46,0);
        LinearLayout bottom = row();
        LinearLayout code = row();
        code.setPadding(dp(14),0,0,0); code.setBackground(pill(0xFF101520,15));
        chip = new View(getContext());
        add(code,chip,24,24,0);
        input = new EditText(getContext());
        input.setHint("#RRGGBB"); input.setTextSize(16); input.setTypeface(Typeface.MONOSPACE);
        input.setContentDescription("六位十六进制颜色值");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setBackground(null); input.setTextColor(INK); input.setHintTextColor(0xFF9DA9C1);
        input.setSingleLine(); input.setSelectAllOnFocus(true); input.setPadding(dp(12),0,0,0);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v,action,event) -> { save(); return true; });
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable s) {
                if (writing) return;
                String digits = s.toString().trim();
                boolean valid = digits.matches("#?[0-9a-fA-F]{6}");
                done.setEnabled(valid); done.setAlpha(valid ? 1f : .4f);
                input.setTextColor(valid ? INK : 0xFFFFADAD);
                if (valid) select(Color.parseColor(digits.startsWith("#") ? digits : "#" + digits),false);
            }
        });
        add(code,input,0,MATCH,0);
        add(bottom,code,0,48,0);
        TextView reset = text("恢复默认",14,ACCENT);
        reset.setOnClickListener(v -> { commit.accept(0); dismiss(); });
        add(bottom,reset,100,48,0);
        add(body,bottom,MATCH,48,12);
        select(initial,true);
        ready = true;
    }

    private void save() {
        if (!done.isEnabled()) { input.setError("请输入 6 位颜色值，例如 #89D9FF"); return; }
        commit.accept(color);
        dismiss();
    }
    private void select(int value,boolean updateText) {
        Color.colorToHSV(value,hsv);
        display(value, updateText);
    }
    private void display(int value,boolean updateText) {
        color = value;
        if (updateText) {
            writing = true;
            input.setText(hex(value)); input.setSelection(input.length());
            writing = false;
            input.setTextColor(INK); done.setEnabled(true); done.setAlpha(1);
        }
        GradientDrawable sample = pill(value,12); sample.setStroke(dp(1),0x44FFFFFF);
        chip.setBackground(sample);
        for(int i=0;i<ticks.length;i++)
            ticks[i].setImageResource(PRESETS[i]==value ? R.drawable.ic_check : 0);
        plane.invalidate(); hue.invalidate();
        if (ready) preview.accept(value);
    }

    private final class Spectrum extends View {
        private final boolean strip;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        Spectrum(boolean strip) {
            super(ColorEditor.this.getContext()); this.strip=strip;
            setContentDescription(strip ? "色相" : "饱和度和亮度");
            setClickable(true);
        }
        @Override protected void onDraw(Canvas c) {
            float gap = dp(9);
            rect.set(gap,strip ? getHeight()/2f-dp(7) : gap,
                    getWidth()-gap,strip ? getHeight()/2f+dp(7) : getHeight()-gap);
            float x, y;
            paint.setStyle(Paint.Style.FILL);
            if(strip) {
                int[] colors = {Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED};
                paint.setShader(new LinearGradient(rect.left,0,rect.right,0,colors,null,Shader.TileMode.CLAMP));
                c.drawRoundRect(rect,dp(7),dp(7),paint);
                x = rect.left + rect.width() * hsv[0]/360f; y = rect.centerY();
            } else {
                int pure = Color.HSVToColor(new float[]{hsv[0],1,1});
                paint.setShader(new LinearGradient(rect.left,0,rect.right,0,Color.WHITE,pure,Shader.TileMode.CLAMP));
                c.drawRoundRect(rect,dp(12),dp(12),paint);
                paint.setShader(new LinearGradient(0,rect.top,0,rect.bottom,0,Color.BLACK,Shader.TileMode.CLAMP));
                c.drawRoundRect(rect,dp(12),dp(12),paint);
                x = rect.left + hsv[1] * rect.width();
                y = rect.top + (1 - hsv[2]) * rect.height();
            }
            paint.setShader(null); paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0x80000000); paint.setStrokeWidth(dp(4)); c.drawCircle(x,y,dp(7),paint);
            paint.setColor(Color.WHITE); paint.setStrokeWidth(dp(2.5f)); c.drawCircle(x,y,dp(7),paint);
        }
        private float clamp(float x) { return Math.min(1f, Math.max(0f,x)); }
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (rect.isEmpty()) return false;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_CANCEL) return true;
            if (action == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            float x = clamp((e.getX()-rect.left)/rect.width());
            if (strip) {
                hsv[0] = x * 359.99f;
                if (hsv[1] == 0) hsv[1] = .5f;
                if (hsv[2] == 0) hsv[2] = 1f;
            }
            else {
                hsv[1] = x;
                hsv[2] = 1 - clamp((e.getY()-rect.top)/rect.height());
            }
            display(Color.HSVToColor(hsv),true);
            if (action == MotionEvent.ACTION_UP) performClick();
            return true;
        }
        @Override public boolean performClick() { super.performClick(); return true; }
    }
}
