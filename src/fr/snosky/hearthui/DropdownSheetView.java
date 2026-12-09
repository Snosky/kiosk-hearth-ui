// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import me.jxl.kiosk.plugins.KsTheme;

/**
 * Adaptive native Hearth UI Dropdown / Picker overlay for {@code input_select} and {@code select}.
 *
 * <p>Centered floating card on tablets; full-width bottom sheet on compact displays.
 */
final class DropdownSheetView extends FrameLayout {
    interface Listener {
        void onOptionPicked(String option);
        void onDismiss();
    }

    private final boolean compactDevice;
    private final String paletteOption;
    private final Typeface customTypeface;
    private final HearthI18n i18n;
    private final Listener listener;

    private final LinearLayout sheet;
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView closeButton;
    private final LinearLayout optionsContainer;

    private KsTheme ksTheme;
    private String title;
    private String selectedOption = "";
    private List<String> options = new ArrayList<>();
    private boolean loading = true;

    DropdownSheetView(
        Context context,
        KsTheme ksTheme,
        boolean compactDevice,
        String paletteOption,
        Typeface customTypeface,
        HearthI18n i18n,
        String initialTitle,
        Listener listener
    ) {
        super(context);
        this.ksTheme = ksTheme;
        this.compactDevice = compactDevice;
        this.paletteOption = paletteOption;
        this.customTypeface = customTypeface;
        this.i18n = i18n;
        this.title = initialTitle;
        this.listener = listener;

        setOnClickListener(v -> safeRun(listener::onDismiss));

        sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(context);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(context);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        subtitleView = new TextView(context);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleView);
        titleCol.addView(subtitleView);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        closeButton = new TextView(context);
        closeButton.setText("\u2715");
        closeButton.setGravity(Gravity.CENTER);
        closeButton.setOnClickListener(v -> safeRun(listener::onDismiss));
        int closeSize = ksTheme.px(36);
        header.addView(closeButton, new LinearLayout.LayoutParams(closeSize, closeSize));

        LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        headParams.bottomMargin = ksTheme.px(compactDevice ? 8 : 12);
        sheet.addView(header, headParams);

        optionsContainer = new LinearLayout(context);
        optionsContainer.setOrientation(LinearLayout.VERTICAL);

