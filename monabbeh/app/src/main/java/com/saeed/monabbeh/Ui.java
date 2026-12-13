package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

public class Ui {
    /* the palette is chosen at the start of every screen: dark by default, light when asked */
    public static int BG = 0xFF0B1412;
    public static int CARD = 0xFF14231E;
    public static int CARD2 = 0xFF1B2E28;
    public static int ACCENT = 0xFF2EBD85;
    public static int TEXT = 0xFFE9F7F0;
    public static int DIM = 0xFF8FA7A0;
    public static int RED = 0xFFE0574C;
    public static int STROKE = 0xFF2A4038;
    public static int OK = 0xFF17352B;
    public static int ON_ACCENT = 0xFF06120E;

    private static boolean dark = true;

    /** Reads the language and the light/dark choice, then sets the palette. */
    public static void init(Context c) {
        init(c, false);
    }

    public static void init(Context c, boolean forceDark) {
        Tr.init(c);
        dark = forceDark || Theme.dark(c);
        int accent = c.getSharedPreferences("monabbeh", Context.MODE_PRIVATE).getInt("accent", 0);
        if (dark) {
            BG = 0xFF080D0B;
            CARD = 0xFF121B18;
            CARD2 = 0xFF1A2622;
            ACCENT = accent == 1 ? 0xFF5AA9F7 : accent == 2 ? 0xFFA98BF5 : accent == 3 ? 0xFFE7AC57 : 0xFF2FD39B;
            TEXT = 0xFFEDF6F2;
            DIM = 0xFF95A7A0;
            RED = 0xFFF06A5E;
            STROKE = 0xFF22302B;
            OK = 0xFF16342A;
            ON_ACCENT = 0xFF04120D;
        } else {
            BG = 0xFFF4F7F5;
            CARD = 0xFFFFFFFF;
            CARD2 = 0xFFEDF2EF;
            ACCENT = accent == 1 ? 0xFF1C6FC0 : accent == 2 ? 0xFF6B4BC4 : accent == 3 ? 0xFFB0730F : 0xFF0B7A5A;
            TEXT = 0xFF0A1A14;
            DIM = 0xFF5F7069;
            RED = 0xFFC03A2B;
            STROKE = 0xFFE3E9E5;
            OK = 0xFFDFF3EA;
            ON_ACCENT = 0xFFFFFFFF;
        }
    }

    /** The hero fill (moon and stars): cream, so it reads on the dark surface. */
    public static int HERO = 0xFFF3E7C4;

    /** The glow behind the hero: the accent, faded. */
    public static int glow(float alpha) {
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
        return (a << 24) | (ACCENT & 0x00FFFFFF);
    }

    public static boolean isDark() {
        return dark;
    }

