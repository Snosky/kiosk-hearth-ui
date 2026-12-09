// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import me.jxl.kiosk.plugins.KsTheme;

/**
 * Compact native Thermostat modal overlay for Hearth UI.
 *
 * <p>Displays current temperature, target setpoint with +/- stepper, optional window-open warning,
 * and HVAC mode controls styled with the active Hearth UI / Kiosk Satellite palette.
 */
final class ClimateSheetView extends FrameLayout {
    interface Listener {
        void onSetTemperature(double targetTemp);
        void onSetHvacMode(String hvacMode);
        void onDismiss();
    }

    private final boolean compactDevice;
    private final String paletteOption;
    private final Typeface customTypeface;
    private final HearthI18n i18n;
    private final Listener listener;

    private final LinearLayout sheet;
    private final TextView titleView;
    private final TextView statusBadge;
    private final TextView closeBtn;
    private final TextView windowBanner;
    private final LinearLayout tempPanel;
    private final TextView currentLabelView;
    private final TextView currentTempView;
    private final TextView targetLabelView;
    private final TextView targetTempView;
    private final TextView minusBtn;
    private final TextView plusBtn;
    private final LinearLayout modesRow;

    private KsTheme ksTheme;
    private String title = "Thermostat";
    private double currentTemp = Double.NaN;
    private double targetTemp = 19.0;
    private double minTemp = 7.0;
    private double maxTemp = 28.0;
    private double tempStep = 0.5;
    private String hvacMode = "heat";
    private String hvacAction = "";
    private boolean windowOpen;
    private List<String> hvacModes = Arrays.asList("heat", "off");

