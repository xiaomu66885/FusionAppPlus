package com.android.aluaide.core;

import android.view.KeyEvent;

import com.android.aluaide.core.ui.fragment.IFusionPage;

import java.lang.reflect.Method;

/**
 * IFusionPage#onFragmentKeyDown 在模板 jar 中带有 ACC_SYNTHETIC 标记，
 * javac/Kotlin 都会隐藏 Java synthetic 方法，这里通过反射桥接，
 * 保持与旧 FusionActivity 相同的调用行为。
 */
public final class FusionFragmentCompat {
    private static final Method ON_FRAGMENT_KEY_DOWN;

    static {
        Method method = null;
        try {
            method = IFusionPage.class.getMethod("onFragmentKeyDown", int.class, KeyEvent.class);
        } catch (Throwable ignored) {
        }
        ON_FRAGMENT_KEY_DOWN = method;
    }

    private FusionFragmentCompat() {
    }

    public static boolean onFragmentKeyDown(Object fragment, int keyCode, KeyEvent event) {
        if (!(fragment instanceof IFusionPage) || ON_FRAGMENT_KEY_DOWN == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(ON_FRAGMENT_KEY_DOWN.invoke(fragment, keyCode, event));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
