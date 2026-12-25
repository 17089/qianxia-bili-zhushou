package com.qxblzs.qianxia7;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 千夏比例助手 · 千夏喵主题界面（v2.1）
 * 布局参考 SukiSU 管理器：顶部图标栏 + 千夏喵~ 大标题 + 千夏横幅 + 双数字统计卡 + 信息行卡片 + 底部悬浮胶囊导航。
 * 点按有缩放回弹动画，页面切换有淡入上移动画。
 * 功能逻辑（读写配置、档位、目标游戏、Hook 参数）保持不变。
 */
public class MainActivity extends Activity {

    static final int[][] MODES = {
            {1440, 1080}, {1920, 1080}, {1920, 1200}, {1920, 1440},
            {2560, 1440}, {2088, 1440}, {1080, 1080}, {2560, 1920},
            {1580, 1080}, {2477, 2064}, {1220, 2712}
    };
    static final String[] MODE_NAMES = {
            "4:3 流畅 · 1440x1080（最省电，推荐）",
            "16:9 (1920x1080)",
            "16:10 (1920x1200)",
            "4:3 均衡 · 1920x1440（三角洲用这个）",
            "16:9 2K (2560x1440)",
            "16:9 窄屏 (2088x1440)",
            "1:1 (1080x1080)",
            "4:3 高清 · 2560x1920（最清晰，最吃性能）",
            "3:2 (1580x1080)",
            "1.2:1 (2477x2064)",
            "原生 (1220x2712)"
    };

    static final String[] TARGET_KEYS = {"default", "com.tencent.tmgp.dfm", "com.tencent.tmgp.pubgmhd",
            "com.tencent.tmgp.codev", "com.tencent.tmgp.cod"};
    static final String[] TARGET_NAMES = {
            "默认（没有单独设置的游戏都按它）",
            "三角洲行动 (com.tencent.tmgp.dfm)",
            "和平精英 (com.tencent.tmgp.pubgmhd)",
            "无畏契约 (com.tencent.tmgp.codev)",
            "使命召唤手游 (com.tencent.tmgp.cod)"
    };

    // 配色
    private static final int BG = 0xFF0B0F18;
    private static final int CARD = 0xCC141A24;
    private static final int CARD_STROKE = 0x33FFFFFF;
    private static final int TEXT = 0xFFF2F5FA;
    private static final int SUB = 0xFFB9C2D4;
    private static final int ACCENT = 0xFF5ED6A6;
    private static final int ON_ACCENT = 0xFF0B1F17;
    private static final int RADIO_OFF = 0xFF8A94A8;

    private static final int PAGE_MAIN = 0;
    private static final int PAGE_RATIO = 1;
    private static final int PAGE_STATUS = 2;
    private static final int PAGE_HELP = 3;
    private static final int PAGE_GALLERY = 4;
    private static final int PAGE_SETTINGS = 5;

    private TextView status;
    private TextView infoDefault, infoDfm, infoPubg, infoCodev;
    private FrameLayout rootContainer;
    private View fullscreenOverlay;
    private View[] pages;
    private LinearLayout[] navItems;
    private TextView[] navIcons;
    private TextView[] navLabels;
    private int currentPage = PAGE_MAIN;

    // 设置项
    private boolean floatMode = false;   // 悬浮按钮模式（关闭 = 底部正常按钮）
    private boolean glassMode = false;   // 液态玻璃效果
    private String runMode = "root_lsp"; // 运行模式: root_lsp = ROOT+LSP, shizuku = Shizuku（adb）
    private FrameLayout navBar;
    private View navDroplet;
    private boolean navDragging;
    private int navDragIdx = -1;
    private View floatButton;
    private LinearLayout floatMenu;
    private FrameLayout contentContainer;
    private FrameLayout.LayoutParams contentParams;

    private static final String[] TAB_ICONS = {"⌂", "◈", "◎", "?", "⚙"};
    private static final String[] TAB_NAMES = {"主页喵~", "比例喵~", "状态喵~", "帮助喵~", "设置喵~"};
    /** 导航第 i 项对应的页面（第 5 项“设置”是 PAGE_SETTINGS，不是美图） */
    private static final int[] NAV_PAGES = {PAGE_MAIN, PAGE_RATIO, PAGE_STATUS, PAGE_HELP, PAGE_SETTINGS};

    static final String[] GAME_PKGS = {
            "com.tencent.tmgp.dfm", "com.tencent.tmgp.pubgmhd", "com.tencent.tmgp.codev",
            "com.tencent.tmgp.cod"};
    static final String[] GAME_NAMES = {"三角洲行动", "和平精英", "无畏契约", "使命召唤手游"};

    private String launchPkg;
    private Button launchButton;
    private TextView refreshIconView;
    private View launchDock;
    private ImageView launchDockIcon;
    private LinearLayout launchPanel;
    private MediaPlayer taoyanPlayer;
    private MediaPlayer cialloPlayer;
    private ValueAnimator voiceFade;
    private long lastVoiceClick;
    private boolean nextIsTaoyan = true;
    private Bitmap bgBitmap;
    private FrameLayout navWrap, floatMenuWrap, launchDockWrap, launchPanelWrap;
    private View floatButtonWrap;
    private java.util.List<String> visibleGames = new java.util.ArrayList<String>();
    private java.util.List<String> lspScope = null;
    private RadioGroup launchGroupView;
    private View disclaimerOverlay;
    private View captchaInputOverlay;
    private View warmTipOverlay;
    private CaptchaView captchaView;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int res(String name, String type) {
        return getResources().getIdentifier(name, type, getPackageName());
    }

