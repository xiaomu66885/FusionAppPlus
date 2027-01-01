package com.android.aluaide.project;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextUtils.TruncateAt;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.aluaide.core.config.AppConfig;
import com.android.aluaide.core.h;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Packaging UI shown from the editor's 打包 button:
 * 1) a bottom sheet with the per-project build options + signing entry,
 * 2) a bottom log window that streams the complete packaging log.
 */
public final class BuildUi {

    private static int COLOR_SHEET = Ui.C_SURFACE;
    private static int COLOR_CARD = Ui.C_SURFACE;
    private static int COLOR_DEEP = Ui.C_SURFACE_ALT;
    private static int COLOR_FIELD = Ui.C_FIELD;
    private static int COLOR_TEXT = Ui.C_TEXT;
    private static int COLOR_SUB = Ui.C_SUB;
    private static int COLOR_DIVIDER = Ui.C_DIVIDER;
    private static int COLOR_ACCENT = Ui.C_ACCENT;
    private static int COLOR_GREEN = Ui.C_SUCCESS;
    private static int COLOR_RED = Ui.C_DANGER;
    private static int COLOR_LOG = Ui.C_TEXT;
    private static int COLOR_LOG_STEP = Ui.C_INFO;
    private static int COLOR_TRACK_OFF = Ui.blend(Ui.C_SURFACE, Ui.C_TEXT, 0.22f);
    private static int COLOR_HINT = Ui.C_HINT;

    /** Pulls the current (day / night) palette so the sheets match the rest of the IDE. */
    private static void initPalette(Context context) {
        COLOR_SHEET = Ui.cardBg(context);
        COLOR_CARD = Ui.cardBg(context);
        COLOR_DEEP = Ui.surfaceAlt(context);
        COLOR_FIELD = Ui.fieldBg(context);
        COLOR_TEXT = Ui.text(context);
        COLOR_SUB = Ui.subText(context);
        COLOR_DIVIDER = Ui.divider(context);
        COLOR_ACCENT = Ui.accent(context);
        COLOR_GREEN = Ui.success(context);
        COLOR_RED = Ui.danger(context);
        COLOR_LOG = Ui.text(context);
        COLOR_LOG_STEP = Ui.info(context);
        COLOR_TRACK_OFF = Ui.trackOff(context);
        COLOR_HINT = Ui.hint(context);
    }

    private static final int STATE_BUILDING = 0;
    private static final int STATE_SUCCESS = 1;
    private static final int STATE_FAILED = 2;

    private BuildUi() {
    }

