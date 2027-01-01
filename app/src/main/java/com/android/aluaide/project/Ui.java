package com.android.aluaide.project;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Material Teal design system built on Material Components for the FusionApp+ IDE.
 *
 * Every screen layered on top of the original app uses these tokens and component builders:
 * white top bar with dark title and standard Material icons, light-grey page background,
 * white cards with hairline borders, Material 3 baseline primary #6750A4, 8/12/20dp corner radii,
 * Medium (not bold) typography and standard system ripple feedback.
 *
 * The values mirror res/values/colors.xml and Material 3 baseline tokens (light/dark),
 * so XML layouts and code-built views resolve to the default Material palette.
 * so XML layouts and code-built views resolve to the exact same palette.
 */
public final class Ui {

    // ---- palette tokens -------------------------------------------------------
    public static final int C_PAGE = 0xFFFFFBFE;        // windowBackground
    public static final int C_SURFACE = 0xFFFFFBFE;     // windowLightBackground
    public static final int C_SURFACE_ALT = 0xFFF7F2FA;
    public static final int C_FIELD = 0xFFE7E0EC;
    public static final int C_TEXT = 0xFF1C1B1F;        // textColorPrimary
    public static final int C_SUB = 0xFF49454F;         // textColorSecondary
    public static final int C_HINT = 0xFF79747E;        // itemSecondaryTextColor
    public static final int C_ACCENT = 0xFF6750A4;      // colorPrimary / colorAccent (Material 3 baseline)
    public static final int C_ACCENT_DARK = 0xFF4F378B;
    public static final int C_ACCENT_LIGHT = 0xFFEADDFF;
    public static final int C_ON_PRIMARY = 0xFFFFFFFF;
    public static final int C_DIVIDER = 0xFFCAC4D0;     // divider_color
    public static final int C_SUCCESS = 0xFF2E9E4F;
    public static final int C_DANGER = 0xFFB3261E;
    public static final int C_INFO = 0xFF1A73E8;
    public static final int C_SCRIM = 0x66000000;

    // ---- layout tokens (dp) ---------------------------------------------------
    public static final float BAR_H = 56f;
    public static final float TOUCH = 48f;
    public static final float BTN_H = 48f;
    public static final float RADIUS_SHEET = 20f;
    public static final float RADIUS_CARD = 12f;
    public static final float RADIUS_CONTROL = 8f;
    public static final float RADIUS_PILL = 99f;
    public static final float SPACE_XS = 4f;
    public static final float SPACE_SM = 8f;
    public static final float SPACE_MD = 12f;
    public static final float SPACE_LG = 16f;
    public static final float SPACE_XL = 20f;

    // ---- typography tokens (sp) ----------------------------------------------
    public static final float TEXT_TITLE = 20f;
    public static final float TEXT_SECTION = 16f;
    public static final float TEXT_BODY = 15f;
    public static final float TEXT_CAPTION = 12f;

    private static Typeface sMedium;

    private Ui() {
    }

    /** Material Medium weight, much lighter than DEFAULT_BOLD. */
    public static Typeface medium(Context c) {
        if (sMedium == null) {
            try {
                sMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            } catch (Throwable ignored) {
                sMedium = Typeface.DEFAULT_BOLD;
            }
        }
        return sMedium;
    }

