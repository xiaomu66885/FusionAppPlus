package com.android.aluaide.mcp;

import android.content.Context;
import android.content.Intent;

/** Preference click listener that opens the MCP settings screen. */
public final class McpEntry implements androidx.preference.Preference.OnPreferenceClickListener {
    @Override
    public boolean onPreferenceClick(androidx.preference.Preference preference) {
        try {
            Context context = preference.getContext();
            context.startActivity(new Intent(context, McpSettingsActivity.class));
        } catch (Throwable ignored) {
            // ignore
        }
        return true;
    }
}
