package cn.qingke.widget;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int MATCH = -1, WRAP = -2;
    private static final int INK = 0xFFF4F6FF, MUTED = 0xFFA1ABBF, ACCENT = 0xFFB4C9FF;
    private static final int SURFACE = 0xFF1C212E, DARK = 0xFF14244A;
    private SharedPreferences prefs;
    private FrameLayout preview;
    private int cardWidth, cardHeight;
    private final FrameLayout[] frames = new FrameLayout[ClockWidget.NAMES.length];
    private final TextView[] captions = new TextView[frames.length];
    private final ImageView[] checks = new ImageView[frames.length];
    private TextView city, updated, colorText, source;
    private boolean retryLocation;
    private View swatch;
    private LinearLayout home;
    private Integer draftColor;
    private final Runnable colorPreview = this::showPreview;
    private Switch seconds;
    private boolean fetching;
    private PhoneLocation locating;
    private boolean askingPermission;
    private static final int LOCATION_REQUEST = 42;
    private AppUpdate appUpdate;
    private View updateSettings, checkUpdate, checkIcon, checkSpinner;
    private TextView checkLabel;
    private int generation;

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private Drawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x306A87CE), shape(color,radius), shape(INK,radius));
    }
    private LinearLayout box(boolean vertical) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        v.setGravity(vertical ? Gravity.START : Gravity.CENTER_VERTICAL);
        return v;
    }
    private TextView label(String text, float size, int color, boolean medium) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color);
        if (medium) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setIncludeFontPadding(false); v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private ImageView icon(int resource, int tint) {
        ImageView v = new ImageView(this); v.setImageResource(resource);
        if(tint != 0) v.setColorFilter(tint);
        return v;
    }
    private void add(LinearLayout parent, View child, int w, int h, int top, int start, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w > 0 ? dp(w) : w,h > 0 ? dp(h) : h,weight);
        lp.topMargin = dp(top); lp.setMarginStart(dp(start)); parent.addView(child,lp);
    }
    private LinearLayout row(LinearLayout parent, int res, String title) {
        LinearLayout v = box(false);
        v.setPadding(dp(13),0,dp(13),0);
        v.setBackground(ripple(0,18));
        add(v,icon(res,ACCENT),21,21,0,0,0);
        TextView name = label(title,15,INK,false);
        name.setMaxLines(1);
        name.setAutoSizeTextTypeUniformWithConfiguration(dp(10),Math.max(dp(15),Math.round(name.getTextSize())),
                1,android.util.TypedValue.COMPLEX_UNIT_PX);
        add(v,name,0,MATCH,0,9,1);
        add(parent,v,MATCH,0,0,0,1);
        return v;
    }
    private void divider(LinearLayout parent) {
        View d = new View(this); d.setBackgroundColor(0x16FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH,1);
        lp.setMargins(dp(43),0,dp(13),0); parent.addView(d,lp);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = Weather.prefs(this);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        LinearLayout appearance = box(true), controls = box(true);
        LinearLayout bar = box(false), themes = box(false);
        TextView backgrounds = label("背景风格",17,INK,true);
        TextView options = label("组件设置",17,INK,true);
        home = new LinearLayout(this) {
            private final Drawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFF1B2338, 0xFF111520, 0xFF10131B, 0xFF10131B});
            private final Rect rect = new Rect();
            private final Path mask = new Path();
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                int w = MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
                int h = MeasureSpec.getSize(heightSpec)-getPaddingTop()-getPaddingBottom();
                boolean split = w >= dp(480) && (w > h || w >= dp(760));
                boolean compact = h < dp(split ? 380 : 680);
                setOrientation(split ? HORIZONTAL : VERTICAL);
                // Reserve the footer first. Settings share the remaining space.
                LinearLayout.LayoutParams left = (LinearLayout.LayoutParams)appearance.getLayoutParams();
                LinearLayout.LayoutParams right = (LinearLayout.LayoutParams)controls.getLayoutParams();
                left.width = split ? w/2 : MATCH;
                left.height = split ? MATCH : WRAP;
                right.width = split ? 0 : MATCH;
                right.height = split ? MATCH : 0;
                int gutter = dp(split || w < dp(360) ? 12 : 18);
                int column = (split ? w/2 : w)-2*gutter;
                appearance.setPadding(gutter,dp(6),gutter,0);
                controls.setPadding(gutter,dp(6),gutter,dp(8));
                backgrounds.setVisibility(compact ? GONE : VISIBLE);
                options.setVisibility(compact ? GONE : VISIBLE);
                int available = split ? h : Math.round(h*.44f);
                int thumbs = Math.max(dp(52),Math.min(dp(88),Math.round(available*.23f)));
                themes.getLayoutParams().height = thumbs;
                int room = available - thumbs - dp(compact ? 62 : 92);
                preview.getLayoutParams().height = Math.max(1,Math.min(room, Math.min(dp(224),Math.round(column*.465f))));
                checkUpdate.getLayoutParams().height = dp(compact ? 42 : 50);
                source.getLayoutParams().height = dp(compact ? 25 : 32);
                int cityWidth = Math.max(dp(48),Math.min(dp(150),column-dp(150)));
                if (city.getMaxWidth()!=cityWidth) city.setMaxWidth(cityWidth);
                super.onMeasure(widthSpec,heightSpec);
            }
            // Leave only the preview window open to the system wallpaper, without reading it.
            @Override protected void dispatchDraw(Canvas canvas) {
                int state = canvas.save();
                if (themeIndex() == ClockWidget.CLEAR && preview.getWidth() > 0) {
                    preview.getDrawingRect(rect);
                    offsetDescendantRectToMyCoords(preview, rect);
                    mask.rewind();
                    mask.addRoundRect(rect.left,rect.top,rect.right,rect.bottom,dp(26),dp(26),Path.Direction.CW);
                    canvas.clipOutPath(mask);
                }
                background.setBounds(0,0,getWidth(),getHeight());
                background.draw(canvas);
                canvas.restoreToCount(state);
                super.dispatchDraw(canvas);
            }
        };
        home.setOnApplyWindowInsetsListener((v,insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        appearance.setGravity(Gravity.CENTER_VERTICAL);
        add(home,appearance,MATCH,WRAP,0,0,0);
        add(home,controls,MATCH,0,0,0,1);
        add(appearance,bar,MATCH,44,0,0,0);
        add(bar,label("晴刻",29,INK,true),WRAP,WRAP,0,1,0);
        TextView badge = label("4 × 2",12,0xFFCFDAF7,true);
        badge.setBackground(shape(0x1FFFFFFF,9)); badge.setGravity(Gravity.CENTER);
        add(bar,badge,49,24,0,12,0);
        add(bar,new Space(this),0,1,0,0,1);
        ImageView help = icon(R.drawable.ic_help,0xFFD5DDF1);
        help.setContentDescription("使用帮助"); help.setPadding(dp(9),dp(9),dp(9),dp(9));
        help.setBackground(ripple(0,22));
        help.setOnClickListener(v -> instructions());
        add(bar,help,42,42,0,0,0);

        preview = new FrameLayout(this);
        add(appearance,preview,MATCH,0,6,0,0);
        preview.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            float density = getResources().getDisplayMetrics().density;
            int width = Math.round((r-l)/density), height = Math.round((b-t)/density);
            if (width < 1 || height < 1 || (cardWidth == width && cardHeight == height)) return;
            cardWidth = width;
            cardHeight = height;
            preview.post(this::showPreview);
        });
        add(appearance,backgrounds,WRAP,26,4,2,0);
        add(appearance,themes,MATCH,0,6,0,0);
        for(int i = 0; i < frames.length; i++) {
            final int index = i;
            LinearLayout item = box(true); item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setOnClickListener(v -> {
                prefs.edit().putInt("theme", index).apply();
                decorate(); apply();
            });
            add(themes,item,0,MATCH,0,i == 0 ? 0 : 6,1);
            FrameLayout border = frames[i] = new FrameLayout(this);
            border.setPadding(dp(4),dp(4),dp(4),dp(4));
            add(item,border,MATCH,0,0,0,1);
            ImageView thumb = icon(ClockWidget.ART[i],0);
            thumb.setScaleType(ImageView.ScaleType.FIT_XY);
            if (i == ClockWidget.CLEAR) {
                int s = dp(8);
                Bitmap tile = Bitmap.createBitmap(10*s,8*s,Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(tile);
                canvas.drawColor(0xFF394358);
                Paint p = new Paint(); p.setColor(0xFF59657C);
                for(int y=0;y<8;y++) for (int x=y%2;x<10;x+=2)
                    canvas.drawRect(x*s,y*s,(x+1)*s,(y+1)*s,p);
                BitmapDrawable grid = new BitmapDrawable(getResources(),tile);
                thumb.setImageDrawable(grid);
            }
            thumb.setBackground(shape(SURFACE,13)); thumb.setClipToOutline(true);
            border.addView(thumb, new FrameLayout.LayoutParams(MATCH,MATCH));
            ImageView check = checks[i] = icon(R.drawable.ic_check,DARK);
            check.setBackground(shape(ACCENT,12));
            check.setPadding(dp(3),dp(3),dp(3),dp(3));
            FrameLayout.LayoutParams tick = new FrameLayout.LayoutParams(dp(19),dp(19),Gravity.END|Gravity.TOP);
            tick.topMargin = dp(6); tick.rightMargin = dp(6); border.addView(check,tick);
            captions[i] = label(ClockWidget.NAMES[i],14,MUTED,false);
            add(item,captions[i],WRAP,20,2,0,0);
        }
        add(controls,options,WRAP,26,0,2,0);
        LinearLayout settings = box(true); settings.setBackground(shape(SURFACE,22));
        add(controls,settings,MATCH,0,4,0,1);
        LinearLayout mode = row(settings,R.drawable.ic_mode,"显示模式");
        String[] modes = {"经典","四日天气"};
        TextView modeName = label(modes[ClockWidget.fourDays(prefs) ? 1 : 0],14,MUTED,false);
        add(mode,modeName,WRAP,WRAP,0,0,0);
        add(mode,icon(R.drawable.ic_next,MUTED),17,17,0,6,0);
        mode.setOnClickListener(v -> showDialogCard(new AlertDialog.Builder(this).setTitle("显示模式")
                .setSingleChoiceItems(modes,ClockWidget.fourDays(prefs) ? 1 : 0,(dialog,index) -> {
                    dialog.dismiss();
                    boolean four = index == 1;
                    if (four == ClockWidget.fourDays(prefs)) return;
                    prefs.edit().putBoolean(ClockWidget.FOUR_DAYS,four).apply();
                    modeName.setText(modes[index]);
                    apply();
                    if (prefs.contains("coords") && (fetching || Forecast.needed(prefs))) {
                        fetching = false;
                        refresh();
                    }
                }).setNegativeButton("取消",null).create()));
        divider(settings);
        LinearLayout font = row(settings,R.drawable.ic_font,"时钟字体");
        String[] faces = {"默认","方形粗体"};
        TextView face = label(faces[ClockWidget.square(prefs) ? 1 : 0],14,MUTED,false);
        add(font,face,WRAP,WRAP,0,0,0);
        add(font,icon(R.drawable.ic_next,MUTED),17,17,0,6,0);
        font.setOnClickListener(v -> {
            ArrayAdapter<String> samples = new ArrayAdapter<String>(this,android.R.layout.simple_list_item_single_choice,
                    new String[]{"12:38    " + faces[0],"12:38    " + faces[1]}) {
                @Override public View getView(int position,View reuse,ViewGroup parent) {
                    TextView item = (TextView)super.getView(position,reuse,parent);
                    item.setTypeface(position==1 ? getResources().getFont(R.font.qingke_square)
                            : Typeface.create(ClockWidget.fourDays(prefs) ? "sans-serif-black" : "sans-serif-medium",0));
                    return item;
                }
            };
            showDialogCard(new AlertDialog.Builder(this).setTitle("时钟字体")
                    .setSingleChoiceItems(samples,ClockWidget.square(prefs) ? 1 : 0,(dialog,index) -> {
                        dialog.dismiss();
                        Runnable select = () -> {
                            prefs.edit().putBoolean(ClockWidget.SQUARE,index==1)
                                    .putBoolean(ClockService.ENABLED,index==1).apply();
                            face.setText(faces[index]);
                            apply();
                        };
                        if (index==1 && !prefs.getBoolean(ClockService.ENABLED,false)) confirmClock(select);
                        else select.run();
                    }).setNegativeButton("取消",null).create());
        });
        divider(settings);
        LinearLayout color = row(settings,R.drawable.ic_type,"文字颜色");
        swatch = new View(this);
        add(color,swatch,18,18,0,0,0);
        colorText = label("",14,MUTED,false);
        add(color,colorText,WRAP,WRAP,0,8,0);
        add(color,icon(R.drawable.ic_next,MUTED),17,17,0,6,0);
        color.setOnClickListener(v -> chooseColor());
        decorate();
        divider(settings);
        LinearLayout place = row(settings,R.drawable.ic_location,"天气城市");
        city = label(Weather.city(prefs),14,MUTED,false);
        city.setMaxLines(1); city.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(place,city,WRAP,WRAP,0,0,0);
        add(place,icon(R.drawable.ic_next,MUTED),17,17,0,6,0);
        place.setOnClickListener(v -> locationOptions());
        divider(settings);
        LinearLayout time = row(settings,R.drawable.ic_clock,"显示秒数");
        seconds = new Switch(this);
        seconds.setChecked(prefs.getBoolean("seconds", true));
        seconds.setContentDescription("显示秒数");
        seconds.setThumbTintList(ColorStateList.valueOf(INK));
        seconds.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
                new int[]{0xFF799CFF,0xFF52596A}));
        seconds.setOnCheckedChangeListener((v,on) -> {
            prefs.edit().putBoolean("seconds",on).apply(); apply();
        });
        add(time,seconds,WRAP,WRAP,0,0,0);
        time.setOnClickListener(v -> seconds.toggle());
        divider(settings);
        LinearLayout status = row(settings,R.drawable.ic_weather,"天气更新");
        updated = label("",13,MUTED,false);
        add(status,updated,WRAP,WRAP,0,0,0);
        add(status,icon(R.drawable.ic_refresh,ACCENT),18,18,0,9,0);
        status.setOnClickListener(v -> {
            if (retryLocation || Weather.automatic(prefs) || !prefs.contains("coords")) useLocation();
            else refresh();
        });
        divider(settings);
        appUpdate = new AppUpdate(this,state);
        LinearLayout update = row(settings,R.drawable.ic_update,"更新设置");
        updateSettings = update;
        add(update,label(appUpdate.version(),13,MUTED,false),WRAP,WRAP,0,0,0);
        add(update,icon(R.drawable.ic_next,MUTED),17,17,0,6,0);
        update.setOnClickListener(v -> appUpdate.options());
        source = label("",12,0xFF939DB4,false);
        source.setOnClickListener(v -> {
            try { startActivity(prefs.contains("miCity") ? ClockWidget.weatherIntent(this) :
                    new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))); }
            catch (ActivityNotFoundException ignored) { instructions(); }
        });
        add(controls,source,WRAP,0,0,4,0);
        LinearLayout check = box(false);
        checkUpdate = check;
        check.setGravity(Gravity.CENTER);
        check.setBackground(ripple(ACCENT,28));
        check.setOnClickListener(v -> appUpdate.check());
        checkIcon = icon(R.drawable.ic_refresh,DARK);
        ProgressBar spinner = new ProgressBar(this,null,android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(DARK));
        checkSpinner = spinner;
        checkLabel = label("",17,DARK,true);
        add(check,checkIcon,21,21,0,0,0);
        add(check,spinner,21,21,0,0,0);
        add(check,checkLabel,WRAP,WRAP,0,8,0);
        add(controls,check,MATCH,0,0,0,0);
        setUpdateProgress(null);
        setContentView(home);
    }

    void setUpdateProgress(String message) {
        boolean busy = message != null;
        updateSettings.setEnabled(!busy);
        checkUpdate.setEnabled(!busy);
        checkIcon.setVisibility(busy ? View.GONE : View.VISIBLE);
        checkSpinner.setVisibility(busy ? View.VISIBLE : View.GONE);
        checkLabel.setText(busy ? message : "检查更新");
    }

    private int themeIndex() { return prefs.getInt("theme",0); }
    private void chooseColor() {
        int theme = themeIndex();
        String key = ClockWidget.colorKey(theme);
        ColorEditor editor = new ColorEditor(this, prefs.getInt(key,ClockWidget.MAIN[theme]),
                color -> {
                    draftColor = color;
                    if (ClockWidget.fourDays(prefs)) {
                        preview.removeCallbacks(colorPreview);
                        preview.postOnAnimation(colorPreview);
                    } else if (color == 0) showPreview();
                    else for (int id : new int[]{R.id.time,R.id.seconds,R.id.date,R.id.temp,R.id.weather_text}) {
                        TextView text = preview.findViewById(id);
                        if (text != null) text.setTextColor(color);
                    }
                },
                color -> {
                    if (color != 0 && draftColor == null) return;
                    if (color == 0) prefs.edit().remove(key).apply();
                    else prefs.edit().putInt(key,color).apply();
                    decorate();
                    updateWidgets();
                });
        editor.setOnDismissListener(d -> { preview.removeCallbacks(colorPreview); draftColor = null; showPreview(); });
        editor.show();
    }
    private void decorate() {
        int theme = themeIndex();
        int color = prefs.getInt(ClockWidget.colorKey(theme),0);
        GradientDrawable dot = shape(color == 0 ? ClockWidget.MAIN[theme] : color,10);
        dot.setStroke(dp(1),0x55FFFFFF);
        swatch.setBackground(dot);
        colorText.setText(color == 0 ? "主题默认" : ColorEditor.hex(color));
        home.invalidate();
        for (int i=0; i<frames.length; i++) {
            boolean chosen = i == theme;
            GradientDrawable d = shape(0,17);
            if (chosen) d.setStroke(dp(2),ACCENT);
            frames[i].setBackground(d);
            checks[i].setVisibility(chosen ? View.VISIBLE : View.GONE);
            captions[i].setTextColor(chosen ? ACCENT : MUTED);
            ((View)frames[i].getParent()).setSelected(chosen);
        }
    }
    private void showPreview() {
        if (cardWidth == 0) return;
        RemoteViews rv = draftColor == null ? ClockWidget.render(this,cardWidth,cardHeight,false)
                : ClockWidget.render(this,cardWidth,cardHeight,false,themeIndex(),draftColor);
        preview.removeAllViews();
        View root = rv.apply(this,preview);
        root.setOnClickListener(null);
        preview.addView(root, new FrameLayout.LayoutParams(MATCH,MATCH));
    }
    private void updateWidgets() {
        ClockWidget.updateAll(this);
        ClockService.sync(this);
    }
    private void apply() { showPreview(); updateWidgets(); }
    private void confirmClock(Runnable enable) {
        showDialogCard(new AlertDialog.Builder(this).setTitle("启用方形时钟？")
                .setMessage("为避免桌面替换字体，晴刻会自行绘制数字。有桌面组件时将运行前台服务并发送持续通知。解锁亮屏时每秒刷新，可能增加耗电；关闭秒数后每分钟刷新，熄屏暂停。切回默认字体可关闭服务。")
                .setPositiveButton("启用",(d,w) -> enable.run()).setNegativeButton("取消",null).create());
    }
    private void instructions() {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("把晴刻放到桌面")
                .setMessage("长按桌面空白处，打开「添加小部件」，找到「晴刻」并拖到桌面。小米手机可在「安卓小部件」列表中查找。请预留 4 × 2 格空间。\n\n点时间打开闹钟，点公历或农历打开日历，点天气打开小米天气，点组件空白处打开晴刻。小米天气的城市由天气应用管理。\n\n在「显示模式」切换经典和四日天气。选择「透明」可直接显示在壁纸上。各主题可单独设置文字颜色，所有晴刻组件共用设置。")
                .setPositiveButton("知道了",null).create();
        showDialogCard(dialog);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        appUpdate.onResult(request,result,data);
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        appUpdate.save(out);
    }
    void showDialogCard(AlertDialog dialog) {
        dialog.getWindow().setBackgroundDrawable(shape(SURFACE,24));
        dialog.show();
        int width = getResources().getDisplayMetrics().widthPixels;
        dialog.getWindow().setLayout(Math.min(dp(420),width - dp(40)),WRAP);
    }
    private void status() {
        boolean mi = prefs.contains("miCity");
        source.setText(mi ? "天气数据来自小米天气" : "天气数据来自 Open-Meteo");
        String prefix = mi ? "小米天气 · " : (Weather.automatic(prefs) ? "定位 · " : "");
        city.setText(prefix + Weather.displayCity(prefs));
        long when = prefs.getLong("updated",0);
        updated.setText(when == 0 ? "点击刷新" : (Weather.expired(prefs) ? "已过期" :
                new SimpleDateFormat("HH:mm",Locale.CHINA).format(new Date(when)) + " 已更新"));
    }
    @Override public void onResume() {
        super.onResume();
        if (ClockWidget.square(prefs)) {
            if (!prefs.contains(ClockService.ENABLED)) {
                // Existing square-font users have not opted in to a foreground service.
                prefs.edit().putBoolean(ClockService.ENABLED,false).apply();
                confirmClock(() -> {
                    prefs.edit().putBoolean(ClockService.ENABLED,true).apply();
                    updateWidgets();
                });
            } else if (!ClockService.painting()) ClockService.sync(this);
        }
        if (askingPermission || locating != null || fetching) return;
        status(); showPreview();
        if (!prefs.getBoolean("locationOffered",false)) {
            prefs.edit().putBoolean("locationOffered",true).apply();
            useLocation();
        } else if ((prefs.getBoolean("pendingLocation",false) ||
                (Weather.automatic(prefs) && PhoneLocation.due(prefs))) && PhoneLocation.permission(this)
                && PhoneLocation.enabled(this)) {
            locate();
        } else if (prefs.contains("coords") && (Forecast.needed(prefs)
                || System.currentTimeMillis() - prefs.getLong("updated",0) > Weather.HOUR / 2)) {
            refresh();
        }
    }
    @Override protected void onStop() {
        if (locating != null) { locating.stop(); locating = null; }
        super.onStop();
    }
    private void locationOptions() {
        String detail = prefs.getString("region","");
        String title = Weather.automatic(prefs) && !detail.isEmpty() ? detail : "天气城市";
        String[] options = {"使用当前位置", "手动选择城市"};
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
            .setItems(options,(d,index) -> {
                if (index == 0) useLocation(); else chooseCity();
            }).setNegativeButton("取消",null).create();
        showDialogCard(dialog);
    }
    private void useLocation() {
        if (askingPermission || locating != null) return;
        prefs.edit().putBoolean("pendingLocation",true).apply();
        if (!PhoneLocation.permission(this)) {
            askingPermission = true;
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION},LOCATION_REQUEST);
            return;
        }
        locate();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(code,permissions,grants);
        if (code != LOCATION_REQUEST) return;
        askingPermission=false;
        if (PhoneLocation.permission(this)) locate();
        else if (!isFinishing()) {
            status();
            AlertDialog d = new AlertDialog.Builder(this).setTitle("未开启定位")
                .setMessage("允许使用大致位置后，晴刻可以显示所在区县的天气。你也可以保留手动选择的城市。")
                .setPositiveButton("应用设置",(a,i) -> startActivity(new Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))))
                .setNeutralButton("手动选城市",(a,i) -> chooseCity()).setNegativeButton("取消",null).create();
            showDialogCard(d);
        }
    }
    private void locate() {
        if (locating != null) return;
        if (!PhoneLocation.enabled(this)) {
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle("手机定位已关闭")
                .setMessage("请打开系统定位后再试，或手动选择天气城市。")
                .setPositiveButton("定位设置",(d,i) -> startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .setNegativeButton("取消",null).create();
            showDialogCard(dialog);
            return;
        }
        generation++; fetching = false;
        city.setText("正在定位…");
        updated.setText("获取位置中");
        locating = new PhoneLocation(this, place -> {
            locating=null;
            if (isDestroyed() || isFinishing()) return;
            if (place == null) {
                retryLocation = true;
                status();
                updated.setText("定位失败，点此重试");
                Toast.makeText(this,"暂时无法定位，已保留原城市。可在「天气城市」中重试。",Toast.LENGTH_SHORT).show();
                return;
            }
            retryLocation = false;
            Weather.select(this,place,true);
            status(); showPreview(); refresh();
        });
        locating.start(10000);
    }
    private void refresh() {
        if (fetching) return;
        int task = ++generation;
        fetching = true; updated.setText("更新中…");
        Weather.refresh(this,ok -> {
            if (isDestroyed() || task != generation) return;
            fetching = false;
            showPreview();
            if (ok) status();
            else updated.setText(Weather.expired(prefs) ? "失败，点此重试" : "暂用上次数据");
        });
    }
    private void chooseCity() {
        LinearLayout box = box(true); box.setPadding(dp(22),dp(14),dp(22),0);
        EditText field = new EditText(this);
        field.setSingleLine(); field.setHint("输入城市名，例如上海");
        field.setTextSize(16); field.setTextColor(INK); field.setHintTextColor(MUTED);
        field.setBackground(shape(0xFF101520,14)); field.setPadding(dp(14),0,dp(14),0);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        add(box,field,MATCH,50,0,0,0);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("天气城市").setView(box)
                .setNegativeButton("取消",null).setPositiveButton("搜索",null).create();
        dialog.setOnShowListener(d -> {
            View btn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            btn.setOnClickListener(v -> {
                String name = field.getText().toString().trim();
                if (name.isEmpty()) { field.setError("请输入城市名"); return; }
                btn.setEnabled(false); field.setEnabled(false);
                dialog.setTitle("正在搜索…");
                Weather.search(name, places -> {
                    if (!dialog.isShowing() || isDestroyed()) return;
                    btn.setEnabled(true); field.setEnabled(true); dialog.setTitle("天气城市");
                    if (places == null || places.isEmpty()) {
                        field.setError(places == null ? "网络不可用，请稍后再试" : "没有找到该城市，请试试其他名称");
                        field.requestFocus(); return;
                    }
                    dialog.dismiss();
                    BaseAdapter adapter = new BaseAdapter() {
                        public int getCount() { return places.size(); }
                        public Object getItem(int i) { return places.get(i); }
                        public long getItemId(int i) { return i; }
                        public View getView(int i, View recycled, ViewGroup parent) {
                            Weather.Place place = places.get(i);
                            LinearLayout row = box(false);
                            row.setPadding(dp(24),dp(13),dp(20),dp(13));
                            add(row,icon(R.drawable.ic_location,ACCENT),19,19,0,0,0);
                            LinearLayout texts = box(true);
                            add(texts,label(place.name,16,INK,true),MATCH,WRAP,0,0,0);
                            if (!place.region.isEmpty())
                                add(texts,label(place.region,13,MUTED,false),MATCH,WRAP,4,0,0);
                            add(row,texts,0,WRAP,0,13,1);
                            add(row,icon(R.drawable.ic_next,MUTED),16,16,0,0,0);
                            return row;
                        }
                    };
                    AlertDialog results = new AlertDialog.Builder(this).setTitle("选择城市").setAdapter(adapter,(a,i) -> {
                        Weather.Place chosen = places.get(i);
                        if (locating != null) { locating.stop(); locating=null; }
                        retryLocation = false;
                        Weather.select(this,chosen,false);
                        fetching = false; status(); showPreview(); refresh();
                    }).setNegativeButton("取消", null).create();
                    showDialogCard(results);
                });
            });
            field.setOnEditorActionListener((v,action,event) -> { btn.performClick(); return true; });
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        field.requestFocus();
        showDialogCard(dialog);
    }
}