    /** Paints the window to match the palette: bars, background, icons. */
    public static void window(Activity a) {
        try {
            a.getWindow().setStatusBarColor(BG);
            a.getWindow().setNavigationBarColor(BG);
            a.getWindow().getDecorView().setBackgroundColor(BG);
            View decor = a.getWindow().getDecorView();
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController ctl = decor.getWindowInsetsController();
                if (ctl != null) {
                    int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    ctl.setSystemBarsAppearance(dark ? 0 : mask, mask);
                }
            } else if (Build.VERSION.SDK_INT >= 26) {
                int flags = decor.getSystemUiVisibility();
                if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                decor.setSystemUiVisibility(flags);
            }
        } catch (Exception ignored) {
        }
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable round(int color, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable roundStroke(int color, int radiusPx, int strokeColor, int strokePx) {
        GradientDrawable g = round(color, radiusPx);
        g.setStroke(strokePx, strokeColor);
        return g;
    }

    public static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineSpacing(0f, 1.25f);
        t.setTextDirection(Tr.rtl() ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        return t;
    }

    /**
     * Text that must read left to right: counters like "0 / 1", clocks, digits.
     * A numeric string inside an RTL paragraph is split into runs and laid out
     * right to left, so "0 / 1" comes out as "1 / 0". Force LTR on those views.
     */
    public static TextView num(Context c, String s, float sp, int color) {
        TextView t = text(c, s, sp, color);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        return t;
    }

    public static TextView title(Context c, String s) {
        TextView t = text(c, s, 21, TEXT);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    public static TextView section(Context c, String s) {
        TextView t = text(c, s, 15, ACCENT);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setLetterSpacing(0.01f);
        return t;
    }

    public static Button button(Context c, String s) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(ON_ACCENT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setBackground(round(ACCENT, dp(c, 16)));
        b.setPadding(dp(c, 20), dp(c, 12), dp(c, 20), dp(c, 12));
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setTypeface(b.getTypeface(), android.graphics.Typeface.BOLD);
        return b;
    }

    public static Button ghost(Context c, String s) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setBackground(roundStroke(CARD2, dp(c, 16), STROKE, dp(c, 1)));
        b.setPadding(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        b.setMinHeight(dp(c, 46));
        b.setMinimumHeight(dp(c, 46));
        return b;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(roundStroke(CARD, dp(c, 20), STROKE, dp(c, 1)));
        l.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        l.setElevation(dp(c, 1));
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static void gap(Context c, LinearLayout parent, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, h)));
        parent.addView(v);
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpW(float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        return p;
    }

    /** 12 hour clock, e.g. 6:05 ص */
    public static String fmt12(int hour, int minute) {
        int h = hour % 12;
        if (h == 0) h = 12;
        String ap = Tr.t(hour < 12 ? "ص" : "م");
        return String.format(Locale.US, "%d:%02d", h, minute) + " " + ap;
    }

    /** "ساعتين و20 دقيقة" style */
    public static String dur(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h).append(Tr.t(" س "));
        sb.append(m).append(Tr.t(" د"));
        return sb.toString().trim();
    }