    // ---- compatibility accessors ---------------------------------------------
    /** Resolves a color resource by name in the current (day / night) configuration. */
    public static int resolve(Context c, String name, int fallback) {
        if (c == null) return fallback;
        try {
            int id = c.getResources().getIdentifier(name, "color", c.getPackageName());
            if (id != 0) return c.getColor(id);
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    public static int color(Context context, String name) {
        int resolved = resolve(context, name, 0);
        return resolved != 0 ? resolved : text(context);
    }

    public static int windowBg(Context c) {
        return resolve(c, "windowBackground", C_PAGE);
    }

    public static int cardBg(Context c) {
        return resolve(c, "windowLightBackground", C_SURFACE);
    }

    public static int surfaceAlt(Context c) {
        return isNight(c) ? blend(cardBg(c), text(c), 0.06f) : C_SURFACE_ALT;
    }

    public static int fieldBg(Context c) {
        return isNight(c) ? blend(cardBg(c), text(c), 0.10f) : C_FIELD;
    }

    public static int text(Context c) {
        return resolve(c, "textColorPrimary", C_TEXT);
    }

    public static int subText(Context c) {
        return resolve(c, "textColorSecondary", C_SUB);
    }

    public static int hint(Context c) {
        return resolve(c, "itemSecondaryTextColor", C_HINT);
    }

    public static int accent(Context c) {
        return resolve(c, "colorAccent", C_ACCENT);
    }

    public static int accentDark(Context c) {
        return isNight(c) ? blend(accent(c), 0xFFFFFFFF, 0.35f) : C_ACCENT_DARK;
    }

    public static int accentLight(Context c) {
        return isNight(c) ? blend(cardBg(c), accent(c), 0.25f) : C_ACCENT_LIGHT;
    }

    public static int primaryDark(Context c) {
        return resolve(c, "colorPrimaryDark", C_ACCENT_DARK);
    }

    public static int divider(Context c) {
        return resolve(c, "divider_color", C_DIVIDER);
    }

    public static int trackOff(Context c) {
        return blend(cardBg(c), text(c), 0.22f);
    }

    public static int success(Context c) {
        return isNight(c) ? 0xFF4CAF50 : C_SUCCESS;
    }

    public static int danger(Context c) {
        return isNight(c) ? 0xFFEF5350 : C_DANGER;
    }

    public static int info(Context c) {
        return isNight(c) ? 0xFF64B5F6 : C_INFO;
    }

    /** True when the current app resources resolved to the dark (values-night) palette. */
    public static boolean isNight(Context c) {
        return isDark(cardBg(c));
    }

    /** AppCompatDelegate.MODE_NIGHT_YES / MODE_NIGHT_NO via reflection (no compile dependency). */
    private static int defaultNightMode() {
        try {
            Class<?> cls = Class.forName("androidx.appcompat.app.AppCompatDelegate");
            return ((Integer) cls.getMethod("getDefaultNightMode").invoke(null)).intValue();
        } catch (Throwable ignored) {
            return -100;
        }
    }

    /**
     * Plain android.app.Activity is not managed by AppCompatDelegate, so it never receives
     * the app's night configuration. Wrapping its base context makes XML resources and every
     * Ui.* lookup honour the same day / night mode as the rest of the IDE.
     */
    public static Context withNightMode(Context base) {
        if (base == null) return base;
        try {
            int mode = defaultNightMode();
            Configuration cfg = base.getResources().getConfiguration();
            int mask = Configuration.UI_MODE_NIGHT_MASK;
            int current = cfg.uiMode & mask;
            int target = mode == 2 ? Configuration.UI_MODE_NIGHT_YES
                    : mode == 1 ? Configuration.UI_MODE_NIGHT_NO : current;
            if (target != Configuration.UI_MODE_NIGHT_NO && target != current) {
                Configuration conf = new Configuration(cfg);
                conf.uiMode = (cfg.uiMode & ~mask) | target;
                return base.createConfigurationContext(conf);
            }
            if (mode == 1 && current == Configuration.UI_MODE_NIGHT_YES) {
                Configuration conf = new Configuration(cfg);
                conf.uiMode = (cfg.uiMode & ~mask) | Configuration.UI_MODE_NIGHT_NO;
                return base.createConfigurationContext(conf);
            }
        } catch (Throwable ignored) {
        }
        return base;
    }

    public static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    public static int sp(Context context, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                context.getResources().getDisplayMetrics());
    }

    public static GradientDrawable round(Context context, int color, float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(context, radiusDp));
        return bg;
    }

    public static GradientDrawable roundedTop(Context context, int color, float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        float r = dp(context, radiusDp);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return bg;
    }

    /** Card with a hairline border, matching Material's flat surface hierarchy. */
    public static GradientDrawable card(Context context) {
        GradientDrawable bg = round(context, cardBg(context), RADIUS_CARD);
        bg.setStroke(Math.max(1, dp(context, 0.5f)), divider(context));
        return bg;
    }

    /** Outlined input field (surface fill, hairline stroke) used by Material settings forms. */
    public static GradientDrawable field(Context context) {
        GradientDrawable bg = round(context, fieldBg(context), RADIUS_CONTROL);
        bg.setStroke(Math.max(1, dp(context, 0.8f)), divider(context));
        return bg;
    }

