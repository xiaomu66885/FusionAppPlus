package com.android.aluaide.project;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Material 3 capsule switch: 52x32dp rounded track with a circular white thumb
 * that grows and slides when checked. The whole option row is the touch target;
 * this view is non-clickable inside build option rows.
 */
public final class Material3Switch extends View {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(Material3Switch view, boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final float density;
    private int checkedTrackColor = Ui.C_ACCENT;
    private int uncheckedTrackColor = Ui.withAlpha(Ui.C_SUB, 0.4f);
    private int thumbColor = Color.WHITE;
    private boolean checked;
    private float progress;
    private ValueAnimator animator;
    private OnCheckedChangeListener listener;

    public Material3Switch(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        checkedTrackColor = Ui.accent(context);
        uncheckedTrackColor = Ui.withAlpha(Ui.subText(context), 0.4f);
    }

    public void setSwitchColors(int unchecked, int checkedColor, int thumb) {
        uncheckedTrackColor = unchecked;
        checkedTrackColor = checkedColor;
        thumbColor = thumb;
        invalidate();
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
        this.listener = listener;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean value) {
        setChecked(value, true);
    }

    public void setChecked(boolean value, boolean notify) {
        boolean changed = checked != value;
        checked = value;
        float target = checked ? 1f : 0f;
        if (isAttachedToWindow() && isLaidOut() && isEnabled()) {
            animateTo(target);
        } else {
            cancelAnimator();
            progress = target;
            invalidate();
        }
        if (changed && notify && listener != null) {
            listener.onCheckedChanged(this, checked);
        }
    }

    public void toggle() {
        setChecked(!checked);
    }

    private void cancelAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private void animateTo(float target) {
        cancelAnimator();
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(180L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            progress = (Float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(resolveSize((int) dp(60), widthMeasureSpec),
                resolveSize((int) dp(40), heightMeasureSpec));
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        super.onDetachedFromWindow();
    }

    private float dp(float value) {
        return value * density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float scale = Math.min(1f, Math.min(w / dp(60), h / dp(40)));
        float trackWidth = dp(52) * scale;
        float trackHeight = dp(32) * scale;
        float left = (w - trackWidth) * 0.5f;
        float top = (h - trackHeight) * 0.5f;
        trackRect.set(left, top, left + trackWidth, top + trackHeight);

        paint.setColor(blend(uncheckedTrackColor, checkedTrackColor, progress));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(trackRect, trackHeight * 0.5f, trackHeight * 0.5f, paint);

        float radius = dp(10f + 2f * progress) * scale;
        float centerX = left + trackHeight * 0.5f + progress * (trackWidth - trackHeight);
        float centerY = top + trackHeight * 0.5f;
        paint.setColor((thumbColor & 0x00FFFFFF) | 0x26000000);
        canvas.drawCircle(centerX, centerY + dp(0.8f) * scale, radius + dp(1f) * scale, paint);
        paint.setColor(thumbColor);
        canvas.drawCircle(centerX, centerY, radius, paint);
    }

    private static int blend(int from, int to, float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * f);
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * f);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * f);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * f);
        return Color.argb(a, r, g, b);
    }
}