    /**
     * Keeps the page clear of the status and navigation bars. Android 15 draws
     * every app edge to edge, so without this the header sits under the clock.
     */
    public static void insets(final Activity a, final View root) {
        final int baseTop = root.getPaddingTop();
        final int baseBottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                int top, bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets b = in.getInsets(WindowInsets.Type.systemBars());
                    top = b.top;
                    bottom = b.bottom;
                } else {
                    top = in.getSystemWindowInsetTop();
                    bottom = in.getSystemWindowInsetBottom();
                }
                v.setPadding(v.getPaddingLeft(), baseTop + top, v.getPaddingRight(), baseBottom + bottom);
                return in;
            }
        });
        if (Build.VERSION.SDK_INT >= 30) {
            a.getWindow().setDecorFitsSystemWindows(false);
        }
        root.requestApplyInsets();
    }

    /**
     * When the admin section hid this part of the app, draw a plain "locked"
     * screen instead of the page. Returns true when it blocked.
     */
    public static boolean blockIfHidden(Activity a, String key, String title) {
        if (!Admin.hidden(a, key)) return false;
        LinearLayout root = root(a);
        root.addView(header(a, title));
        TextView t = text(a, Tr.t("القسم ده مقفول من إعدادات التطبيق."), 15, DIM);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(a, 60), 0, 0);
        root.addView(t);
        a.setContentView(root);
        insets(a, root);
        return true;
    }

    /** Wraps a section page in the swipe host so a finger drag changes section. */
    public static View swipe(Activity a, int index, LinearLayout page) {
        return new Swipe(a, index, page);
    }

    /** dark top bar with the sections */
    /** One pill in the section bar. */
    private static TextView pill(final Activity a, String label, boolean selected) {
        TextView t = text(a, label, 13, selected ? ON_ACCENT : DIM);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        if (selected) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(dp(a, 14), dp(a, 9), dp(a, 14), dp(a, 9));
        t.setBackground(round(selected ? ACCENT : CARD, dp(a, 20)));
        return t;
    }

    /**
     * The section bar: pills in a horizontal scroller. Seven sections cannot be
     * squeezed into a phone width without cutting Arabic labels, so the row
     * scrolls and the current pill is scrolled into view.
     */
    public static View header(final Activity a, final String current) {
        String[] names = {Tr.t("المنبه"), Tr.t("الصلاة"), Tr.t("الأذكار"), Tr.t("الإعدادات"),
                Tr.t("حسابي"), Tr.t("المساعد"), Tr.t("الإدارة")};
        Class<?>[] targets = {MainActivity.class, PrayerActivity.class, AdhkarActivity.class,
                SettingsActivity.class, ProfileActivity.class, AssistantActivity.class,
                AdminActivity.class};
        String[] keys = {"", Admin.SEC_PRAYER, Admin.SEC_ADHKAR, "", Admin.SEC_PROFILE, "", ""};
        int found = 0;
        for (int i = 0; i < names.length; i++) if (names[i].equals(current)) found = i;
        final int curIdx = found;

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        bar.setBackgroundColor(BG);
        final View[] selectedView = new View[1];
        for (int i = 0; i < names.length; i++) {
            if (keys[i].length() > 0 && Admin.hidden(a, keys[i])) continue;
            final Class<?> target = targets[i];
            final int to = i;
            final boolean sel = i == curIdx;
            TextView t = pill(a, names[i], sel);
            if (sel) selectedView[0] = t;
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (target.isInstance(a)) return;
                    a.startActivity(new Intent(a, target));
                    a.finish();
                    Swipe.transition(a, to > curIdx);
                }
            });
            bar.addView(t);
            if (i < names.length - 1) Ui.gapH(a, bar, 6);
        }
        HorizontalScrollView sc = new HorizontalScrollView(a);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setFillViewport(false);
        sc.setBackgroundColor(BG);
        sc.addView(bar);
        final HorizontalScrollView fsc = sc;
        if (selectedView[0] != null) {
            selectedView[0].post(new Runnable() {
                @Override
                public void run() {
                    try {
                        fsc.smoothScrollTo(Math.max(0, selectedView[0].getLeft() - dp(a, 24)), 0);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
        return sc;
    }

    /** A fixed gap between two views in a horizontal row. */
    public static void gapH(Context c, LinearLayout parent, int w) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, w), 1));
        parent.addView(v);
    }

    /**
     * The floating bar at the bottom of the home screen: a rounded pill with four
     * items, the active one filled with the accent. Everything comes from the
     * palette, so a palette change stays a single edit in {@link #init}.
     */
    public static View floatingBar(final Activity a, int active, final Runnable onMore) {
        final Class<?>[] targets = {MainActivity.class, BedtimeActivity.class,
                AdhkarActivity.class, null};
        final int[] icons = {Icon.BELL, Icon.BED, Icon.BOOK, Icon.GRID};
        final String[] names = {Tr.t("المنبه"), Tr.t("النوم"), Tr.t("الأذكار"), Tr.t("المزيد")};

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 8), dp(a, 6), dp(a, 8), dp(a, 6));
        bar.setBackground(roundStroke(CARD, dp(a, 28), STROKE, dp(a, 1)));
        bar.setElevation(dp(a, 8));

        for (int i = 0; i < targets.length; i++) {
            final Class<?> target = targets[i];
            final boolean sel = i == active;
            LinearLayout item = new LinearLayout(a);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(a, sel ? 14 : 8), dp(a, 8), dp(a, sel ? 14 : 8), dp(a, 8));
            if (sel) item.setBackground(round(ACCENT, dp(a, 20)));
            Icon ic = new Icon(a, icons[i], sel ? ON_ACCENT : DIM);
            item.addView(ic, new LinearLayout.LayoutParams(dp(a, 24), dp(a, 24)));
            TextView label = text(a, names[i], 10, sel ? ON_ACCENT : DIM);
            if (sel) label.setTypeface(label.getTypeface(), android.graphics.Typeface.BOLD);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(a, 4), 0, 0);
            label.setIncludeFontPadding(false);
            item.addView(label);
            item.setContentDescription(names[i]);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (target == null) {
                        if (onMore != null) onMore.run();
                        return;
                    }
                    if (target.isInstance(a)) return;
                    a.startActivity(new Intent(a, target));
                    a.finish();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (!sel) lp.weight = 1f;
            bar.addView(item, lp);
        }

        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(a, 14), dp(a, 6), dp(a, 14), dp(a, 14));
        wrap.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    public static LinearLayout root(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(Tr.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        l.setBackgroundColor(BG);
        l.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return l;
    }
}