    public static void show(Activity activity) {
        initPalette(activity);
        try {
            g project = resolveProject(activity);
            if (project == null) {
                Toast.makeText(activity, "未找到当前项目", Toast.LENGTH_SHORT).show();
                return;
            }
            File projectDir = project.j();
            // Re-read app.json so edits made in the manifest editor / MCP are picked up.
            try {
                g refreshed = new g(projectDir);
                if (refreshed.b() != null) {
                    project = refreshed;
                }
            } catch (Throwable ignored) {
                // keep the editor's cached project info
            }
            AppConfig appConfig = project.b();
            if (appConfig == null) {
                Toast.makeText(activity, "读取项目 app.json 失败", Toast.LENGTH_SHORT).show();
                return;
            }
            BuildConfig config = BuildConfig.load(activity, projectDir);
            showConfigDialog(activity, project, projectDir, appConfig, config);
        } catch (Throwable error) {
            Toast.makeText(activity, "打开打包配置失败: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private static g resolveProject(Activity activity) throws Exception {
        Field field = activity.getClass().getDeclaredField("h");
        field.setAccessible(true);
        Object value = field.get(activity);
        return value instanceof g ? (g) value : null;
    }

    // ------------------------------------------------------------------ UI helpers

    private static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    private static GradientDrawable round(Context context, int color, float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(context, radiusDp));
        return bg;
    }

    private static GradientDrawable roundedTop(Context context, int color, float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        float r = dp(context, radiusDp);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return bg;
    }

    private static LinearLayout.LayoutParams matchWrap(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        return lp;
    }

    private static void applySelectableBackground(View view) {
        Ui.pressable(view);
    }

    /** 40x4dp bottom-sheet handle, matching the project's other bottom sheets. */
    private static View sheetHandle(Context context) {
        View handle = new View(context);
        handle.setBackground(round(context, Ui.withAlpha(COLOR_SUB, 0.4f), 2f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(context, 40), dp(context, 4));
        lp.topMargin = dp(context, 10);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        handle.setLayoutParams(lp);
        return handle;
    }

    private static Dialog showSheet(Activity activity, View content, boolean animate) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setWindowAnimations(0x7f120009); // @style/Animation.Design.BottomSheetDialog
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.45f;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            View decor = window.getDecorView();
            decor.setOnApplyWindowInsetsListener((v, insets) -> {
                int bottom = bottomInset(insets);
                content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                        content.getPaddingRight(), bottom);
                return insets;
            });
            decor.requestApplyInsets();
        }
        return dialog;
    }

    private static int bottomInset(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Insets30.bottom(insets);
        }
        return insets.getSystemWindowInsetBottom();
    }

    private static final class Insets30 {
        static int bottom(WindowInsets insets) {
            return insets.getInsets(WindowInsets.Type.systemBars()).bottom;
        }
    }

    private static LinearLayout sectionHeader(Context context, String title, String trailing) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10));
        TextView text = new TextView(context);
        text.setText(title);
        text.setTextColor(COLOR_ACCENT);
        text.setTextSize(14);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) {
            TextView right = new TextView(context);
            right.setText(trailing);
            right.setTextColor(COLOR_SUB);
            right.setTextSize(12);
            box.addView(right);
        }
        return box;
    }

    private static LinearLayout makeCard(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        return card;
    }

    private static void addDivider(LinearLayout parent) {
        View divider = new View(parent.getContext());
        divider.setBackgroundColor(COLOR_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(parent.getContext(), 0.7f)));
        lp.leftMargin = dp(parent.getContext(), 18);
        lp.rightMargin = dp(parent.getContext(), 18);
        parent.addView(divider, lp);
    }

    private interface OnChecked {
        void onChecked(boolean checked);
    }

    private interface OnClick {
        void onClick();
    }

    private static final class SwitchRow {
        LinearLayout row;
        Material3Switch toggle;

        void setInteractive(boolean enabled) {
            row.setAlpha(enabled ? 1f : 0.42f);
            row.setClickable(enabled);
            toggle.setEnabled(enabled);
        }
    }

    /** 82dp row: 16.5sp bold title + 12sp summary + Material3 capsule switch. */
    private static SwitchRow addSwitchRow(LinearLayout card, String title, String desc,
                                          boolean checked, final OnChecked listener) {
        final Context context = card.getContext();
        final SwitchRow holder = new SwitchRow();
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 82));
        row.setPadding(dp(context, 18), dp(context, 13), dp(context, 10), dp(context, 13));
        row.setClickable(true);
        applySelectableBackground(row);

        LinearLayout textBox = new LinearLayout(context);
        textBox.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setTextSize(16.5f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        textBox.addView(titleView);
        TextView descView = new TextView(context);
        descView.setText(desc);
        descView.setTextColor(COLOR_SUB);
        descView.setTextSize(12);
        descView.setLineSpacing(dp(context, 1), 1f);
        descView.setPadding(0, dp(context, 3), 0, 0);
        textBox.addView(descView);
        row.addView(textBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Material3Switch toggle = new Material3Switch(context);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        toggle.setChecked(checked, false);
        toggle.setOnCheckedChangeListener((buttonView, isChecked) -> listener.onChecked(isChecked));
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                dp(context, 60), dp(context, 40));
        toggleLp.leftMargin = dp(context, 10);
        row.addView(toggle, toggleLp);
        row.setOnClickListener(v -> toggle.setChecked(!toggle.isChecked()));

        card.addView(row, matchWrap(0));
        holder.row = row;
        holder.toggle = toggle;
        return holder;
    }

    private static void addNavRow(LinearLayout card, String title, String desc, final OnClick onClick) {
        Context context = card.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 18), dp(context, 16), dp(context, 14), dp(context, 16));
        row.setClickable(true);
        applySelectableBackground(row);

        LinearLayout textBox = new LinearLayout(context);
        textBox.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setTextSize(17);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        textBox.addView(titleView);
        TextView descView = new TextView(context);
        descView.setText(desc);
        descView.setTextColor(COLOR_SUB);
        descView.setTextSize(13);
        descView.setPadding(0, dp(context, 4), 0, 0);
        textBox.addView(descView);
        row.addView(textBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(context);
        chevron.setText("›");
        chevron.setTextColor(COLOR_SUB);
        chevron.setTextSize(30);
        row.addView(chevron);
        row.setOnClickListener(v -> onClick.onClick());
        card.addView(row, matchWrap(0));
    }

    private static TextView actionButton(Context context, String label, boolean primary) {
        TextView view = Ui.label(context, label,
                primary ? Ui.C_ON_PRIMARY : COLOR_TEXT, 17f, true);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(context, 56));
        view.setBackground(Ui.round(context, primary ? COLOR_ACCENT : COLOR_FIELD, 16f));
        Ui.pressable(view);
        return view;
    }

    private static void setActionButton(TextView button, String label, boolean enabled) {
        button.setText(label);
        button.setAlpha(enabled ? 1f : 0.45f);
    }

    /** ScrollView that never grows past its max height, so a WRAP_CONTENT dialog stays on screen. */
    private static final class MaxHeightScrollView extends ScrollView {
        private int maxHeight;

        MaxHeightScrollView(Context context) {
            super(context);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        void setMaxHeight(int px) {
            maxHeight = px;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            if (maxHeight > 0 && (mode == MeasureSpec.UNSPECIFIED || size > maxHeight)) {
                heightMeasureSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    // ------------------------------------------------------------------ config dialog

    private static void showConfigDialog(final Activity activity, final g project,
                                         final File projectDir, final AppConfig appConfig,
                                         final BuildConfig config) {
        final Context context = activity;
        final Dialog[] dialogHolder = new Dialog[1];

        final LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.roundedTop(context, COLOR_SHEET, Ui.RADIUS_SHEET));
        root.addView(sheetHandle(context));

        String appName = appConfig.getName() == null || appConfig.getName().isEmpty()
                ? "未命名项目" : appConfig.getName();
        String versionName = appConfig.getVersionName() == null || appConfig.getVersionName().isEmpty()
                ? "1.0.0" : appConfig.getVersionName();

        // ---- header: 24sp bold title + 13sp subtitle + 44dp round close
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(context, 22), dp(context, 12), dp(context, 14), dp(context, 10));
        LinearLayout titleBox = new LinearLayout(context);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.label(context, "打包配置", COLOR_TEXT, 24f, true);
        titleBox.addView(title);
        TextView subtitle = Ui.label(context,
                appName + " · v" + versionName + " · " + safe(appConfig.getPackageName()),
                COLOR_SUB, 13f, false);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TruncateAt.MIDDLE);
        subtitle.setPadding(0, dp(context, 4), 0, 0);
        titleBox.addView(subtitle);
        header.addView(titleBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View close = Ui.iconButton(context, "fusion_ic_close", COLOR_SUB, null);
        close.setBackground(Ui.round(context, COLOR_FIELD, 99f));
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)));
        header.addView(close);
        root.addView(header);

        // ---- single scrollable column (NestedScrollView semantics: no accidental sheet dismiss)
        final int maxBodyHeight = (int) (activity.getResources().getDisplayMetrics()
                .heightPixels * 0.56f);
        final MaxHeightScrollView scroll = new MaxHeightScrollView(context);
        scroll.setMaxHeight(maxBodyHeight);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(context, 18), dp(context, 8), dp(context, 18), dp(context, 12));
        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(sectionHeader(context, "打包选项", "仅对当前项目生效"));
        LinearLayout options = makeCard(context);
        final SwitchRow[] guardHolder = new SwitchRow[1];
        addSwitchRow(options, "加密 Lua", "页面与模块脚本编译为字节码，保护源码",
                config.encryptionLua, checked -> {
                    config.encryptionLua = checked;
                    saveConfig(context, projectDir, config);
                    if (guardHolder[0] != null) {
                        guardHolder[0].setInteractive(checked);
                    }
                });
        addDivider(options);
        SwitchRow guard = addSwitchRow(options, "页面安全校验",
                "为每个页面注入包名校验（需开启加密 Lua）",
                config.pagePackageGuard, checked -> {
                    config.pagePackageGuard = checked;
                    saveConfig(context, projectDir, config);
                });
        guard.setInteractive(config.encryptionLua);
        guardHolder[0] = guard;
        addDivider(options);
        addSwitchRow(options, "资源清理优化", "移除未引用的模块资源与说明，减小安装包体积",
                config.optimizeApk, checked -> {
                    config.optimizeApk = checked;
                    saveConfig(context, projectDir, config);
                });
        addDivider(options);
        addSwitchRow(options, "APK 性能优化", "resources.arsc 4 字节对齐；媒体资源不压缩且 4K 对齐",
                config.apkPerformance, checked -> {
                    config.apkPerformance = checked;
                    saveConfig(context, projectDir, config);
                });
        addDivider(options);
        addSwitchRow(options, "DEX 迁移", "将 assets/libs 下的 DEX 合并到 APK 根目录",
                config.dexMigration, checked -> {
                    config.dexMigration = checked;
                    saveConfig(context, projectDir, config);
                });
        addDivider(options);
        addSwitchRow(options, "Lua 转 SO", "把 Lua 编译进 native 库（实验性功能）",
                config.luaToSo, checked -> {
                    config.luaToSo = checked;
                    saveConfig(context, projectDir, config);
                });
        addDivider(options);
        addSwitchRow(options, "打包后自动安装", "打包成功后自动拉起系统安装器",
                config.autoInstall, checked -> {
                    config.autoInstall = checked;
                    saveConfig(context, projectDir, config);
                });
        body.addView(options);

        TextView signHeading = Ui.label(context, "签名", COLOR_SUB, 13f, false);
        signHeading.setPadding(dp(context, 4), dp(context, 20), dp(context, 4), dp(context, 10));
        body.addView(signHeading);
        LinearLayout signCard = makeCard(context);
        addNavRow(signCard, "签名配置", signingSummary(projectDir), () -> {
            saveConfig(context, projectDir, config);
            if (dialogHolder[0] != null) {
                dialogHolder[0].dismiss();
            }
            startSigning(activity, projectDir);
        });
        body.addView(signCard);

        TextView hint = new TextView(context);
        hint.setText("修改后自动保存，只对当前项目生效。");
        hint.setTextColor(COLOR_SUB);
        hint.setTextSize(13);
        hint.setPadding(dp(context, 4), dp(context, 16), dp(context, 4), 0);
        body.addView(hint);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- fixed footer: cancel 0.32 + start 0.68, 56dp buttons with 16dp corners
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 16));
        final TextView cancel = actionButton(context, "取消", false);
        final TextView start = actionButton(context, "开始打包", true);
        footer.addView(cancel, new LinearLayout.LayoutParams(0, dp(context, 56), 0.32f));
        LinearLayout.LayoutParams startLp = new LinearLayout.LayoutParams(
                0, dp(context, 56), 0.68f);
        startLp.leftMargin = dp(context, 12);
        footer.addView(start, startLp);
        root.addView(footer);

        Dialog dialog = showSheet(activity, root, true);
        dialogHolder[0] = dialog;
        close.setOnClickListener(v -> dialog.dismiss());
        cancel.setOnClickListener(v -> dialog.dismiss());
        start.setOnClickListener(v -> {
            saveConfig(activity, projectDir, config);
            dialog.dismiss();
            startBuild(activity, project, projectDir, appConfig, config);
        });
    }

    private static void saveConfig(Context context, File projectDir, BuildConfig config) {
        try {
            config.save(projectDir);
        } catch (Throwable error) {
            Toast.makeText(context, "保存打包配置失败: " + error.getMessage(),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String signingSummary(File projectDir) {
        try {
            ProjectSigningConfig.Data data = ProjectSigningConfig.load(projectDir);
            String label = data.schemeEnum().label;
            if (data.isJks()) {
                String alias = TextUtils.isEmpty(data.keyAlias) ? "未设置别名" : data.keyAlias;
                return "项目 JKS · " + alias + " · " + label;
            }
            return "IDE 默认签名 · " + label;
        } catch (Throwable error) {
            return "IDE 默认签名";
        }
    }

    private static void startSigning(Activity activity, File projectDir) {
        try {
            Intent intent = new Intent(activity, SigningActivity.class);
            intent.putExtra("project_dir", projectDir.getAbsolutePath());
            activity.startActivity(intent);
        } catch (Throwable error) {
            Toast.makeText(activity, "无法打开签名配置: " + error.getMessage(),
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ build + log window

    private static void startBuild(final Activity activity, final g project, final File projectDir,
                                   final AppConfig appConfig, final BuildConfig config) {
        FlowDiag.markBuildStart();
        FlowDiag.event("startBuild begin, activity=" + activity.getClass().getSimpleName());
        initPalette(activity);
        try {
            File releaseDir = activity.getExternalFilesDir("release");
            if (releaseDir == null) {
                releaseDir = new File(activity.getFilesDir(), "release");
            }
            //noinspection ResultOfMethodCallIgnored
            releaseDir.mkdirs();
            final String appName = appConfig.getName() == null || appConfig.getName().isEmpty()
                    ? "App" : appConfig.getName();
            final String versionName = appConfig.getVersionName() == null
                    || appConfig.getVersionName().isEmpty()
                    ? "1.0.0" : appConfig.getVersionName();
            String stamp = new SimpleDateFormat("MMdd_HHmmss_SSS", Locale.US)
                    .format(new Date());
            final File outputApk = new File(releaseDir,
                    appName + "_" + versionName + "_" + stamp + "_release.apk");
            final File coreApk = resolveCoreApk(activity);
            if (coreApk == null || !coreApk.isFile()) {
                Toast.makeText(activity, "核心模板 APK 不存在，无法打包", Toast.LENGTH_LONG).show();
                return;
            }
            final h luaSupport = resolveLuaSupport(activity);

            final Context context = activity;
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            final int[] state = {STATE_BUILDING};
            final boolean[] showing = {true};
            final boolean[] autoInstalled = {false};

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackground(Ui.roundedTop(context, COLOR_SHEET, Ui.RADIUS_SHEET));
            root.addView(sheetHandle(context));

            // ---- header: 24sp bold title + 13sp subtitle + status badge
            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(dp(context, 22), dp(context, 12), dp(context, 18), dp(context, 12));
            LinearLayout titleBox = new LinearLayout(context);
            titleBox.setOrientation(LinearLayout.VERTICAL);
            TextView title = Ui.label(context, "打包日志", COLOR_TEXT, 24f, true);
            titleBox.addView(title);
            TextView subtitle = Ui.label(context, appName + " · v" + versionName,
                    COLOR_SUB, 13f, false);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(TruncateAt.MIDDLE);
            subtitle.setPadding(0, dp(context, 4), 0, 0);
            titleBox.addView(subtitle);
            header.addView(titleBox, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final TextView statusChip = new TextView(context);
            statusChip.setText("打包中…");
            statusChip.setTextSize(13);
            statusChip.setTypeface(Typeface.DEFAULT_BOLD);
            statusChip.setPadding(dp(context, 14), dp(context, 6), dp(context, 14), dp(context, 6));
            header.addView(statusChip);
            root.addView(header);

            // ---- log area: 16dp side margin, monospace 12.5sp, 3dp line spacing
            final ScrollView logScroll = new ScrollView(context);
            logScroll.setBackgroundColor(COLOR_DEEP);
            logScroll.setFillViewport(true);
            final TextView logView = new TextView(context);
            logView.setTextColor(COLOR_TEXT);
            logView.setTextSize(12.5f);
            logView.setTypeface(Typeface.MONOSPACE);
            logView.setLineSpacing(dp(context, 3), 1f);
            logView.setPadding(dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 18));
            logView.setTextIsSelectable(true);
            logScroll.addView(logView, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.48f));
            scrollLp.leftMargin = dp(context, 16);
            scrollLp.rightMargin = dp(context, 16);
            root.addView(logScroll, scrollLp);

            // Pause auto-scroll while the user is reading older lines; resume at the bottom.
            final boolean[] autoScroll = {true};
            logScroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) ->
                    autoScroll[0] = !v.canScrollVertically(1));

            // ---- footer: background 0.34 + state-driven primary action 0.66
            LinearLayout footer = new LinearLayout(context);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 16));
            final TextView secondary = actionButton(context, "后台运行", false);
            final TextView primary = actionButton(context, "正在打包…", true);
            footer.addView(secondary, new LinearLayout.LayoutParams(0, dp(context, 56), 0.34f));
            LinearLayout.LayoutParams primaryLp = new LinearLayout.LayoutParams(
                    0, dp(context, 56), 0.66f);
            primaryLp.leftMargin = dp(context, 12);
            footer.addView(primary, primaryLp);
            root.addView(footer);

            final Runnable applyState = () -> {
                if (state[0] == STATE_BUILDING) {
                    styleStatus(statusChip, "打包中…", COLOR_ACCENT,
                            Ui.withAlpha(COLOR_ACCENT, 0.14f));
                    setActionButton(primary, "正在打包…", false);
                } else {
                    boolean ok = state[0] == STATE_SUCCESS;
                    styleStatus(statusChip, ok ? "打包完成" : "打包失败",
                            ok ? COLOR_GREEN : COLOR_RED,
                            Ui.withAlpha(ok ? COLOR_GREEN : COLOR_RED, 0.14f));
                    setActionButton(primary, ok ? "安装 APK" : "重新打包", true);
                    statusChip.animate().scaleX(1.08f).scaleY(1.08f).setDuration(110)
                            .withEndAction(() -> statusChip.animate()
                                    .scaleX(1f).scaleY(1f).setDuration(110).start()).start();
                }
            };

            final Dialog logDialog = showSheet(activity, root, true);
            logDialog.setCanceledOnTouchOutside(false);
            logDialog.setOnDismissListener(d -> {
                showing[0] = false;
                if (state[0] == STATE_BUILDING) {
                    Toast.makeText(activity, "打包在后台继续，完成后会提示", Toast.LENGTH_SHORT).show();
                }
            });
            applyState.run();

            secondary.setOnClickListener(v -> logDialog.dismiss());
            primary.setOnClickListener(v -> {
                if (state[0] == STATE_BUILDING) {
                    return;
                }
                if (state[0] == STATE_SUCCESS) {
                    logDialog.dismiss();
                    installApk(activity, outputApk, projectDir);
                } else {
                    logDialog.dismiss();
                    BuildUi.show(activity);
                }
            });

            final c builder = new c(activity, project, coreApk, outputApk, luaSupport);
            builder.g(new c.a() {
                @Override
                public void a(final String error) {
                    mainHandler.post(() -> {
                        if (state[0] != STATE_BUILDING) {
                            return;
                        }
                        state[0] = STATE_FAILED;
                        applyState.run();
                        if (!showing[0]) {
                            Toast.makeText(activity, "打包失败: " + error, Toast.LENGTH_LONG).show();
                        }
                    });
                }

                @Override
                public void b(final File file) {
                    mainHandler.post(() -> {
                        FlowDiag.event("build success callback, showing=" + showing[0]);
                        if (state[0] != STATE_BUILDING) {
                            return;
                        }
                        state[0] = STATE_SUCCESS;
                        applyState.run();
                        if (!showing[0]) {
                            Toast.makeText(activity, "打包成功: " + file.getName(),
                                    Toast.LENGTH_LONG).show();
                        }
                        if (config.autoInstall && !autoInstalled[0]) {
                            autoInstalled[0] = true;
                            installApk(activity, file, projectDir);
                        }
                    });
                }

                @Override
                public void c(final String prompt) {
                    mainHandler.post(() -> {
                        appendLog(logView, prompt);
                        if (autoScroll[0]) {
                            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
                        }
                    });
                }
            });
            builder.b();
        } catch (Throwable error) {
            Toast.makeText(activity, "启动打包失败: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private static void styleStatus(TextView chip, String text, int color, int background) {
        chip.setText(text);
        chip.setTextColor(color);
        chip.setBackground(Ui.round(chip.getContext(), background, Ui.RADIUS_PILL));
    }

    private static void appendLog(TextView view, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String line = text.endsWith("\n") ? text : text + "\n";
        String trim = text.trim();
        int color = COLOR_LOG;
        if (trim.startsWith("✗") || trim.startsWith("错误") || trim.startsWith("异常")
                || trim.contains("打包失败")) {
            color = COLOR_RED;
        } else if (trim.startsWith("✓") || trim.contains("打包成功") || trim.startsWith("=====")) {
            color = COLOR_GREEN;
        } else if (trim.startsWith("[")) {
            color = COLOR_LOG_STEP;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(line);
        sb.setSpan(new ForegroundColorSpan(color), 0, line.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.append(sb);
    }

    private static h resolveLuaSupport(Activity activity) {
        try {
            Method method = activity.getClass().getMethod("getLuaSupport");
            Object value = method.invoke(activity);
            if (value instanceof h) {
                return (h) value;
            }
        } catch (Throwable ignored) {
            // Lua compilation will be reported by the builder if needed
        }
        return null;
    }

    private static File resolveCoreApk(Context context) {
        try {
            File prepared = com.android.aluaide.next.NextApp.ensureCoreApk(context);
            if (prepared != null && prepared.isFile()) {
                return prepared;
            }
        } catch (Throwable ignored) {
            // fall through
        }
        try {
            Class<?> cls = Class.forName("com.android.aluaide.c.e.a");
            Method method = cls.getMethod("b", Context.class);
            Object value = method.invoke(null, context);
            if (value instanceof File) {
                return (File) value;
            }
        } catch (Throwable ignored) {
            // fall through
        }
        return null;
    }

    private static void installApk(Activity activity, File apk, File projectDir) {
        FlowDiag.event("installApk called");
        if (activity == null || activity.isFinishing()) {
            return;
        }
        // The editor keeps its own "currently open project" marker (see InstallReturnGuard),
        // so nothing has to be recorded here before handing the APK to the system installer.
        InstallReturnGuard.startInstaller(activity, apk);
    }
}