    public static int withAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, (int) (255 * alpha)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /** Mixes {@code overlay} into {@code base} by {@code ratio} (0..1). */
    public static int blend(int base, int overlay, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        int a = (int) (((base >>> 24) & 0xFF) * (1 - t) + ((overlay >>> 24) & 0xFF) * t);
        int r = (int) (((base >> 16) & 0xFF) * (1 - t) + ((overlay >> 16) & 0xFF) * t);
        int g = (int) (((base >> 8) & 0xFF) * (1 - t) + ((overlay >> 8) & 0xFF) * t);
        int b = (int) ((base & 0xFF) * (1 - t) + (overlay & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Rough luminance check (0..1) for choosing a light or dark syntax palette. */
    public static boolean isDark(int color) {
        double r = ((color >> 16) & 0xFF) / 255.0;
        double g = ((color >> 8) & 0xFF) / 255.0;
        double b = (color & 0xFF) / 255.0;
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) < 0.5;
    }

    // ---- interaction ----------------------------------------------------------
    /**
     * Adds a ripple / selected-state overlay without destroying the view's own rounded
     * background. On API 23+ the ripple is drawn as a foreground, so card corners and
     * colored button backgrounds stay intact.
     */
    public static void pressable(View view) {
        pressable(view, false);
    }

    /** Borderless ripple for icon buttons; rectangular ripple for rows and cards. */
    public static void pressable(View view, boolean borderless) {
        if (view == null) return;
        try {
            Context c = view.getContext();
            TypedValue out = new TypedValue();
            int attr = borderless ? android.R.attr.selectableItemBackgroundBorderless
                    : android.R.attr.selectableItemBackground;
            if (!c.getTheme().resolveAttribute(attr, out, true)) {
                return;
            }
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                view.setForeground(c.getDrawable(out.resourceId));
                view.setClickable(true);
            } else if (!borderless) {
                view.setBackgroundResource(out.resourceId);
            }
        } catch (Throwable ignored) {
            // plain background is acceptable
        }
    }

    /**
     * Uniform light status bar across the whole app: white bar with dark icons.
     * The color argument is kept for source compatibility with older call sites.
     */
    public static boolean setStatusBar(Activity activity, int color) {
        return applyLightStatusBar(activity);
    }

    public static boolean applyLightStatusBar(Activity activity) {
        try {
            Window window = activity.getWindow();
            int bar = cardBg(activity);
            boolean dark = isDark(bar);
            window.setStatusBarColor(bar);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                Api30.setLightStatusBar(window, !dark);
            } else {
                View decor = window.getDecorView();
                int flags = decor.getSystemUiVisibility();
                if (dark) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                } else {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                decor.setSystemUiVisibility(flags);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Kept in a nested class so the API 30 type is never resolved on older Android. */
    private static final class Api30 {
        static void setLightStatusBar(Window window, boolean lightIcons) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                if (lightIcons) {
                    controller.setSystemBarsAppearance(
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                } else {
                    controller.setSystemBarsAppearance(
                            0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                }
            }
        }
    }

    // ---- component builders ---------------------------------------------------
    public static TextView label(Context c, String value, int color, float sizeSp, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(value);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        if (bold) tv.setTypeface(medium(c));
        return tv;
    }

    /** Standard Material 24dp vector icon, tinted to the requested color. */
    public static ImageView icon(Context c, String name, int color, float sizeDp) {
        ImageView view = new ImageView(c);
        int id = c.getResources().getIdentifier(name, "drawable", c.getPackageName());
        if (id != 0) {
            view.setImageResource(id);
            if (color != 0) {
                view.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
        }
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int size = dp(c, sizeDp);
        view.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        return view;
    }

    /** 48dp icon button with a borderless ripple, used in toolbars and headers. */
    public static ImageView iconButton(Context c, String name, int color,
                                       View.OnClickListener listener) {
        ImageView view = icon(c, name, color, 24f);
        view.setLayoutParams(new ViewGroup.LayoutParams(dp(c, TOUCH), dp(c, BAR_H)));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        pressable(view, true);
        if (listener != null) view.setOnClickListener(listener);
        return view;
    }

    /**
     * Unified 56dp white top bar with a standard Material back arrow, Medium title,
     * hairline bottom divider and 48dp action touch targets.
     */
    public static LinearLayout toolbar(Context c, String title, String subtitle,
                                       View.OnClickListener back, View... actions) {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(toolbarBackground(c));
        bar.setPadding(dp(c, SPACE_SM), 0, dp(c, SPACE_SM), 0);
        bar.setMinimumHeight(dp(c, BAR_H));

        ImageView backView = iconButton(c, "fusion_ic_arrow_back", text(c), back);
        bar.addView(backView, new LinearLayout.LayoutParams(dp(c, TOUCH), dp(c, BAR_H)));

        LinearLayout titleBox = new LinearLayout(c);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setGravity(Gravity.CENTER_VERTICAL);
        titleBox.setPadding(dp(c, SPACE_SM), 0, dp(c, SPACE_SM), 0);
        TextView titleView = label(c, title, text(c), TEXT_TITLE, true);
        titleView.setTag("fusion_title");
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleBox.addView(titleView);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subView = label(c, subtitle, subText(c), TEXT_CAPTION, false);
            subView.setTag("fusion_subtitle");
            subView.setSingleLine(true);
            subView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            subView.setPadding(0, dp(c, 1), 0, 0);
            bar.setTag(subView);
            titleBox.addView(subView);
        }
        bar.addView(titleBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (actions != null) {
            for (View action : actions) {
                if (action != null) {
                    bar.addView(action, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, BAR_H)));
                }
            }
        }
        return bar;
    }

    /** White top bar with a 0.5dp hairline bottom divider (no layout child needed). */
    private static android.graphics.drawable.Drawable toolbarBackground(Context c) {
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(cardBg(c));
        GradientDrawable line = new GradientDrawable();
        line.setColor(divider(c));
        android.graphics.drawable.InsetDrawable inset =
                new android.graphics.drawable.InsetDrawable(fill, 0, 0, 0,
                        Math.max(1, dp(c, 0.5f)));
        return new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{line, inset});
    }

    /** Locates the subtitle TextView created by {@link #toolbar}. */
    public static TextView subtitleOf(View bar) {
        if (bar == null) return null;
        Object tag = bar.getTag();
        if (tag instanceof TextView) return (TextView) tag;
        if (bar instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) bar;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if ("fusion_subtitle".equals(child.getTag())) return (TextView) child;
                TextView nested = subtitleOf(child);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    public static TextView primaryButton(Context c, String value, View.OnClickListener listener) {
        TextView btn = label(c, value, C_ON_PRIMARY, TEXT_BODY, true);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(c, BTN_H));
        btn.setBackground(round(c, accent(c), RADIUS_CONTROL));
        pressable(btn);
        if (listener != null) btn.setOnClickListener(listener);
        return btn;
    }

    public static TextView secondaryButton(Context c, String value, View.OnClickListener listener) {
        TextView btn = label(c, value, text(c), TEXT_BODY, true);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(dp(c, BTN_H));
        btn.setBackground(round(c, fieldBg(c), RADIUS_CONTROL));
        pressable(btn);
        if (listener != null) btn.setOnClickListener(listener);
        return btn;
    }

    /** Flat text button with accent label, used in toolbars and dialogs. */
    public static TextView textButton(Context c, String value, View.OnClickListener listener) {
        TextView btn = label(c, value, accent(c), TEXT_BODY, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(c, SPACE_MD), 0, dp(c, SPACE_MD), 0);
        btn.setMinimumHeight(dp(c, BTN_H));
        pressable(btn, true);
        if (listener != null) btn.setOnClickListener(listener);
        return btn;
    }

    public static EditText input(Context c, String hint) {
        EditText et = new EditText(c);
        et.setHint(hint);
        et.setHintTextColor(hint(c));
        et.setTextColor(text(c));
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_BODY);
        et.setBackground(field(c));
        et.setPadding(dp(c, SPACE_MD), dp(c, 10), dp(c, SPACE_MD), dp(c, 10));
        et.setMinimumHeight(dp(c, BTN_H));
        et.setSingleLine(true);
        return et;
    }

    /** Unified bottom sheet: rounded top, dim scrim, outside-touch + back dismiss. */
    public static Dialog bottomSheet(Activity activity, View content) {
        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.setContentView(content);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(0x7f120009); // @style/Animation.Design.BottomSheetDialog
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.45f;
            lp.flags = WindowManager.LayoutParams.FLAG_DIM_BEHIND
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            w.setAttributes(lp);
        }
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }
}