    private GradientDrawable bg(int color, float radius, int strokeColor, int strokeWidth) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp((int) radius));
        if (strokeWidth > 0) d.setStroke(dp(strokeWidth), strokeColor);
        return d;
    }

    private GradientDrawable glassBg(float radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66FFFFFF, 0x2AFFFFFF, 0x18FFFFFF});
        d.setCornerRadius(dp((int) radius));
        d.setStroke(dp(1), 0x77FFFFFF);
        return d;
    }

    /** 偏暗的玻璃底，给浮层用，保证文字看得清 */
    private GradientDrawable glassDarkBg(float radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF01E2534, 0xE0141A26, 0xD80F141E});
        d.setCornerRadius(dp((int) radius));
        d.setStroke(dp(1), 0x88FFFFFF);
        return d;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        c.setPadding(p, p, p, p);
        c.setBackground(glassMode ? glassBg(18) : bg(CARD, 18, CARD_STROKE, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView sectionTitle(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(ACCENT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, 0, 0, dp(6));
        return tv;
    }

    private TextView body(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setLineSpacing(dp(3), 1f);
        return tv;
    }

    private RadioButton radio(String text, int id) {
        RadioButton rb = new RadioButton(this);
        rb.setId(id);
        rb.setText(text);
        rb.setTextColor(TEXT);
        rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        rb.setPadding(0, dp(6), 0, dp(6));
        int[][] states = new int[][]{
                {android.R.attr.state_checked},
                {-android.R.attr.state_checked}
        };
        rb.setButtonTintList(new ColorStateList(states, new int[]{ACCENT, RADIO_OFF}));
        return rb;
    }

    private Button primaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(glassMode ? 0xFFFFFFFF : ON_ACCENT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(glassMode ? glassBg(14) : bg(ACCENT, 14, 0, 0));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }

    private Button ghostButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(glassMode ? 0xFFFFFFFF : ACCENT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setBackground(glassMode ? glassBg(14) : bg(0x00000000, 14, ACCENT, 1));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }

    private ImageView roundedImage(String resName, int heightDp, int radiusDp, int bottomMarginDp) {
        int id = res(resName, "drawable");
        ImageView iv = new ImageView(this);
        if (id > 0) iv.setImageResource(id);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(bg(CARD, radiusDp, CARD_STROKE, 1));
        iv.setClipToOutline(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(heightDp));
        lp.bottomMargin = dp(bottomMarginDp);
        iv.setLayoutParams(lp);
        return iv;
    }

    private ImageView circleImage(String resName, int sizeDp) {
        ImageView iv = new ImageView(this);
        int id = res(resName, "drawable");
        if (id > 0) iv.setImageResource(id);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(CARD);
        oval.setStroke(dp(1), CARD_STROKE);
        iv.setBackground(oval);
        iv.setClipToOutline(true);
        return iv;
    }

    private ScrollView scrollPage() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad + dp(4), pad, pad + dp(120));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        sv.setTag(root);
        return sv;
    }

    private LinearLayout rootOf(ScrollView sv) {
        return (LinearLayout) sv.getTag();
    }

    // ------------------------------------------------------------ 动画

    /** 带水波纹的圆角背景 */
    private RippleDrawable rippleBg(int color, float radius, int strokeColor, int strokeWidth) {
        GradientDrawable content = bg(color, radius, strokeColor, strokeWidth);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    /**
     * 角点回弹动画：
     * 1) 按下：以左下角为支点缩到 0.90（85ms 减速）
     * 2) 松手：从该角弹出去到 1.06 并向右上偏一点（170ms）
     * 3) 回弹：把支点换到右上角，从弹出去的那个右上角 Overshoot 回 1.0（420ms）
     */
    private void pressAndRun(final View v, final Runnable action) {
        v.animate().cancel();
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setPivotX(0f);
        v.setPivotY(v.getHeight());
        v.animate()
                .scaleX(0.90f).scaleY(0.90f)
                .setDuration(85)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        action.run();
                        v.setPivotX(0f);
                        v.setPivotY(v.getHeight());
                        v.animate()
                                .scaleX(1.06f).scaleY(1.06f)
                                .translationX(dp(3)).translationY(-dp(3))
                                .setDuration(170)
                                .setInterpolator(new DecelerateInterpolator())
                                .withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        // 支点换到右上角，补偿一下位置避免跳变
                                        float s = v.getScaleX();
                                        float p1x = 0f, p1y = v.getHeight();
                                        float p2x = v.getWidth(), p2y = 0f;
                                        v.setTranslationX(v.getTranslationX() + (p1x - p2x) * (1f - s));
                                        v.setTranslationY(v.getTranslationY() + (p1y - p2y) * (1f - s));
                                        v.setPivotX(p2x);
                                        v.setPivotY(p2y);
                                        v.animate()
                                                .scaleX(1f).scaleY(1f)
                                                .translationX(0f).translationY(0f)
                                                .setDuration(420)
                                                .setInterpolator(new OvershootInterpolator(2.3f))
                                                .start();
                                    }
                                }).start();
                    }
                }).start();
    }

    private void bindPress(final View v, final Runnable action) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                pressAndRun(view, action);
            }
        });
    }

    /** 图片“压缩”效果：横向略微撑开、纵向压扁，再带过冲回弹。 */
    private void squishEffect(final View v) {
        v.animate().cancel();
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        v.animate()
                .scaleX(1.05f).scaleY(0.82f)
                .setDuration(90)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        v.animate()
                                .scaleX(1f).scaleY(1f)
                                .setDuration(430)
                                .setInterpolator(new OvershootInterpolator(2.4f))
                                .start();
                    }
                }).start();
    }

    /**
     * 点一次播『讨厌』，再点播『ciallo』，交替循环。
     * 两个声音各自单实例复用；切换前把另一个暂停归零；当前声音 0→1 淡入（280ms），连点 150ms 防抖。
     */
    private void playNextVoice() {
        try {
            long now = System.currentTimeMillis();
            if (now - lastVoiceClick < 150) return;
            lastVoiceClick = now;

            boolean taoyan = nextIsTaoyan;
            nextIsTaoyan = !nextIsTaoyan;

            MediaPlayer player = taoyan ? taoyanPlayer : cialloPlayer;
            if (player == null) {
                int id = res(taoyan ? "taoyan" : "ciallo", "raw");
                if (id == 0) return;
                player = MediaPlayer.create(this, id);
                if (player == null) return;
                player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    @Override
                    public void onCompletion(MediaPlayer mp) {
                        try { mp.seekTo(0); } catch (Throwable ignored) {}
                    }
                });
                if (taoyan) taoyanPlayer = player; else cialloPlayer = player;
            }

            // 把另一个声音停掉，避免叠音
            MediaPlayer other = taoyan ? cialloPlayer : taoyanPlayer;
            if (other != null) {
                try {
                    if (other.isPlaying()) {
                        other.setVolume(0f, 0f);
                        other.pause();
                        other.seekTo(0);
                    }
                } catch (Throwable ignored) {}
            }

            if (voiceFade != null) {
                voiceFade.cancel();
                voiceFade = null;
            }
            player.setVolume(0f, 0f);
            player.seekTo(0);
            player.start();

            final MediaPlayer cur = player;
            voiceFade = ValueAnimator.ofFloat(0f, 1f);
            voiceFade.setDuration(280);
            voiceFade.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    float v = (Float) animation.getAnimatedValue();
                    try { cur.setVolume(v, v); } catch (Throwable ignored) {}
                }
            });
            voiceFade.start();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        if (voiceFade != null) {
            voiceFade.cancel();
            voiceFade = null;
        }
        if (taoyanPlayer != null) {
            try { taoyanPlayer.release(); } catch (Throwable ignored) {}
            taoyanPlayer = null;
        }
        if (cialloPlayer != null) {
            try { cialloPlayer.release(); } catch (Throwable ignored) {}
            cialloPlayer = null;
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------ 通用组件

    private LinearLayout subHeader(String title) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(2), dp(4), dp(2), dp(14));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, 0);
        t.setShadowLayer(5f, 0f, 1f, 0xCC000000);
        h.addView(t);
        return h;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(2);
        v.setLayoutParams(lp);
        return v;
    }

    /** 信息行：左标签 + 右值，可点击。 */
    private View infoRow(String label, TextView valueView, final int page) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(12), dp(4), dp(12));
        row.setBackground(rippleBg(0x00000000, 12, 0, 0));

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(TEXT);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));

        valueView.setTextColor(SUB);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        valueView.setTypeface(Typeface.MONOSPACE);
        valueView.setGravity(Gravity.END);
        row.addView(valueView);

        if (page >= 0) {
            bindPress(row, new Runnable() {
                @Override
                public void run() {
                    showPage(page);
                }
            });
        }
        return row;
    }

    // ------------------------------------------------------------ 生命周期

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences sp = getSharedPreferences("config", MODE_PRIVATE);
        floatMode = sp.getBoolean("floatButton", false);
        glassMode = sp.getBoolean("glass", false);
        runMode = sp.getString("runMode", "root_lsp");
        try { RatioConfig.setShizukuMode(!"root_lsp".equals(runMode)); } catch (Throwable ignored) {}
        if (getIntent() != null) {
            if (getIntent().hasExtra("float")) floatMode = getIntent().getBooleanExtra("float", false);
            if (getIntent().hasExtra("glass")) glassMode = getIntent().getBooleanExtra("glass", false);
            // 调试用的 extras 只生效一次，清掉，避免 recreate() 后又被重新应用（导致开关关不掉）
            getIntent().removeExtra("float");
            getIntent().removeExtra("glass");
        }
        launchPkg = sp.getString("launchPkg", null);
        if (launchPkg == null || !isInstalled(launchPkg)) launchPkg = pickDefaultGame();

        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        rootContainer = root;

        // 全屏千夏背景
        ImageView bgv = new ImageView(this);
        int bgId = res("bg_chinatsu", "drawable");
        if (bgId > 0) bgv.setImageResource(bgId);
        bgv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(bgv, new FrameLayout.LayoutParams(-1, -1));
        if (LiquidGlassView.isSupported() && bgId > 0) {
            try { bgBitmap = BitmapFactory.decodeResource(getResources(), bgId); } catch (Throwable ignored) {}
        }

        // 深色渐变遮罩
        View scrim = new View(this);
        GradientDrawable sg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD90B0F18, 0xB80B0F18, 0xEB0B0F18});
        scrim.setBackground(sg);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        // 页面容器
        contentContainer = new FrameLayout(this);
        contentParams = new FrameLayout.LayoutParams(-1, -1);
        contentParams.bottomMargin = 0;
        root.addView(contentContainer, contentParams);

        computeVisibleGames();
        pages = new View[6];
        pages[PAGE_MAIN] = buildMain(sp);
        pages[PAGE_RATIO] = buildRatio(sp);
        pages[PAGE_STATUS] = buildStatus();
        pages[PAGE_HELP] = buildHelp();
        pages[PAGE_GALLERY] = buildGallery();
        pages[PAGE_SETTINGS] = buildSettings(sp);
        for (View p : pages) {
            contentContainer.addView(p, new FrameLayout.LayoutParams(-1, -1));
            p.setVisibility(View.GONE);
        }

        // 底部正常按钮导航
        navBar = buildNav();
        applyNavStyle();
        navWrap = wrapGlass(navBar, 28, 14, 0.05f);
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(-1, dp(66), Gravity.BOTTOM);
        nlp.leftMargin = dp(18);
        nlp.rightMargin = dp(18);
        nlp.bottomMargin = dp(16);
        root.addView(navWrap, nlp);

        // 悬浮按钮 + 悬浮菜单（最上层，左下角）
        floatButton = buildFloatButton();
        floatButtonWrap = buildGlassCircleWrap(floatButton);
        FrameLayout.LayoutParams fbp = new FrameLayout.LayoutParams(dp(66), dp(66), Gravity.BOTTOM | Gravity.START);
        fbp.leftMargin = dp(16);
        fbp.bottomMargin = dp(26);
        root.addView(floatButtonWrap, fbp);

        floatMenu = buildFloatMenu();
        floatMenuWrap = wrapGlass(floatMenu, 20, 12, 0.05f);
        FrameLayout.LayoutParams fmp = new FrameLayout.LayoutParams(dp(210), -2, Gravity.BOTTOM | Gravity.START);
        fmp.leftMargin = dp(18);
        fmp.bottomMargin = dp(96);
        root.addView(floatMenuWrap, fmp);

        // 右下角启动按钮（显示当前选中游戏图标，点一下打开选游戏面板）
        launchDock = buildLaunchDock();
        launchDockWrap = wrapGlass(launchDock, 29, 10, 0.06f);
        FrameLayout.LayoutParams ldp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        ldp.rightMargin = dp(18);
        ldp.bottomMargin = dp(26);
        root.addView(launchDockWrap, ldp);

        launchPanel = buildLaunchPanel();
        launchPanelWrap = wrapGlass(launchPanel, 20, 12, 0.05f);
        FrameLayout.LayoutParams lpp = new FrameLayout.LayoutParams(dp(236), -2, Gravity.BOTTOM | Gravity.END);
        lpp.rightMargin = dp(18);
        lpp.bottomMargin = dp(94);
        root.addView(launchPanelWrap, lpp);

        applyFloatMode();
        updateLaunchButton();
        loadLspScopeAsync();

        setContentView(root);
        int start;
        if (savedInstanceState != null && savedInstanceState.containsKey("page")) {
            start = savedInstanceState.getInt("page", 0);
        } else {
            start = getIntent() != null ? getIntent().getIntExtra("tab", 0) : 0;
        }
        if (start < 0 || start > 5) start = 0;
        showPage(start);
        if (getIntent() != null && getIntent().getBooleanExtra("zoom", false)) {
            showFullscreen("chinatsu_music");
        }
        if (getIntent() != null && getIntent().getBooleanExtra("panel", false)) {
            toggleLaunchPanel();
        }
        if (getIntent() != null && getIntent().getBooleanExtra("menu", false)) {
            toggleFloatMenu();
        }
        maybeShowDisclaimer();
        boolean launchExtra = getIntent() != null && getIntent().hasExtra("launch");
        // 上次启动无畏契约留下的 4:3 显示覆盖：只有无畏契约进程确实不在时才恢复（避免启动流程中误重置）
        if (!launchExtra && getSharedPreferences("config", MODE_PRIVATE).getBoolean("wm_override", false)) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "pidof com.tencent.tmgp.codev"});
                        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
                        String line = r.readLine();
                        r.close();
                        p.waitFor();
                        if (line == null || line.trim().length() == 0) {
                            resetCodevDisplay();
                        }
                    } catch (Throwable ignored) {
                        resetCodevDisplay();
                    }
                }
            }).start();
        }
        // 调试：--es launch com.tencent.tmgp.codev 直接走启动流程
        if (launchExtra) {
            String p = getIntent().getStringExtra("launch");
            getIntent().removeExtra("launch");
            if (p != null && p.length() > 0) {
                launchPkg = p;
                getSharedPreferences("config", MODE_PRIVATE).edit().putString("launchPkg", p).apply();
                updateLaunchButton();
                launchSelectedGame();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("page", currentPage);
    }

    @Override
    public void onBackPressed() {
        if (captchaInputOverlay != null) {
            rootContainer.removeView(captchaInputOverlay);
            captchaInputOverlay = null;
            return;
        }
        if (disclaimerOverlay != null) {
            // 免责声明必须明确点「同意并继续」或「不同意」
            return;
        }
        if (fullscreenOverlay != null) {
            closeFullscreen();
            return;
        }
        if (currentPage != PAGE_MAIN) {
            showPage(PAGE_MAIN);
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------ 免责声明 + 验证码

    private void maybeShowDisclaimer() {
        SharedPreferences sp = getSharedPreferences("config", MODE_PRIVATE);
        boolean force = getIntent() != null && getIntent().getBooleanExtra("disclaimer", false);
        boolean captchaInput = getIntent() != null && getIntent().getBooleanExtra("captchainput", false);
        if (getIntent() != null) {
            getIntent().removeExtra("disclaimer");
            getIntent().removeExtra("captchainput");
        }
        if (!force && sp.getBoolean("disclaimer_agreed", false)) return;
        showDisclaimer();
        if (captchaInput) {
            showCaptchaInput();
        }
    }

    private void showDisclaimer() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xCC000000);
        overlay.setClickable(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView title = new TextView(this);
        title.setText("千夏喵~ 先看完再点哦");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, dp(8));
        content.addView(title);

        ScrollView scroll = new ScrollView(this);
        TextView bodyTv = new TextView(this);
        bodyTv.setText("本助手是用 LSPosed 注入游戏进程来实现 4:3 无黑边和触摸校正的，属于非官方修改喵。\n"
                + "可能违反游戏协议，导致封号、冻结、掉帧、闪退之类的后果——封号了不要找千夏喵，全部由使用者自己承担喵。\n"
                + "氪金大号请不要用，先用小号测试；不要拿去商业、代练、外挂或倒卖喵。\n"
                + "点「同意并继续」就表示你看完并且接受了，不同意的话就卸载吧喵~\n"
                + "软件仅供学习，请在24小时内删除。\n\n"
                + "温馨提示：请单Root权限和adb权限的人在使用比例前，请提前登入好游戏账号（LSP不需要）。");
        bodyTv.setTextColor(0xFFE6EAF2);
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        bodyTv.setLineSpacing(dp(3), 1f);
        scroll.addView(bodyTv);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, dp(230)));

        TextView capLabel = new TextView(this);
        capLabel.setText("验证码（点一下换一张）：");
        capLabel.setTextColor(0xFF9AA3B5);
        capLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        capLabel.setPadding(0, dp(10), 0, dp(4));
        content.addView(capLabel);

        captchaView = new CaptchaView(this);
        captchaView.setBackground(rippleBg(0x22FFFFFF, 12, 0x44FFFFFF, 1));
        captchaView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captchaView.refresh();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(160), dp(56));
        clp.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(captchaView, clp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(14), 0, 0);

        Button disagree = ghostButton("不同意");
        disagree.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitApp();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, -2, 1f);
        dlp.rightMargin = dp(10);
        btnRow.addView(disagree, dlp);

        Button agree = primaryButton("同意并继续");
        agree.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCaptchaInput();
            }
        });
        btnRow.addView(agree, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(btnRow);

        FrameLayout panel = wrapGlassAlways(content, 24, 16, 0.06f);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        plp.leftMargin = dp(16);
        plp.rightMargin = dp(16);
        overlay.addView(panel, plp);
        rootContainer.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        disclaimerOverlay = overlay;
    }

    /**
     * 应用内的临时提示条（不是系统 Toast，不会作为悬浮窗遮挡其它应用的权限弹窗）。
     */
    private void showInAppMessage(String msg) {
        if (rootContainer == null) return;
        final TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(16), dp(10), dp(16), dp(10));
        tv.setBackground(rippleBg(0xE6121620, 14, 0x55FFFFFF, 1));
        tv.setElevation(dp(16));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(130);
        tv.setAlpha(0f);
        rootContainer.addView(tv, lp);
        tv.animate().alpha(1f).setDuration(140).start();
        tv.postDelayed(new Runnable() {
            @Override
            public void run() {
                tv.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        try { rootContainer.removeView(tv); } catch (Throwable ignored) {}
                    }
                }).start();
            }
        }, 1600);
    }

    private void exitApp() {
        finishAndRemoveTask();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void showCaptchaInput() {
        if (captchaInputOverlay != null) return;
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xAA000000);
        overlay.setClickable(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView title = new TextView(this);
        title.setText("请输入验证码");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, dp(10));
        content.addView(title);

        final EditText et = new EditText(this);
        et.setHint("输入上面看到的 4 位验证码");
        et.setHintTextColor(0x88FFFFFF);
        et.setTextColor(0xFFFFFFFF);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        et.setSingleLine(true);
        et.setBackground(rippleBg(0x22FFFFFF, 12, 0x55FFFFFF, 1));
        et.setPadding(dp(12), dp(12), dp(12), dp(12));
        et.setEnabled(false);
        content.addView(et);

        // 弹窗里同步显示同一个验证码
        final CaptchaView cv2 = new CaptchaView(this);
        cv2.setCode(captchaView != null ? captchaView.getCode() : "");
        LinearLayout.LayoutParams c2lp = new LinearLayout.LayoutParams(dp(150), dp(52));
        c2lp.gravity = Gravity.CENTER_HORIZONTAL;
        c2lp.topMargin = dp(10);
        content.addView(cv2, c2lp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(14), 0, 0);

        Button cancel = ghostButton("取消");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (captchaInputOverlay != null) {
                    rootContainer.removeView(captchaInputOverlay);
                    captchaInputOverlay = null;
                }
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
        clp.rightMargin = dp(10);
        btnRow.addView(cancel, clp);

        final Button ok = primaryButton("确定（5s）");
        ok.setEnabled(false);
        ok.setAlpha(0.5f);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String input = et.getText().toString().trim();
                if (captchaView != null && input.equalsIgnoreCase(captchaView.getCode())) {
                    getSharedPreferences("config", MODE_PRIVATE).edit()
                            .putBoolean("disclaimer_agreed", true).apply();
                    if (captchaInputOverlay != null) {
                        rootContainer.removeView(captchaInputOverlay);
                        captchaInputOverlay = null;
                    }
                    if (disclaimerOverlay != null) {
                        rootContainer.removeView(disclaimerOverlay);
                        disclaimerOverlay = null;
                    }
                    showInAppMessage("验证通过，欢迎使用千夏比例助手喵~");
                } else {
                    showInAppMessage("验证码不正确，请重新输入");
                    if (captchaView != null) captchaView.refresh();
                    cv2.setCode(captchaView != null ? captchaView.getCode() : "");
                    et.setText("");
                    et.requestFocus();
                }
            }
        });
        btnRow.addView(ok, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(btnRow);

        // 等 5 秒后才能输入验证码并点确定
        et.postDelayed(new Runnable() {
            @Override
            public void run() {
                et.setEnabled(true);
                ok.setEnabled(true);
                ok.setAlpha(1f);
                ok.setText("确定");
            }
        }, 5000);

        FrameLayout panel = wrapGlassAlways(content, 22, 14, 0.06f);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        plp.leftMargin = dp(24);
        plp.rightMargin = dp(24);
        overlay.addView(panel, plp);
        rootContainer.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        captchaInputOverlay = overlay;
        et.requestFocus();
    }

    /** 温馨提示（每次打开软件显示一次）：单 root / adb 权限的使用者要先登录账号再启用比例。 */
    private void showWarmTip() {
        if (warmTipOverlay != null) return;
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xAA000000);
        overlay.setClickable(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView title = new TextView(this);
        title.setText("温馨提示");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, dp(10));
        content.addView(title);

        TextView body = new TextView(this);
        body.setText("请单Root权限和adb权限的人在使用比例前，请提前登入好游戏（LSP不需要）。");
        body.setTextColor(0xFFE6EAF2);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        body.setLineSpacing(dp(3), 1f);
        content.addView(body);

        Button ok = primaryButton("我知道了");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (warmTipOverlay != null) {
                    rootContainer.removeView(warmTipOverlay);
                    warmTipOverlay = null;
                }
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.topMargin = dp(14);
        content.addView(ok, olp);

        FrameLayout panel = wrapGlassAlways(content, 22, 14, 0.06f);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        plp.leftMargin = dp(24);
        plp.rightMargin = dp(24);
        overlay.addView(panel, plp);
        rootContainer.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        warmTipOverlay = overlay;
    }

    private void showPage(int page) {
        currentPage = page;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == page ? View.VISIBLE : View.GONE);
        }
        View p = pages[page];
        p.setAlpha(0f);
        p.setTranslationY(dp(22));
        p.animate().alpha(1f).translationY(0f).setDuration(220).start();

        updateNav(page);
        if (page == PAGE_MAIN) refreshHomeSummary();
    }

    // ------------------------------------------------------------ 主菜单（SukiSU 风格）

    private View buildMain(SharedPreferences sp) {
        ScrollView sv = scrollPage();
        LinearLayout root = rootOf(sv);

        // 顶部图标栏
        LinearLayout topbar = new LinearLayout(this);
        topbar.setOrientation(LinearLayout.HORIZONTAL);
        topbar.setGravity(Gravity.CENTER_VERTICAL);
        topbar.setPadding(dp(2), dp(2), dp(2), dp(2));

        int iconId = res("ic_launcher", "mipmap");
        if (iconId > 0) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(iconId);
            icon.setBackground(bg(CARD, 10, CARD_STROKE, 1));
            icon.setClipToOutline(true);
            topbar.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        }
        View spacer = new View(this);
        topbar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        final TextView refreshIcon = new TextView(this);
        refreshIcon.setText("↻");
        refreshIcon.setTextColor(ACCENT);
        refreshIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        refreshIcon.setGravity(Gravity.CENTER);
        refreshIcon.setPadding(dp(8), dp(2), dp(8), dp(2));
        bindPress(refreshIcon, new Runnable() {
            @Override
            public void run() {
                refreshHomeSummary();
                if (status != null) status.setText(describe());
                refreshIcon.animate().rotationBy(360f).setDuration(420).start();
                showInAppMessage("已刷新配置和状态（不是重启）");
            }
        });
        topbar.addView(refreshIcon);
        root.addView(topbar);

        // 大标题
        TextView title = new TextView(this);
        title.setText("千夏喵~");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setShadowLayer(6f, 0f, 2f, 0xCC000000);
        title.setPadding(dp(2), dp(10), 0, dp(12));
        root.addView(title);

        // 千夏横幅（点一下：图片压缩回弹 + 播放 Ciallo 音频）
        FrameLayout banner = new FrameLayout(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, dp(168));
        blp.bottomMargin = dp(12);
        banner.setLayoutParams(blp);
        banner.setBackground(rippleBg(CARD, 20, CARD_STROKE, 1));
        banner.setClipToOutline(true);

        ImageView bimg = new ImageView(this);
        int bid = res("banner_ciallo", "drawable");
        if (bid > 0) bimg.setImageResource(bid);
        bimg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.addView(bimg, new FrameLayout.LayoutParams(-1, -1));

        View bscrim = new View(this);
        GradientDrawable bsg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x220B0F18, 0xB30B0F18});
        bsg.setCornerRadius(dp(20));
        bscrim.setBackground(bsg);
        banner.addView(bscrim, new FrameLayout.LayoutParams(-1, -1));

        TextView btitle = new TextView(this);
        btitle.setText("正在调教 4:3 中");
        btitle.setTextColor(0xFFFFFFFF);
        btitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        btitle.setTypeface(Typeface.DEFAULT_BOLD);
        btitle.setShadowLayer(6f, 0f, 2f, 0xCC000000);
        FrameLayout.LayoutParams btlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        btlp.leftMargin = dp(16);
        btlp.bottomMargin = dp(30);
        banner.addView(btitle, btlp);

        TextView bsub = new TextView(this);
        bsub.setText("千夏比例助手 · 4:3 无黑边 · 点我听『讨厌』或 Ciallo~");
        bsub.setTextColor(0xFFE3E8F0);
        bsub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bsub.setShadowLayer(5f, 0f, 1f, 0xCC000000);
        FrameLayout.LayoutParams bslp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        bslp.leftMargin = dp(16);
        bslp.bottomMargin = dp(12);
        banner.addView(bsub, bslp);

        banner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playNextVoice();
                squishEffect(v);
            }
        });
        root.addView(banner);

        // 双数字统计卡
        LinearLayout stats = card();
        stats.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout leftStat = new LinearLayout(this);
        leftStat.setOrientation(LinearLayout.VERTICAL);
        leftStat.setGravity(Gravity.CENTER);
        TextView num1 = new TextView(this);
        num1.setText("4");
        num1.setTextColor(0xFFFFFFFF);
        num1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        num1.setTypeface(Typeface.DEFAULT_BOLD);
        TextView lab1 = new TextView(this);
        lab1.setText("功能菜单喵~");
        lab1.setTextColor(SUB);
        lab1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        leftStat.addView(num1);
        leftStat.addView(lab1);
        stats.addView(leftStat, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout rightStat = new LinearLayout(this);
        rightStat.setOrientation(LinearLayout.VERTICAL);
        rightStat.setGravity(Gravity.CENTER);
        TextView num2 = new TextView(this);
        num2.setText("3");
        num2.setTextColor(0xFFFFFFFF);
        num2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        num2.setTypeface(Typeface.DEFAULT_BOLD);
        TextView lab2 = new TextView(this);
        lab2.setText("已配置项喵~");
        lab2.setTextColor(SUB);
        lab2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        rightStat.addView(num2);
        rightStat.addView(lab2);
        stats.addView(rightStat, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(stats);

        // 信息行卡片（SukiSU 风格：左标签 / 右值）
        LinearLayout infoCard = card();

        infoDefault = new TextView(this);
        infoDfm = new TextView(this);
        infoPubg = new TextView(this);
        infoCodev = new TextView(this);

        infoCard.addView(infoRow("你的默认档位喵~", infoDefault, PAGE_RATIO));
        infoCard.addView(divider());
        infoCard.addView(infoRow("三角洲喵~", infoDfm, PAGE_RATIO));
        infoCard.addView(divider());
        infoCard.addView(infoRow("和平精英喵~", infoPubg, PAGE_RATIO));
        infoCard.addView(divider());
        infoCard.addView(infoRow("无畏契约喵~", infoCodev, PAGE_RATIO));
        infoCard.addView(divider());
        infoCard.addView(infoRow("配置文件喵~", makeValue("/data/local/tmp/df43.conf"), PAGE_STATUS));
        infoCard.addView(divider());
        infoCard.addView(infoRow("当前版本喵~", makeValue("v2.48"), PAGE_HELP));
        infoCard.addView(divider());
        infoCard.addView(infoRow("千夏美图喵~", makeValue("点我看图 ›"), PAGE_GALLERY));
        root.addView(infoCard);

        return sv;
    }

    private TextView makeValue(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        return tv;
    }

    // ------------------------------------------------------------ 比例设置

    private View buildRatio(SharedPreferences sp) {
        ScrollView sv = scrollPage();
        LinearLayout root = rootOf(sv);

        root.addView(subHeader("比例设置喵~"));

        LinearLayout targetCard = card();
        targetCard.addView(sectionTitle("保存到"));
        final RadioGroup targetGroup = new RadioGroup(this);
        for (int i = 0; i < TARGET_KEYS.length; i++) {
            RadioButton rb = radio(TARGET_NAMES[i], i + 1);
            if (i == 0) rb.setChecked(true);
            targetGroup.addView(rb);
        }
        targetCard.addView(targetGroup);
        root.addView(targetCard);

        LinearLayout modeCard = card();
        modeCard.addView(sectionTitle("档位（比例相同，只改分辨率）"));
        final RadioGroup group = new RadioGroup(this);
        int curW = sp.getInt("w", 1440), curH = sp.getInt("h", 1080);
        for (int i = 0; i < MODES.length; i++) {
            RadioButton rb = radio(MODE_NAMES[i], i + 1);
            if (MODES[i][0] == curW && MODES[i][1] == curH) rb.setChecked(true);
            group.addView(rb);
        }
        modeCard.addView(group);
        root.addView(modeCard);

        final Button save = primaryButton("保存到所选游戏");
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.bottomMargin = dp(12);
        root.addView(save, blp);

        LinearLayout noteCard = card();
        noteCard.addView(sectionTitle("注意"));
        noteCard.addView(body("三角洲 / 和平精英 各自有专属配置行，会覆盖“默认”。\n"
                + "改三角洲的档位，必须选“三角洲行动”再保存。\n"
                + "当前没有生效？检查 LSPosed 里模块是否启用、作用域是否勾了该游戏。"));
        root.addView(noteCard);

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pressAndRun(v, new Runnable() {
                    @Override
                    public void run() {
                        int modeId = group.getCheckedRadioButtonId();
                        int targetId = targetGroup.getCheckedRadioButtonId();
                        if (modeId <= 0 || targetId <= 0) return;
                        int w = MODES[modeId - 1][0], h = MODES[modeId - 1][1];
                        String key = TARGET_KEYS[targetId - 1];
                        sp.edit().putInt("w", w).putInt("h", h).apply();
                        boolean ok = RatioConfig.writeConfig(w, h, key);
                        String msg;
                        if (ok) {
                            msg = "已保存 " + key + " = " + w + "x" + h + ":map\n\n" + describe()
                                    + "\n请强制停止目标游戏后重新打开。";
                        } else {
                            msg = "保存失败：没有 root 权限且配置文件不可写。\n"
                                    + "请用 root 终端或 adb 修改 /data/local/tmp/df43.conf。\n\n"
                                    + describe();
                        }
                        if (status != null) status.setText(msg);
                        refreshHomeSummary();
                        showPage(PAGE_STATUS);
                    }
                });
            }
        });

        return sv;
    }

    // ------------------------------------------------------------ 状态

    private View buildStatus() {
        ScrollView sv = scrollPage();
        LinearLayout root = rootOf(sv);

        root.addView(subHeader("当前状态喵~"));
        root.addView(roundedImage("chinatsu_smile", 170, 20, 12));

        LinearLayout statusCard = card();
        statusCard.addView(sectionTitle("配置详情"));
        status = new TextView(this);
        status.setTextColor(SUB);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        status.setTypeface(Typeface.MONOSPACE);
        status.setLineSpacing(dp(2), 1f);
        status.setText(describe());
        statusCard.addView(status);
        root.addView(statusCard);

        final Button refresh = ghostButton("刷新状态");
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pressAndRun(v, new Runnable() {
                    @Override
                    public void run() {
                        status.setText(describe());
                        refreshHomeSummary();
                    }
                });
            }
        });
        root.addView(refresh, new LinearLayout.LayoutParams(-1, -2));

        return sv;
    }

    // ------------------------------------------------------------ 帮助

    private View buildHelp() {
        ScrollView sv = scrollPage();
        LinearLayout root = rootOf(sv);

        root.addView(subHeader("使用帮助喵~"));
        root.addView(roundedImage("chinatsu_school", 170, 20, 12));

        LinearLayout stepCard = card();
        stepCard.addView(sectionTitle("使用步骤"));
        stepCard.addView(body("1. LSPosed 里把本模块作用域勾选到目标游戏\n"
                + "2. 选“保存到哪个游戏”，再选档位 → 保存\n"
                + "3. 强制停止游戏后重新打开"));
        root.addView(stepCard);

        LinearLayout ratioCard = card();
        ratioCard.addView(sectionTitle("三个 4:3 选项的区别"));
        ratioCard.addView(body("比例完全一样（都是 4:3），区别只在渲染分辨率：\n"
                + "· 1440×1080  最省电最流畅\n"
                + "· 1920×1440  均衡（三角洲用这个）\n"
                + "· 2560×1920  最清晰但最吃性能\n\n"
                + "画面都会拉伸铺满屏幕、没有黑边，所以外形看起来一样，"
                + "只有清晰度和帧率不同。"));
        root.addView(ratioCard);

        LinearLayout noteCard = card();
        noteCard.addView(sectionTitle("注意"));
        noteCard.addView(body("三角洲 / 和平精英 各自有专属配置行，会覆盖“默认”。\n"
                + "改三角洲的档位，必须选“三角洲行动”再保存。\n"
                + "当前没有生效？检查 LSPosed 里模块是否启用、作用域是否勾了该游戏。"));
        root.addView(noteCard);

        return sv;
    }

    // ------------------------------------------------------------ 千夏美图

    private View buildGallery() {
        ScrollView sv = scrollPage();
        LinearLayout root = rootOf(sv);

        root.addView(subHeader("千夏美图喵~"));
        root.addView(caption("小图是头部特写，点一下看完整大图"));

        addGalleryImage(root, "thumb_music", "chinatsu_music", 250, "千夏 · 音乐");
        addGalleryImage(root, "thumb_cat", "chinatsu_cat", 250, "千夏 · 猫耳");
        addGalleryImage(root, "thumb_pillow", "chinatsu_pillow", 250, "千夏 · 抱枕");
        addGalleryImage(root, "thumb_red", "chinatsu_red", 250, "千夏 · 红");
        addGalleryImage(root, "thumb_maid", "chinatsu_maid", 250, "千夏 · 女仆");

        return sv;
    }

    private void addGalleryImage(LinearLayout root, String thumbRes, final String fullRes,
                                 int heightDp, String cap) {
        ImageView iv = roundedImage(thumbRes, heightDp, 20, 6);
        bindPress(iv, new Runnable() {
            @Override
            public void run() {
                showFullscreen(fullRes);
            }
        });
        root.addView(iv);
        root.addView(caption(cap));
    }

    /** 点击图片 → 全屏放大预览（缩放回弹入场，点任意位置/返回键缩小退场）。 */
    private void showFullscreen(final String resName) {
        if (rootContainer == null) return;
        if (fullscreenOverlay != null) {
            rootContainer.removeView(fullscreenOverlay);
            fullscreenOverlay = null;
        }
        final FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xF5000000);
        overlay.setClickable(true);

        final ImageView iv = new ImageView(this);
        int id = res(resName, "drawable");
        if (id > 0) iv.setImageResource(id);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = dp(10);
        iv.setPadding(pad, pad, pad, pad);
        overlay.addView(iv, new FrameLayout.LayoutParams(-1, -1));

        TextView hint = new TextView(this);
        hint.setText("点任意位置关闭");
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        hlp.bottomMargin = dp(28);
        overlay.addView(hint, hlp);

        iv.setScaleX(0.7f);
        iv.setScaleY(0.7f);
        iv.setAlpha(0f);
        overlay.setAlpha(0f);
        rootContainer.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        fullscreenOverlay = overlay;

        overlay.animate().alpha(1f).setDuration(140).start();
        iv.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(300)
                .setInterpolator(new OvershootInterpolator(1.8f)).start();

        overlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeFullscreen();
            }
        });
    }

    private void closeFullscreen() {
        final View overlay = fullscreenOverlay;
        if (overlay == null || rootContainer == null) return;
        fullscreenOverlay = null;
        overlay.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(160)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        rootContainer.removeView(overlay);
                    }
                }).start();
    }

    private TextView caption(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(SUB);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setPadding(dp(6), 0, 0, dp(14));
        return tv;
    }

    // ------------------------------------------------------------ 底部导航 / 悬浮按钮

    private FrameLayout buildNav() {
        final FrameLayout nav = new FrameLayout(this);
        nav.setPadding(dp(8), dp(6), dp(8), dp(6));
        nav.setElevation(dp(10));
        navBar = nav;
        applyNavStyle();

        // 水滴指示器（在图标文字下面，可跟手指滑动）
        navDroplet = new View(this);
        navDroplet.setBackground(dropletBg());
        navDroplet.setElevation(dp(2));
        navDroplet.setAlpha(0f);
        nav.addView(navDroplet, new FrameLayout.LayoutParams(dp(40), dp(54)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        navItems = new LinearLayout[TAB_NAMES.length];
        navIcons = new TextView[TAB_NAMES.length];
        navLabels = new TextView[TAB_NAMES.length];

        for (int i = 0; i < TAB_NAMES.length; i++) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(4), dp(4), dp(4), dp(4));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, -1, 1f);
            item.setLayoutParams(ilp);

            TextView icon = new TextView(this);
            icon.setText(TAB_ICONS[i]);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            icon.setGravity(Gravity.CENTER);
            TextView label = new TextView(this);
            label.setText(TAB_NAMES[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            label.setGravity(Gravity.CENTER);

            item.addView(icon);
            item.addView(label);
            row.addView(item);
            navItems[i] = item;
            navIcons[i] = icon;
            navLabels[i] = label;
        }
        nav.addView(row, new FrameLayout.LayoutParams(-1, -1));

        nav.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (!navDragging) positionDroplet(navIndexForPage(currentPage), false);
            }
        });

        nav.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        navDragging = true;
                        navDragIdx = -1;
                        navDroplet.setAlpha(1f);
                        navDroplet.animate().cancel();
                        navDroplet.setPivotX(navDroplet.getWidth() / 2f);
                        navDroplet.setPivotY(navDroplet.getHeight() / 2f);
                        moveDropletToTouch(event.getX());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        moveDropletToTouch(event.getX());
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        navDragging = false;
                        int idx = navIndexFromX(event.getX());
                        selectNavIndex(idx, true);
                        return true;
                }
                return false;
            }
        });
        return nav;
    }

    private GradientDrawable dropletBg() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(glassMode ? 0x55FFFFFF : 0x335ED6A6);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1), glassMode ? 0x99FFFFFF : 0x555ED6A6);
        return d;
    }

    private int navIndexForPage(int page) {
        for (int i = 0; i < NAV_PAGES.length; i++) {
            if (NAV_PAGES[i] == page) return i;
        }
        return 0;
    }

    private int navIndexFromX(float x) {
        if (navBar == null) return 0;
        int w = navBar.getWidth();
        int pad = dp(8);
        float innerW = Math.max(1, w - pad * 2);
        float tabW = innerW / TAB_NAMES.length;
        int idx = (int) ((x - pad) / tabW);
        if (idx < 0) idx = 0;
        if (idx >= TAB_NAMES.length) idx = TAB_NAMES.length - 1;
        return idx;
    }

    private void moveDropletToTouch(float x) {
        if (navDroplet == null || navBar == null) return;
        int w = navBar.getWidth();
        int h = navBar.getHeight();
        if (w <= 0 || h <= 0) return;
        int pad = dp(8);
        float innerW = Math.max(1, w - pad * 2);
        float tabW = innerW / TAB_NAMES.length;
        int dw = Math.max(1, (int) (tabW - dp(4)));
        int dh = Math.max(1, h - dp(12));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navDroplet.getLayoutParams();
        if (lp.width != dw || lp.height != dh) {
            lp.width = dw;
            lp.height = dh;
            navDroplet.setLayoutParams(lp);
        }
        float cx = x - pad - dw / 2f;
        cx = Math.max(0, Math.min(innerW - dw, cx));
        navDroplet.setTranslationX(cx);
        navDroplet.setTranslationY(-dp(2));
        navDroplet.setScaleX(1.06f);
        navDroplet.setScaleY(1.12f);
        int idx = navIndexFromX(x);
        if (idx != navDragIdx) {
            navDragIdx = idx;
            showPage(NAV_PAGES[idx]);
        }
    }

    private void positionDroplet(int idx, boolean animate) {
        if (navDroplet == null || navBar == null) return;
        int w = navBar.getWidth();
        int h = navBar.getHeight();
        if (w <= 0 || h <= 0) return;
        int pad = dp(8);
        float innerW = Math.max(1, w - pad * 2);
        float tabW = innerW / TAB_NAMES.length;
        int dw = Math.max(1, (int) (tabW - dp(4)));
        int dh = Math.max(1, h - dp(12));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navDroplet.getLayoutParams();
        if (lp.width != dw || lp.height != dh) {
            lp.width = dw;
            lp.height = dh;
            navDroplet.setLayoutParams(lp);
        }
        float target = idx * tabW + dp(2);
        navDroplet.setAlpha(1f);
        if (animate) {
            navDroplet.animate().cancel();
            navDroplet.animate().translationX(target).translationY(0f).scaleX(1f).scaleY(1f)
                    .setDuration(420).setInterpolator(new OvershootInterpolator(2.4f)).start();
        } else {
            navDroplet.setTranslationX(target);
            navDroplet.setTranslationY(0f);
            navDroplet.setScaleX(1f);
            navDroplet.setScaleY(1f);
        }
    }

    private void selectNavIndex(int idx, boolean animate) {
        positionDroplet(idx, animate);
        if (NAV_PAGES[idx] != currentPage) {
            showPage(NAV_PAGES[idx]);
        } else {
            updateNav(currentPage);
        }
    }

    private void applyNavStyle() {
        if (navBar == null) return;
        if (glassMode) {
            int id = res("glass_nav", "drawable");
            if (id > 0) {
                navBar.setBackground(getResources().getDrawable(id));
            } else {
                navBar.setBackground(glassBg(28));
            }
        } else {
            GradientDrawable nbg = new GradientDrawable();
            nbg.setColor(0xE6121620);
            nbg.setCornerRadius(dp(28));
            nbg.setStroke(dp(1), 0x44FFFFFF);
            navBar.setBackground(nbg);
        }
    }

    private void updateNav(int page) {
        if (navItems == null) return;
        for (int i = 0; i < navItems.length; i++) {
            boolean sel = NAV_PAGES[i] == page;
            int color = sel ? ACCENT : SUB;
            navIcons[i].setTextColor(color);
            navLabels[i].setTextColor(color);
            navLabels[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            navItems[i].setBackground(null);
        }
        if (!navDragging) positionDroplet(navIndexForPage(page), true);
    }

    /** 用原生液态玻璃（AGSL 着色器）包一层；不支持时原样包一层透明容器。 */
    private FrameLayout wrapGlass(final View content, int radiusDp, int edgeDp, float aberration) {
        return wrapGlassInternal(content, radiusDp, edgeDp, aberration, glassMode);
    }

    /** 不管玻璃开关是否打开都强制用液态玻璃（免责声明/验证码弹窗用）。 */
    private FrameLayout wrapGlassAlways(final View content, int radiusDp, int edgeDp, float aberration) {
        return wrapGlassInternal(content, radiusDp, edgeDp, aberration, true);
    }

    private FrameLayout wrapGlassInternal(final View content, int radiusDp, int edgeDp, float aberration, boolean forceGlass) {
        final View glassView = (forceGlass && bgBitmap != null && LiquidGlassView.isSupported())
                ? new LiquidGlassView(this, bgBitmap, dp(radiusDp), dp(edgeDp), aberration) : null;
        FrameLayout wrap = new FrameLayout(this) {
            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                content.measure(wSpec, hSpec);
                int cw = content.getMeasuredWidth();
                int ch = content.getMeasuredHeight();
                int w = resolveSize(cw, wSpec);
                int h = resolveSize(ch, hSpec);
                setMeasuredDimension(w, h);
                if (glassView != null) {
                    glassView.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                }
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                if (glassView != null) glassView.layout(0, 0, r - l, b - t);
                content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
            }
        };
        if (glassView != null) {
            wrap.addView(glassView);
            content.setBackground(null);
        } else if (forceGlass) {
            // API < 33 没有 RuntimeShader，用半透明深色玻璃兜底
            content.setBackground(glassDarkBg(radiusDp));
        }
        wrap.addView(content);
        wrap.setVisibility(content.getVisibility());
        // 让外壳（玻璃胶囊/面板）带圆角轮廓和阴影，看起来是悬浮在内容之上的独立一层
        GradientDrawable outlineBg = new GradientDrawable();
        outlineBg.setColor(0x01000000);
        outlineBg.setCornerRadius(dp(radiusDp));
        wrap.setBackground(outlineBg);
        wrap.setElevation(dp(12));
        return wrap;
    }

    /** 圆形液态玻璃外壳（给左下角千夏悬浮球用）。 */
    private FrameLayout buildGlassCircleWrap(final View content) {
        FrameLayout wrap = new FrameLayout(this);
        if (glassMode && bgBitmap != null && LiquidGlassView.isSupported()) {
            LiquidGlassView gv = new LiquidGlassView(this, bgBitmap, dp(33), dp(10), 0.06f);
            wrap.addView(gv, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER);
            wrap.addView(content, clp);
        } else {
            wrap.addView(content, new FrameLayout.LayoutParams(-1, -1));
        }
        GradientDrawable ob = new GradientDrawable();
        ob.setColor(0x01000000);
        ob.setCornerRadius(dp(33));
        wrap.setBackground(ob);
        wrap.setElevation(dp(12));
        return wrap;
    }

    // ------------------------------------------------------------ 悬浮按钮

    private View buildFloatButton() {
        ImageView iv = new ImageView(this);
        int id = res("chinatsu_avatar", "drawable");
        if (id > 0) iv.setImageResource(id);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(glassMode ? 0x66FFFFFF : 0xE6121620);
        oval.setStroke(dp(2), 0xCCFFFFFF);
        iv.setBackground(oval);
        iv.setClipToOutline(true);
        iv.setElevation(dp(10));
        iv.setVisibility(View.GONE);
        iv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pressAndRun(v, new Runnable() {
                    @Override
                    public void run() {
                        toggleFloatMenu();
                    }
                });
            }
        });
        enableDrag(iv);
        return iv;
    }

    private void enableDrag(final View v) {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        v.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY, startTx, startTy;
            boolean moved;
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startTx = view.getTranslationX();
                        startTy = view.getTranslationY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) moved = true;
                        if (moved) {
                            view.setTranslationX(startTx + dx);
                            view.setTranslationY(startTy + dy);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) view.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });
    }

    private LinearLayout buildFloatMenu() {
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(6), dp(6), dp(6), dp(6));
        menu.setBackground(glassMode ? glassDarkBg(20) : bg(0xF5121620, 20, 0x44FFFFFF, 1));
        menu.setElevation(dp(12));
        menu.setVisibility(View.GONE);

        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(rippleBg(0x00000000, 14, 0, 0));

            TextView icon = new TextView(this);
            icon.setText(TAB_ICONS[i]);
            icon.setTextColor(ACCENT);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            icon.setPadding(0, 0, dp(10), 0);
            row.addView(icon);

            TextView label = new TextView(this);
            label.setText(TAB_NAMES[i]);
            label.setTextColor(TEXT);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.addView(label);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(final View v) {
                    pressAndRun(v, new Runnable() {
                        @Override
                        public void run() {
                            hideFloatMenu();
                            showPage(NAV_PAGES[idx]);
                        }
                    });
                }
            });
            menu.addView(row);
        }
        return menu;
    }

    private void toggleFloatMenu() {
        if (floatMenu == null) return;
        if (floatMenu.getVisibility() == View.VISIBLE) {
            hideFloatMenu();
        } else {
            // 打开悬浮菜单前，先把右下角的选游戏面板收回去（两个弹层不同时开）
            if (launchPanel != null && launchPanel.getVisibility() == View.VISIBLE) {
                hideLaunchPanel();
            }
            if (floatMenuWrap != null) floatMenuWrap.setVisibility(View.VISIBLE);
            floatMenu.setVisibility(View.VISIBLE);
            floatMenu.setAlpha(0f);
            floatMenu.setScaleX(0.8f);
            floatMenu.setScaleY(0.8f);
            floatMenu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new OvershootInterpolator(1.6f)).start();
        }
    }

    private void hideFloatMenu() {
        if (floatMenu == null || floatMenu.getVisibility() != View.VISIBLE) return;
        floatMenu.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(140)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        floatMenu.setVisibility(View.GONE);
                        if (floatMenuWrap != null) floatMenuWrap.setVisibility(View.GONE);
                    }
                }).start();
    }

    private void applyFloatMode() {
        if (navBar != null) navBar.setVisibility(floatMode ? View.GONE : View.VISIBLE);
        if (navWrap != null) navWrap.setVisibility(floatMode ? View.GONE : View.VISIBLE);
        if (floatButton != null) floatButton.setVisibility(floatMode ? View.VISIBLE : View.GONE);
        if (floatButtonWrap != null) floatButtonWrap.setVisibility(floatMode ? View.VISIBLE : View.GONE);
        if (floatMenu != null) floatMenu.setVisibility(View.GONE);
        if (floatMenuWrap != null) floatMenuWrap.setVisibility(View.GONE);
        if (contentParams != null) contentParams.bottomMargin = 0;
        if (contentContainer != null) contentContainer.requestLayout();
        // 底部有导航栏时，右下角启动按钮/面板上移避开导航
        if (launchDockWrap != null && launchDockWrap.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) launchDockWrap.getLayoutParams();
            lp.bottomMargin = dp(floatMode ? 26 : 92);
            launchDockWrap.setLayoutParams(lp);
        }
        if (launchPanelWrap != null && launchPanelWrap.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) launchPanelWrap.getLayoutParams();
            lp.bottomMargin = dp(floatMode ? 94 : 160);
            launchPanelWrap.setLayoutParams(lp);
        }
    }

    // ------------------------------------------------------------ 设置

    private View buildSettings(SharedPreferences sp) {
        ScrollView sv = scrollPage();
        LinearLayout root = rootOf(sv);

        root.addView(subHeader("设置喵~"));

        LinearLayout modeCard = card();
        modeCard.addView(sectionTitle("运行模式"));
        final TextView modeStatus = new TextView(this);
        modeStatus.setTextColor(TEXT);
        modeStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        modeStatus.setLineSpacing(dp(2), 1f);
        modeStatus.setText(detectRunModeText());
        modeCard.addView(modeStatus, new LinearLayout.LayoutParams(-1, -2));
        final RadioGroup runGroup = new RadioGroup(this);
        final String[] rmLabels = {"ROOT + LSP 模式", "ROOT 模式", "Shizuku（adb）模式"};
        final String[] rmValues = {"root_lsp", "root", "shizuku"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = radio(rmLabels[i], 300 + i);
            rb.setTag(rmValues[i]);
            if (rmValues[i].equals(runMode)) rb.setChecked(true);
            runGroup.addView(rb);
        }
        runGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                RadioButton rb = (RadioButton) group.findViewById(checkedId);
                if (rb == null) return;
                runMode = String.valueOf(rb.getTag());
                getSharedPreferences("config", MODE_PRIVATE).edit().putString("runMode", runMode).apply();
                try { RatioConfig.setShizukuMode(!"root_lsp".equals(runMode)); } catch (Throwable ignored) {}
                modeStatus.setText(detectRunModeText());
                showInAppMessage("运行模式已切换为 " + runModeLabel());
            }
        });
        modeCard.addView(runGroup);
        Button modeCheck = ghostButton("重新检测");
        bindPress(modeCheck, new Runnable() {
            @Override
            public void run() {
                modeStatus.setText(detectRunModeText());
            }
        });
        modeCard.addView(modeCheck);
        Button shizukuGrant = ghostButton("申请 Shizuku 权限");
        bindPress(shizukuGrant, new Runnable() {
            @Override
            public void run() {
                requestShizukuPermission();
            }
        });
        modeCard.addView(shizukuGrant);
        modeCard.addView(body("ROOT + LSP：需要 Root + LSPosed（当前完整方案：虚拟屏 + LSPosed 注入）。\n"
                + "ROOT 模式：只靠 Root，4 款游戏全部走「无畏契约同款」虚拟屏（SurfaceView 直显，不用 LSP）。\n"
                + "Shizuku（adb）：用 Shizuku / adb 的 shell 权限跑虚拟屏，需要安装并启动 Shizuku。"));
        root.addView(modeCard);

        LinearLayout floatCard = card();
        floatCard.addView(sectionTitle("导航按钮"));
        Switch floatSwitch = new Switch(this);
        floatSwitch.setText("悬浮按钮");
        floatSwitch.setTextColor(TEXT);
        floatSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        floatSwitch.setChecked(floatMode);
        floatSwitch.setPadding(0, dp(6), 0, dp(6));
        floatSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                floatMode = isChecked;
                getSharedPreferences("config", MODE_PRIVATE).edit()
                        .putBoolean("floatButton", isChecked).apply();
                applyFloatMode();
            }
        });
        floatCard.addView(floatSwitch);
        floatCard.addView(body("关闭：底部正常按钮。\n打开：底部按钮隐藏，变成可拖动的悬浮球，点一下展开菜单。"));
        root.addView(floatCard);

        LinearLayout glassCard = card();
        glassCard.addView(sectionTitle("液态玻璃"));
        Switch glassSwitch = new Switch(this);
        glassSwitch.setText("液态玻璃效果");
        glassSwitch.setTextColor(TEXT);
        glassSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        glassSwitch.setChecked(glassMode);
        glassSwitch.setPadding(0, dp(6), 0, dp(6));
        glassSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                glassMode = isChecked;
                getSharedPreferences("config", MODE_PRIVATE).edit()
                        .putBoolean("glass", isChecked).apply();
                recreate();
            }
        });
        glassCard.addView(glassSwitch);
        glassCard.addView(body("打开：导航栏、卡片、按钮变成半透明玻璃质感（带磨砂高光）。\n关闭：恢复原样。"));
        root.addView(glassCard);

        LinearLayout launchCard = card();
        launchCard.addView(sectionTitle("启动游戏"));
        launchCard.addView(body("能读到 LSPosed 作用域（SukiSU root 授权）时只显示作用域里的游戏；\n"
                + "读不到作用域时显示全部已安装的支持游戏。"));
        final RadioGroup launchGroup = new RadioGroup(this);
        launchGroupView = launchGroup;
        populateLaunchGroup(launchGroup);
        launchGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int idx = checkedId - 100;
                if (idx >= 0 && idx < GAME_PKGS.length) {
                    launchPkg = GAME_PKGS[idx];
                    getSharedPreferences("config", MODE_PRIVATE).edit()
                            .putString("launchPkg", launchPkg).apply();
                    updateLaunchButton();
                    showInAppMessage("启动目标已切换为 " + gameName(launchPkg));
                }
            }
        });
        launchCard.addView(launchGroup);
        Button launchNow = ghostButton("立即启动");
        bindPress(launchNow, new Runnable() {
            @Override
            public void run() {
                launchSelectedGame();
            }
        });
        launchCard.addView(launchNow);
        root.addView(launchCard);

        LinearLayout aboutCard = card();
        aboutCard.addView(sectionTitle("关于"));
        aboutCard.addView(body("千夏比例助手 v2.48\n4:3 无黑边 + 触摸坐标校正\n配置写入 /data/local/tmp/df43.conf"));
        root.addView(aboutCard);

        return sv;
    }

    private String runModeLabel() {
        if ("shizuku".equals(runMode)) return "Shizuku（adb）模式";
        if ("root".equals(runMode)) return "ROOT 模式";
        return "ROOT + LSP 模式";
    }

    /** 检测当前环境：Root 是否可用 / Shizuku 是否安装运行 / 当前选择的运行模式。 */
    private String detectRunModeText() {
        boolean root = false;
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String ln = r.readLine();
            r.close();
            p.waitFor();
            root = ln != null && ln.contains("uid=0");
        } catch (Throwable ignored) {
        }
        boolean shizukuInstalled = isInstalled("moe.shizuku.privileged.api");
        boolean shizukuRunning = false;
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", "ps -A | grep -i shizuku"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String ln = r.readLine();
            r.close();
            p.waitFor();
            shizukuRunning = ln != null && ln.length() > 0;
        } catch (Throwable ignored) {
        }
        String szExtra = "";
        if (shizukuInstalled) {
            try {
                Class<?> sz = Class.forName("rikka.shizuku.Shizuku");
                Object uid = sz.getMethod("getUid").invoke(null);
                Object ver = sz.getMethod("getVersion").invoke(null);
                szExtra = "·uid=" + uid + "·v=" + ver;
                android.util.Log.i("DF43SZ", "uid=" + uid + " version=" + ver);
            } catch (Throwable t) {
                szExtra = "·" + t;
            }
        }
        return "检测：Root " + (root ? "可用 ✓" : "不可用 ✗")
                + "｜Shizuku " + (shizukuInstalled ? ("已安装 ✓（" + shizukuPermissionText() + "）" + szExtra) : "未安装 ✗")
                + "\n当前使用：" + runModeLabel();
    }

    /** 向 Shizuku 申请权限（弹 Shizuku 的授权对话框）。 */
    private void requestShizukuPermission() {
        try {
            Class<?> sz = Class.forName("rikka.shizuku.Shizuku");
            int st = (Integer) sz.getMethod("checkSelfPermission").invoke(null);
            if (st == 0) {
                showInAppMessage("Shizuku 权限已授予");
                return;
            }
            sz.getMethod("requestPermission", int.class).invoke(null, 4210);
            showInAppMessage("已向 Shizuku 申请权限，请在 Shizuku 弹窗里点「允许」");
        } catch (Throwable t) {
            showInAppMessage("申请 Shizuku 权限失败：" + t);
        }
    }

    private String shizukuPermissionText() {
        try {
            Class<?> sz = Class.forName("rikka.shizuku.Shizuku");
            int st = (Integer) sz.getMethod("checkSelfPermission").invoke(null);
            return st == 0 ? "已授权" : "未授权";
        } catch (Throwable t) {
            return "未知";
        }
    }

    // ------------------------------------------------------------ 启动游戏

    private boolean isInstalled(String pkg) {
        try {
            return getPackageManager().getPackageInfo(pkg, 0) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private String pickDefaultGame() {
        for (String pkg : GAME_PKGS) {
            if (!isInstalled(pkg)) continue;
            RatioConfig.Spec s = ownSpec(pkg);
            if (s != null && !s.isOff()) return pkg;
        }
        for (String pkg : GAME_PKGS) {
            if (isInstalled(pkg)) return pkg;
        }
        return GAME_PKGS[0];
    }

    private String gameName(String pkg) {
        for (int i = 0; i < GAME_PKGS.length; i++) {
            if (GAME_PKGS[i].equals(pkg)) return GAME_NAMES[i];
        }
        return pkg;
    }

    private Drawable gameIcon(String pkg, int sizeDp) {
        try {
            Drawable d = getPackageManager().getApplicationIcon(pkg);
            int s = dp(sizeDp);
            d.setBounds(0, 0, s, s);
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    private void updateLaunchButton() {
        if (launchButton != null) {
            launchButton.setText("启动 " + gameName(launchPkg));
            Drawable icon = gameIcon(launchPkg, 24);
            launchButton.setCompoundDrawables(icon, null, null, null);
            launchButton.setCompoundDrawablePadding(dp(8));
        }
        updateLaunchDockIcon();
    }

    // ------------------------------------------------------------ 右下角启动按钮 + 选游戏面板

    private View buildLaunchDock() {
        FrameLayout dock = new FrameLayout(this);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(glassMode ? 0x66FFFFFF : 0xEE121620);
        oval.setStroke(dp(2), 0xCCFFFFFF);
        dock.setBackground(oval);
        dock.setElevation(dp(12));

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(9);
        icon.setPadding(pad, pad, pad, pad);
        dock.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        launchDockIcon = icon;
        updateLaunchDockIcon();

        dock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pressAndRun(v, new Runnable() {
                    @Override
                    public void run() {
                        toggleLaunchPanel();
                    }
                });
            }
        });
        return dock;
    }

    private void updateLaunchDockIcon() {
        if (launchDockIcon == null) return;
        launchDockIcon.setImageDrawable(gameIcon(launchPkg, 38));
    }

    private LinearLayout buildLaunchPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(8), dp(8), dp(8), dp(8));
        panel.setBackground(glassMode ? glassDarkBg(20) : bg(0xF5121620, 20, 0x44FFFFFF, 1));
        panel.setElevation(dp(14));
        panel.setVisibility(View.GONE);
        refreshLaunchPanel();
        return panel;
    }

    private void refreshLaunchPanel() {
        if (launchPanel == null) return;
        launchPanel.removeAllViews();

        TextView title = new TextView(this);
        title.setText("选择游戏");
        title.setTextColor(ACCENT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(8), dp(4), dp(8), dp(6));
        launchPanel.addView(title);

        for (int i = 0; i < GAME_PKGS.length; i++) {
            final String pkg = GAME_PKGS[i];
            if (!visibleGames.contains(pkg)) continue;
            final boolean sel = pkg.equals(launchPkg);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            row.setBackground(rippleBg(sel ? 0x335ED6A6 : 0x00000000, 12, sel ? ACCENT : 0, sel ? 1 : 0));

            ImageView iv = new ImageView(this);
            iv.setImageDrawable(gameIcon(pkg, 32));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(32), dp(32));
            ilp.rightMargin = dp(10);
            row.addView(iv, ilp);

            TextView tv = new TextView(this);
            tv.setText(GAME_NAMES[i]);
            tv.setTextColor(sel ? ACCENT : TEXT);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tv.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

            if (sel) {
                TextView check = new TextView(this);
                check.setText("✓");
                check.setTextColor(ACCENT);
                check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                row.addView(check);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(final View v) {
                    pressAndRun(v, new Runnable() {
                        @Override
                        public void run() {
                            selectLaunchPkg(pkg);
                        }
                    });
                }
            });
            launchPanel.addView(row);
        }

        Button go = primaryButton("启动 " + gameName(launchPkg));
        Drawable icon = gameIcon(launchPkg, 22);
        go.setCompoundDrawables(icon, null, null, null);
        go.setCompoundDrawablePadding(dp(8));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.topMargin = dp(8);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                pressAndRun(v, new Runnable() {
                    @Override
                    public void run() {
                        hideLaunchPanel();
                        launchSelectedGame();
                    }
                });
            }
        });
        launchPanel.addView(go, glp);
    }

    private void selectLaunchPkg(String pkg) {
        launchPkg = pkg;
        getSharedPreferences("config", MODE_PRIVATE).edit().putString("launchPkg", pkg).apply();
        updateLaunchButton();
        refreshLaunchPanel();
        showInAppMessage("已选择 " + gameName(pkg));
    }

    private void toggleLaunchPanel() {
        if (launchPanel == null) return;
        if (launchPanel.getVisibility() == View.VISIBLE) {
            hideLaunchPanel();
        } else {
            // 打开选游戏面板前，先把左下角的悬浮菜单收回去
            if (floatMenu != null && floatMenu.getVisibility() == View.VISIBLE) {
                hideFloatMenu();
            }
            refreshLaunchPanel();
            if (launchPanelWrap != null) launchPanelWrap.setVisibility(View.VISIBLE);
            launchPanel.setVisibility(View.VISIBLE);
            launchPanel.setAlpha(0f);
            launchPanel.setScaleX(0.85f);
            launchPanel.setScaleY(0.85f);
            launchPanel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new OvershootInterpolator(1.6f)).start();
        }
    }

    private void hideLaunchPanel() {
        if (launchPanel == null || launchPanel.getVisibility() != View.VISIBLE) return;
        launchPanel.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(140)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        launchPanel.setVisibility(View.GONE);
                        if (launchPanelWrap != null) launchPanelWrap.setVisibility(View.GONE);
                    }
                }).start();
    }

    private static final String CODEV_PKG = "com.tencent.tmgp.codev";
    /**
     * 无畏契约用「改显示分辨率」方案做 4:3：
     * 物理屏是竖屏自然方向 1220x2712，所以 override 也要按竖屏写 1080x1440（3:4），
     * 游戏横屏时系统旋转成 1440x1080（4:3），方向才和原来一致（写 1440x1080 会变成横向自然方向，屏幕转 180°）。
     */
    private static final String CODEV_WM_SIZE = "1080x1440";
    private boolean codevWatchRunning;

    private void launchSelectedGame() {
        String pkg = launchPkg != null ? launchPkg : pickDefaultGame();
        if (!"root_lsp".equals(runMode)) {
            if ("shizuku".equals(runMode) && !isInstalled("moe.shizuku.privileged.api")) {
                showInAppMessage("Shizuku（adb）模式：需要安装并启动 Shizuku（当前检测未安装）");
                return;
            }
            // ROOT 模式 / Shizuku（adb）模式：4 款游戏全部走虚拟屏（MirrorActivity）
            Intent mi = new Intent(this, MirrorActivity.class);
            mi.putExtra("pkg", pkg);
            startActivity(mi);
            return;
        }
        final Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent == null) {
            showInAppMessage("未安装或无法启动：" + gameName(pkg));
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (CODEV_PKG.equals(pkg)) {
            // 无畏契约：虚拟屏「专用屏」方案（4:3 虚拟屏 + TextureView 镜像 + 坐标缩放注入虚拟屏）
            Intent mi = new Intent(this, MirrorActivity.class);
            mi.putExtra("pkg", pkg);
            startActivity(mi);
            return;
        }
        try {
            startActivity(intent);
        } catch (Throwable t) {
            showInAppMessage("启动失败：" + t.getMessage());
        }
    }

    private boolean runRootShell(String cmd) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            p.waitFor();
            int rc = p.exitValue();
            android.util.Log.i("DF43APP", "root cmd rc=" + rc + " : " + cmd);
            return rc == 0;
        } catch (Throwable t) {
            android.util.Log.i("DF43APP", "root cmd err: " + t + " : " + cmd);
            return false;
        }
    }

    private String currentFocusPackage() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "dumpsys window | grep mCurrentFocus"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line;
            String res = null;
            while ((line = r.readLine()) != null) {
                int u = line.indexOf("u0 ");
                if (u < 0) continue;
                int slash = line.indexOf('/', u);
                if (slash < 0) continue;
                res = line.substring(u + 3, slash).trim();
            }
            r.close();
            p.waitFor();
            return res;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 顶层「已恢复的 Activity」包名（下拉通知栏/状态栏不会改变它，适合判断游戏是否还在前台）。 */
    private String currentTopResumedPackage() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "dumpsys activity activities | grep -m1 topResumedActivity"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line;
            String res = null;
            while ((line = r.readLine()) != null) {
                int u = line.indexOf("u0 ");
                if (u < 0) continue;
                int slash = line.indexOf('/', u);
                if (slash < 0) continue;
                res = line.substring(u + 3, slash).trim();
            }
            r.close();
            p.waitFor();
            return res;
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean applyCodevDisplay() {
        // 每次都重新设置一遍（系统/用户手动 wm size reset 过），不能只看本地标记
        if (runRootShell("wm size " + CODEV_WM_SIZE)) {
            getSharedPreferences("config", MODE_PRIVATE).edit().putBoolean("wm_override", true).apply();
            return true;
        }
        return false;
    }

    private void resetCodevDisplay() {
        SharedPreferences sp = getSharedPreferences("config", MODE_PRIVATE);
        if (!sp.getBoolean("wm_override", false)) return;
        runRootShell("wm size reset");
        sp.edit().putBoolean("wm_override", false).apply();
    }

    /** 等无畏契约到前台，等它离开前台（切回桌面/别的应用）后再把显示尺寸恢复原生。 */
    private void startCodevDisplayWatch() {
        if (codevWatchRunning) return;
        codevWatchRunning = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    long t0 = System.currentTimeMillis();
                    boolean seen = false;
                    while (System.currentTimeMillis() - t0 < 60000) {
                        String f = currentTopResumedPackage();
                        if (CODEV_PKG.equals(f)) {
                            seen = true;
                            break;
                        }
                        Thread.sleep(1200);
                    }
                    if (!seen) {
                        resetCodevDisplay();
                        return;
                    }
                    int out = 0;
                    while (out < 2) {
                        Thread.sleep(1500);
                        String f = currentTopResumedPackage();
                        if (CODEV_PKG.equals(f)) {
                            out = 0;
                        } else if (f != null && f.length() > 0) {
                            out++;
                        }
                    }
                    resetCodevDisplay();
                } catch (Throwable t2) {
                    resetCodevDisplay();
                } finally {
                    codevWatchRunning = false;
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    /** 计算启动列表里显示哪些游戏：能读到 LSPosed 作用域就按作用域，读不到就显示全部已安装游戏。 */
    private void computeVisibleGames() {
        java.util.List<String> list = new java.util.ArrayList<String>();
        boolean useScope = lspScope != null && !lspScope.isEmpty();
        for (String pkg : GAME_PKGS) {
            if (!isInstalled(pkg)) continue;
            if (useScope) {
                if (lspScope.contains(pkg)) list.add(pkg);
            } else {
                // 读不到作用域（没 root 授权/路径不对）时不过滤，避免无畏契约等被 off 配置误隐藏
                list.add(pkg);
            }
        }
        if (list.isEmpty()) {
            for (String pkg : GAME_PKGS) {
                if (isInstalled(pkg)) list.add(pkg);
            }
        }
        visibleGames = list;
        if (launchPkg == null || !visibleGames.contains(launchPkg)) {
            launchPkg = visibleGames.isEmpty() ? pickDefaultGame() : visibleGames.get(0);
            getSharedPreferences("config", MODE_PRIVATE).edit().putString("launchPkg", launchPkg).apply();
        }
    }

    private void populateLaunchGroup(RadioGroup g) {
        if (g == null) return;
        g.removeAllViews();
        for (int i = 0; i < GAME_PKGS.length; i++) {
            if (!visibleGames.contains(GAME_PKGS[i])) continue;
            RadioButton rb = radio(GAME_NAMES[i] + "  " + GAME_PKGS[i], 100 + i);
            Drawable gicon = gameIcon(GAME_PKGS[i], 26);
            rb.setCompoundDrawables(gicon, null, null, null);
            rb.setCompoundDrawablePadding(dp(8));
            if (GAME_PKGS[i].equals(launchPkg)) rb.setChecked(true);
            g.addView(rb);
        }
    }

    /** 后台尝试读取 LSPosed 作用域（需要 root，su 弹窗授权后生效）；读不到就显示全部已安装游戏。 */
    private void loadLspScopeAsync() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                final java.util.List<String> scope = readLspScope();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        lspScope = (scope != null && !scope.isEmpty()) ? scope : null;
                        computeVisibleGames();
                        populateLaunchGroup(launchGroupView);
                        refreshLaunchPanel();
                        updateLaunchButton();
                    }
                });
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 回到前台时重新读一次 LSPosed 作用域（用户可能刚在 LSPosed 管理器里改过作用域）
        if (lspScope == null) loadLspScopeAsync();
    }

    private java.util.List<String> readLspScope() {
        java.io.File tmp = new java.io.File(getCacheDir(), "lsp_scope.db");
        try {
            String cmd = "su -c 'cat /data/adb/lspd/config/modules_config.db' 2>/dev/null"
                    + " || /data/adb/ksu/bin/su -c 'cat /data/adb/lspd/config/modules_config.db' 2>/dev/null";
            Process p = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            java.io.InputStream in = p.getInputStream();
            java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
            p.waitFor();
            if (tmp.length() < 100) return null;
            SQLiteDatabase db = SQLiteDatabase.openDatabase(tmp.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            java.util.List<String> res = new java.util.ArrayList<String>();
            Cursor c = db.rawQuery(
                    "SELECT app_pkg_name FROM scope WHERE module_pkg_name = ? AND user_id = 0",
                    new String[]{"com.qxblzs.qianxia7"});
            while (c.moveToNext()) res.add(c.getString(0));
            c.close();
            db.close();
            tmp.delete();
            return res;
        } catch (Throwable t) {
            try { tmp.delete(); } catch (Throwable ignored) {}
            return null;
        }
    }

    // ------------------------------------------------------------ 数据

    private void refreshHomeSummary() {
        if (infoDefault != null) setInfo(infoDefault, "default");
        if (infoDfm != null) setInfo(infoDfm, "com.tencent.tmgp.dfm");
        if (infoPubg != null) setInfo(infoPubg, "com.tencent.tmgp.pubgmhd");
        if (infoCodev != null) setInfo(infoCodev, "com.tencent.tmgp.codev");
    }

    private void setInfo(TextView tv, String key) {
        RatioConfig.Spec s = ownSpec(key);
        if (s == null) {
            tv.setText("跟随默认");
        } else if (s.isOff()) {
            tv.setText("关闭 off");
        } else {
            tv.setText(s.w + "x" + s.h);
        }
    }

    private RatioConfig.Spec ownSpec(String key) {
        try {
            java.io.File f = new java.io.File(RatioConfig.CONF);
            if (!f.canRead()) return null;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.startsWith(key + "=")) {
                    r.close();
                    return RatioConfig.parseSpec(line.substring(key.length() + 1));
                }
            }
            r.close();
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("配置文件: ").append(RatioConfig.CONF).append("\n");
        java.io.File f = new java.io.File(RatioConfig.CONF);
        sb.append("当前文件内容:\n");
        try {
            if (f.canRead()) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                String line;
                int n = 0;
                while ((line = r.readLine()) != null && n++ < 12) sb.append("  ").append(line).append("\n");
                r.close();
            } else {
                sb.append("  (无 root 读不到)\n");
            }
        } catch (Throwable t) {
            sb.append("  (读取失败)\n");
        }
        sb.append("\n按包生效情况（读文件规则）：\n");
        String[] pkgs = {"default", "com.tencent.tmgp.dfm", "com.tencent.tmgp.pubgmhd", "com.tencent.tmgp.codev"};
        for (String pk : pkgs) {
            RatioConfig.Spec s = RatioConfig.readFromFile(pk);
            sb.append("  ").append(pk).append(" → ").append(s == null ? "（无配置）" : s.toString()).append("\n");
        }
        sb.append("\n提示：如果 Delta/和平精英 有专属行，选“默认”保存对它们无效。");
        return sb.toString();
    }
}