    ClimateSheetView(
        Context context,
        KsTheme ksTheme,
        boolean compactDevice,
        String paletteOption,
        Typeface customTypeface,
        HearthI18n i18n,
        Listener listener
    ) {
        super(context);
        this.ksTheme = ksTheme;
        this.compactDevice = compactDevice;
        this.paletteOption = paletteOption;
        this.customTypeface = customTypeface;
        this.i18n = i18n;
        this.listener = listener;

        setOnClickListener(v -> safeRun(listener::onDismiss));

        sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(context);
        header.addView(titleView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        statusBadge = new TextView(context);
        statusBadge.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sbP = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        sbP.rightMargin = ksTheme.px(8);
        header.addView(statusBadge, sbP);

        closeBtn = new TextView(context);
        closeBtn.setText("\u2715");
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        closeBtn.setOnClickListener(v -> safeRun(listener::onDismiss));
        int closePx = ksTheme.px(34);
        header.addView(closeBtn, new LinearLayout.LayoutParams(closePx, closePx));
        sheet.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        windowBanner = new TextView(context);
        windowBanner.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wbP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        wbP.topMargin = ksTheme.px(8);
        sheet.addView(windowBanner, wbP);

        tempPanel = new LinearLayout(context);
        tempPanel.setOrientation(LinearLayout.VERTICAL);

        LinearLayout currentRow = new LinearLayout(context);
        currentRow.setOrientation(LinearLayout.HORIZONTAL);
        currentRow.setGravity(Gravity.CENTER_VERTICAL);

        currentLabelView = new TextView(context);
        currentLabelView.setText(i18n.get("cards.climate_current_temp", "Current temperature"));
        currentRow.addView(currentLabelView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        currentTempView = new TextView(context);
        currentTempView.setGravity(Gravity.END);
        currentRow.addView(currentTempView, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        tempPanel.addView(currentRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout stepperRow = new LinearLayout(context);
        stepperRow.setOrientation(LinearLayout.HORIZONTAL);
        stepperRow.setGravity(Gravity.CENTER_VERTICAL);

        minusBtn = new TextView(context);
        minusBtn.setText("\u2212");
        minusBtn.setGravity(Gravity.CENTER);
        minusBtn.setOnClickListener(v -> nudge(-tempStep));

        LinearLayout targetCol = new LinearLayout(context);
        targetCol.setOrientation(LinearLayout.VERTICAL);
        targetCol.setGravity(Gravity.CENTER);

        targetLabelView = new TextView(context);
        targetLabelView.setText(i18n.get("cards.climate_target_label", "TARGET"));
        targetLabelView.setGravity(Gravity.CENTER);
        targetCol.addView(targetLabelView, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        targetTempView = new TextView(context);
        targetTempView.setGravity(Gravity.CENTER);
        targetCol.addView(targetTempView, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        plusBtn = new TextView(context);
        plusBtn.setText("+");
        plusBtn.setGravity(Gravity.CENTER);
        plusBtn.setOnClickListener(v -> nudge(tempStep));

        int btnSize = ksTheme.px(compactDevice ? 48 : 54);
        stepperRow.addView(minusBtn, new LinearLayout.LayoutParams(btnSize, btnSize));
        stepperRow.addView(targetCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        stepperRow.addView(plusBtn, new LinearLayout.LayoutParams(btnSize, btnSize));

        LinearLayout.LayoutParams stP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stP.topMargin = ksTheme.px(compactDevice ? 10 : 14);
        tempPanel.addView(stepperRow, stP);

        LinearLayout.LayoutParams tpP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tpP.topMargin = ksTheme.px(compactDevice ? 12 : 14);
        sheet.addView(tempPanel, tpP);

        modesRow = new LinearLayout(context);
        modesRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mrP.topMargin = ksTheme.px(compactDevice ? 12 : 14);
        sheet.addView(modesRow, mrP);

        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int modalW = compactDevice
            ? Math.min(ksTheme.px(460), screenW - ksTheme.px(24))
            : Math.min(ksTheme.px(420), screenW - ksTheme.px(44));
        addView(sheet, new FrameLayout.LayoutParams(modalW, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        render();
    }

    void updateState(
        String friendlyName,
        double currentTemp,
        double targetTemp,
        double minTemp,
        double maxTemp,
        double tempStep,
        String hvacMode,
        String hvacAction,
        List<String> modes,
        boolean windowOpen
    ) {
        if (friendlyName != null && !friendlyName.isEmpty()) this.title = friendlyName;
        if (!Double.isNaN(currentTemp)) this.currentTemp = currentTemp;
        if (!Double.isNaN(targetTemp)) this.targetTemp = targetTemp;
        if (!Double.isNaN(minTemp)) this.minTemp = minTemp;
        if (!Double.isNaN(maxTemp) && maxTemp > this.minTemp) this.maxTemp = maxTemp;
        if (!Double.isNaN(tempStep) && tempStep >= 0.1 && tempStep <= 2.0) this.tempStep = tempStep;
        if (hvacMode != null && !hvacMode.isEmpty()) this.hvacMode = hvacMode;
        if (hvacAction != null) this.hvacAction = hvacAction;
        if (modes != null && !modes.isEmpty()) this.hvacModes = orderHvacModes(modes);
        this.windowOpen = windowOpen;
        render();
    }

    void onHostThemeChanged(KsTheme nextTheme) {
        this.ksTheme = nextTheme;
        render();
    }

    private void nudge(double delta) {
        double raw = targetTemp + delta;
        double snapped = Math.round(raw / tempStep) * tempStep;
        double next = Math.max(minTemp, Math.min(maxTemp, Math.round(snapped * 10.0) / 10.0));
        targetTemp = next;
        render();
        safeRun(() -> listener.onSetTemperature(next));
    }

    private void render() {
        boolean dark = ksTheme.isDark();
        HearthPalette p = HearthPalette.resolve(paletteOption, dark, ksTheme);

        setBackgroundColor(Color.argb(dark ? 168 : 118, 0, 0, 0));

        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(HearthPalette.withAlpha(p.surface, compactDevice ? 252 : 246));
        sheetBg.setCornerRadius(ksTheme.px(22));
        sheetBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.border, dark ? 56 : 42));
        sheet.setBackground(sheetBg);
        int pad = ksTheme.px(compactDevice ? 14 : 18);
        sheet.setPadding(pad, pad, pad, pad);

        styleText(titleView, compactDevice ? 16f : 18f, true, p.text);
        titleView.setText(title);
        closeBtn.setTextColor(p.muted);

        boolean heating = "heating".equalsIgnoreCase(hvacAction);
        boolean isOff = "off".equalsIgnoreCase(hvacMode);
        int badgeColor = heating ? p.accent : (isOff ? p.danger : p.success);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(HearthPalette.withAlpha(badgeColor, dark ? 44 : 28));
        sbBg.setCornerRadius(ksTheme.px(12));
        statusBadge.setBackground(sbBg);
        statusBadge.setPadding(ksTheme.px(10), ksTheme.px(4), ksTheme.px(10), ksTheme.px(4));
        styleText(statusBadge, 12f, true, badgeColor);
        statusBadge.setText(heating
            ? i18n.get("cards.climate_status_heating", "Heating")
            : (isOff
                ? i18n.get("cards.climate_mode_off", "Off")
                : i18n.get("cards.climate_status_idle", "Idle")));

        if (windowOpen) {
            windowBanner.setVisibility(VISIBLE);
            GradientDrawable wbBg = new GradientDrawable();
            wbBg.setColor(HearthPalette.withAlpha(0xFFF0B143, dark ? 42 : 30));
            wbBg.setCornerRadius(ksTheme.px(12));
            wbBg.setStroke(Math.max(1, ksTheme.px(1)), 0xB8F0B143);
            windowBanner.setBackground(wbBg);
            windowBanner.setPadding(ksTheme.px(10), ksTheme.px(6), ksTheme.px(10), ksTheme.px(6));
            styleText(windowBanner, 12.5f, true, 0xFFF0B143);
            windowBanner.setText(i18n.get("cards.climate_window_open", "\u26a0 Window open"));
        } else {
            windowBanner.setVisibility(GONE);
        }

        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(HearthPalette.withAlpha(p.surfaceElevated, dark ? 215 : 240));
        panelBg.setCornerRadius(ksTheme.px(16));
        panelBg.setStroke(
            Math.max(1, ksTheme.px(1)),
            heating ? HearthPalette.withAlpha(p.accent, 110) : HearthPalette.withAlpha(p.border, dark ? 44 : 32)
        );
        tempPanel.setBackground(panelBg);
        int panelPad = ksTheme.px(compactDevice ? 12 : 14);
        tempPanel.setPadding(panelPad, panelPad, panelPad, panelPad);

        styleText(currentLabelView, 13f, false, p.muted);
        styleText(currentTempView, compactDevice ? 15f : 16f, true, p.text);
        currentTempView.setText(Double.isNaN(currentTemp)
            ? "\u2014\u00b0C"
            : String.format(Locale.US, "%.1f\u00b0C", currentTemp));

        GradientDrawable minusBg = new GradientDrawable();
        minusBg.setColor(HearthPalette.withAlpha(p.surface, dark ? 235 : 250));
        minusBg.setCornerRadius(ksTheme.px(14));
        minusBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.border, 46));
        minusBtn.setBackground(minusBg);
        styleText(minusBtn, 24f, true, p.text);

        GradientDrawable plusBg = new GradientDrawable();
        plusBg.setColor(HearthPalette.withAlpha(p.surface, dark ? 235 : 250));
        plusBg.setCornerRadius(ksTheme.px(14));
        plusBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.border, 46));
        plusBtn.setBackground(plusBg);
        styleText(plusBtn, 24f, true, p.text);

        styleText(targetLabelView, 11f, true, p.muted);
        styleText(targetTempView, compactDevice ? 28f : 32f, true, isOff ? p.muted : p.accent);
        targetTempView.setText(String.format(Locale.US, "%.1f\u00b0C", targetTemp));

        modesRow.removeAllViews();
        List<String> modes = orderHvacModes(hvacModes);
        int mHeight = ksTheme.px(compactDevice ? 44 : 48);
        for (int i = 0; i < modes.size(); i++) {
            final String mode = modes.get(i);
            boolean active = mode.equalsIgnoreCase(hvacMode);
            boolean offMode = "off".equalsIgnoreCase(mode);

            LinearLayout btn = new LinearLayout(getContext());
            btn.setOrientation(LinearLayout.HORIZONTAL);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(ksTheme.px(10), 0, ksTheme.px(10), 0);

            int fillColor;
            int strokeColor;
            int contentColor;
            if (active && offMode) {
                fillColor = HearthPalette.withAlpha(p.danger, dark ? 52 : 30);
                strokeColor = HearthPalette.withAlpha(p.danger, 165);
                contentColor = p.danger;
            } else if (active) {
                fillColor = p.accent;
                strokeColor = p.accent;
                contentColor = dark ? 0xFF1A1208 : 0xFFFFFFFF;
            } else {
                fillColor = HearthPalette.withAlpha(p.surfaceElevated, dark ? 205 : 235);
                strokeColor = HearthPalette.withAlpha(p.border, 38);
                contentColor = p.text;
            }

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(fillColor);
            bg.setCornerRadius(ksTheme.px(13));
            bg.setStroke(Math.max(1, ksTheme.px(1)), strokeColor);
            btn.setBackground(bg);

            Drawable icon = safeIcon(ksTheme, hvacModeIcon(mode), "primary");
            if (icon != null) {
                icon.setTint(active ? contentColor : p.muted);
                ImageView iv = new ImageView(getContext());
                iv.setImageDrawable(icon);
                int iconPx = ksTheme.px(18);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(iconPx, iconPx);
                ip.rightMargin = ksTheme.px(7);
                btn.addView(iv, ip);
            }

            TextView label = new TextView(getContext());
            label.setText(formatHvacMode(mode));
            label.setGravity(Gravity.CENTER);
            styleText(label, 13.5f, true, contentColor);
            btn.addView(label, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

            btn.setOnClickListener(v -> {
                hvacMode = mode;
                if ("off".equalsIgnoreCase(mode)) {
                    hvacAction = "off";
                }
                render();
                safeRun(() -> listener.onSetHvacMode(mode));
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, mHeight, 1f);
            if (i > 0) lp.leftMargin = ksTheme.px(8);
            modesRow.addView(btn, lp);
        }
    }

    static List<String> orderHvacModes(List<String> modes) {
        if (modes == null || modes.isEmpty()) {
            return new ArrayList<>(Arrays.asList("heat", "off"));
        }
        List<String> out = new ArrayList<>();
        boolean hasOff = false;
        for (String m : modes) {
            if (m == null) continue;
            String trimmed = m.trim();
            if (trimmed.isEmpty()) continue;
            if ("heat".equalsIgnoreCase(trimmed)) {
                if (!containsIgnoreCase(out, trimmed)) out.add(0, trimmed);
            } else if ("off".equalsIgnoreCase(trimmed)) {
                hasOff = true;
            } else if (!containsIgnoreCase(out, trimmed)) {
                out.add(trimmed);
            }
        }
        if (hasOff) out.add("off");
        return out.isEmpty() ? new ArrayList<>(Arrays.asList("heat", "off")) : out;
    }

    private static boolean containsIgnoreCase(List<String> list, String value) {
        for (String item : list) {
            if (item.equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    private String formatHvacMode(String mode) {
        if ("off".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_off", "Off");
        if ("heat".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_heat", "Heat");
        if ("auto".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_auto", "Auto");
        if ("cool".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_cool", "Cool");
        if ("heat_cool".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_auto", "Auto");
        if ("dry".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_dry", "Dry");
        if ("fan_only".equalsIgnoreCase(mode)) return i18n.get("cards.climate_mode_fan", "Fan");
        return mode == null ? "" : mode;
    }

    static String hvacModeIcon(String mode) {
        if ("off".equalsIgnoreCase(mode)) return "mdi:power";
        if ("heat".equalsIgnoreCase(mode)) return "mdi:fire";
        if ("auto".equalsIgnoreCase(mode)) return "mdi:thermostat-auto";
        if ("cool".equalsIgnoreCase(mode)) return "mdi:snowflake";
        if ("heat_cool".equalsIgnoreCase(mode)) return "mdi:sun-snowflake-variant";
        if ("dry".equalsIgnoreCase(mode)) return "mdi:water-percent";
        if ("fan_only".equalsIgnoreCase(mode)) return "mdi:fan";
        return "mdi:thermostat";
    }

    private static Drawable safeIcon(KsTheme theme, String mdi, String role) {
        try {
            return theme.icon(mdi, role);
        } catch (Throwable ignored) {
            return null;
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

    private static void safeRun(Runnable r) {
        try {
            if (r != null) r.run();
        } catch (Throwable ignored) {}
    }
}