        int screenH = context.getResources().getDisplayMetrics().heightPixels;
        int maxListH = Math.round(screenH * (compactDevice ? 0.64f : 0.56f));
        ScrollView boundedScroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxListH, MeasureSpec.AT_MOST));
            }
        };
        boundedScroll.setVerticalScrollBarEnabled(false);
        boundedScroll.addView(optionsContainer, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        sheet.addView(boundedScroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams sheetParams;
        if (compactDevice) {
            sheetParams = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            int side = ksTheme.px(10);
            sheetParams.setMargins(side, 0, side, ksTheme.px(8));
        } else {
            int width = Math.min(ksTheme.px(420), screenW - ksTheme.px(48));
            sheetParams = new FrameLayout.LayoutParams(width, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        }
        addView(sheet, sheetParams);

        render();
    }

    void updateData(String nextTitle, String currentOption, List<String> nextOptions) {
        if (nextTitle != null && !nextTitle.trim().isEmpty()) {
            this.title = nextTitle.trim();
        }
        this.selectedOption = currentOption == null ? "" : currentOption;
        this.options = nextOptions == null ? new ArrayList<>() : new ArrayList<>(nextOptions);
        this.loading = false;
        render();
    }

    void onHostThemeChanged(KsTheme nextTheme) {
        this.ksTheme = nextTheme;
        render();
    }

    private void render() {
        boolean dark = ksTheme.isDark();
        HearthPalette p = HearthPalette.resolve(paletteOption, dark, ksTheme);

        setBackgroundColor(Color.argb(dark ? 156 : 112, 0, 0, 0));

        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(HearthPalette.withAlpha(p.surface, compactDevice ? 252 : 244));
        sheetBg.setCornerRadius(ksTheme.px(22));
        sheetBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.border, dark ? 56 : 42));
        sheet.setBackground(sheetBg);
        int pad = ksTheme.px(compactDevice ? 14 : 18);
        sheet.setPadding(pad, pad, pad, pad);

        styleText(titleView, compactDevice ? 16f : 18f, true, p.text);
        titleView.setText(title);
        styleText(subtitleView, 12.5f, false, p.muted);
        subtitleView.setText(loading
            ? i18n.get("cards.dropdown_loading", "Loading options\u2026")
            : (selectedOption.isEmpty()
                ? i18n.get("cards.dropdown_select", "Select an option")
                : (i18n.get("cards.dropdown_current_prefix", "Current: ") + selectedOption)));

        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(HearthPalette.withAlpha(p.surfaceElevated, 220));
        closeButton.setBackground(closeBg);
        styleText(closeButton, 14f, true, p.muted);

        optionsContainer.removeAllViews();
        if (loading) {
            TextView msg = new TextView(getContext());
            styleText(msg, 14f, false, p.muted);
            msg.setText(i18n.get("cards.dropdown_reading", "Reading Home Assistant state\u2026"));
            msg.setPadding(ksTheme.px(6), ksTheme.px(12), ksTheme.px(6), ksTheme.px(12));
            optionsContainer.addView(msg);
            return;
        }
        if (options.isEmpty()) {
            TextView empty = new TextView(getContext());
            styleText(empty, 14f, false, p.muted);
            empty.setText(i18n.get("cards.dropdown_empty", "No options available for this entity."));
            empty.setPadding(ksTheme.px(6), ksTheme.px(12), ksTheme.px(6), ksTheme.px(12));
            optionsContainer.addView(empty);
            return;
        }

        for (int i = 0; i < options.size(); i++) {
            final String opt = options.get(i);
            boolean active = opt.equals(selectedOption);
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(ksTheme.px(compactDevice ? 46 : 50));

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(active ? p.accentSoft : HearthPalette.withAlpha(p.surfaceElevated, dark ? 185 : 225));
            rowBg.setCornerRadius(ksTheme.px(14));
            rowBg.setStroke(
                Math.max(1, ksTheme.px(1)),
                active ? HearthPalette.withAlpha(p.accent, 145) : HearthPalette.withAlpha(p.border, dark ? 34 : 26)
            );
            row.setBackground(rowBg);
            row.setPadding(ksTheme.px(12), ksTheme.px(8), ksTheme.px(12), ksTheme.px(8));

            Drawable glyph = safeIcon(ksTheme, pickOptionIcon(opt, active), active ? "primary" : "onSurfaceVariant");
            if (glyph != null) {
                glyph.setTint(active ? p.accent : p.muted);
                ImageView iv = new ImageView(getContext());
                iv.setImageDrawable(glyph);
                int iconPx = ksTheme.px(20);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(iconPx, iconPx);
                ip.rightMargin = ksTheme.px(12);
                row.addView(iv, ip);
            }

            TextView label = new TextView(getContext());
            styleText(label, compactDevice ? 14.5f : 15.5f, active, p.text);
            label.setText(opt);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(label, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            if (active) {
                TextView check = new TextView(getContext());
                styleText(check, 15f, true, p.accent);
                check.setText("\u2713");
                row.addView(check);
            }

            row.setOnClickListener(v -> safeRun(() -> listener.onOptionPicked(opt)));

            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) rp.topMargin = ksTheme.px(7);
            optionsContainer.addView(row, rp);
        }
    }

    private void styleText(TextView tv, float sp, boolean bold, int color) {
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (customTypeface != null) {
            tv.setTypeface(customTypeface, bold ? Typeface.BOLD : Typeface.NORMAL);
        } else {
            try {
                tv.setTypeface(ksTheme.typeface(bold ? 600 : 400));
            } catch (LinkageError ignored) {
                tv.setTypeface(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
            }
        }
    }

    private static Drawable safeIcon(KsTheme theme, String mdi, String role) {
        try {
            return theme.icon(mdi, role);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String pickOptionIcon(String option, boolean active) {
        String lower = option == null ? "" : option.toLowerCase(Locale.ROOT);
        if (lower.contains("off") || lower.contains("arr\u00eat") || lower.contains("d\u00e9sactiv") || lower.contains("none") || lower.contains("aucun")) {
            return "mdi:power-standby";
        }
        if (lower.contains("auto")) return "mdi:auto-fix";
        if (lower.contains("min") || lower.contains("continu") || lower.contains("hour") || lower.contains("heure")) return "mdi:timer-outline";
        if (lower.contains("night") || lower.contains("nuit") || lower.contains("calm") || lower.contains("calme") || lower.contains("sleep") || lower.contains("sommeil")) return "mdi:weather-night";
        if (lower.contains("mix") || lower.contains("music") || lower.contains("musique") || lower.contains("ambient") || lower.contains("ambiance")) return "mdi:music-note";
        if (lower.contains("christmas") || lower.contains("no\u00ebl")) return "mdi:pine-tree";
        if (lower.contains("halloween")) return "mdi:pumpkin";
        if (lower.contains("vacation") || lower.contains("vacances") || lower.contains("away") || lower.contains("absent")) return "mdi:airplane";
        return active ? "mdi:radiobox-marked" : "mdi:radiobox-blank";
    }

    private static void safeRun(Runnable r) {
        try {
            if (r != null) r.run();
        } catch (Throwable ignored) {}
    }
}
