package com.android.aluaide.next;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 运行在 :crash 独立进程中，主进程被杀也能展示 */
public class CrashViewActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String text = getIntent().getStringExtra("trace");
        if (text == null || text.isEmpty()) text = CrashRecorder.lastCrash;
        if (text == null || text.isEmpty()) text = "无异常文本（可能是原生层崩溃，日志位于应用私有目录 files/logs/FusionApp_crash.log）";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 28, 28, 28);

        TextView title = new TextView(this);
        title.setText("启动异常（请截图或点下方复制）");
        title.setTextSize(18f);
        title.setPadding(0, 0, 0, 12);
        root.addView(title);

        ScrollView sv = new ScrollView(this);
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(11f);
        body.setTextIsSelectable(true);
        body.setMovementMethod(new ScrollingMovementMethod());
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button copy = new Button(this);
        copy.setText("复制堆栈");
        final String t = text;
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("crash", t));
        });
        root.addView(copy);

        setContentView(root);
    }
}
