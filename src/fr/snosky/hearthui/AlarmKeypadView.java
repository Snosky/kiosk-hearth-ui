// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import me.jxl.kiosk.plugins.KsTheme;

/**
 * Native {@code alarm_control_panel} PIN keypad and arming overlay for Hearth UI.
 *
 * <p>Supports live countdown during {@code pending}/{@code arming}, open-sensor summary,
 * triggered alert banner, dismiss lock during urgent states, and 2-column compact landscape layout.
 */
final class AlarmKeypadView extends FrameLayout {
    interface Listener {
        void onSubmitPin(String pin);
        void onArmMode(String mode);
        void onTogglePause();
        void onDismiss();
    }

    private final boolean compactDevice;
    private final String paletteOption;
    private final Typeface customTypeface;
    private final HearthI18n i18n;
    private final boolean hasPauseEntity;
    private final boolean hasOpeningsEntity;
    private final Listener listener;

    private final LinearLayout sheet;
    private final TextView titleView;
    private final TextView closeBtn;
    private final TextView stateBadge;
    private final LinearLayout countdownBox;
    private final TextView countdownLabel;
    private final TextView countdownValue;
    private final FrameLayout countdownTrack;
    private final View countdownFill;
    private final TextView triggeredBox;
    private final TextView openingsLine;
    private final TextView pinDisplay;
    private final TextView errorLine;
    private final LinearLayout armRow;
    private final TextView pauseButton;
    private final LinearLayout keypadGrid;

    private KsTheme ksTheme;
    private String alarmState = "disarmed";
    private boolean pauseOn;
    private boolean openingsOpen;
    private List<String> openSensorLabels = Collections.emptyList();
    private int countdownSec = -1;
    private float countdownPct;
    private String triggerLabel = "";
    private String pin = "";
    private String errorMessage = "";
    private boolean busy;

    AlarmKeypadView(
        Context context,
        KsTheme ksTheme,
        boolean compactDevice,
        String paletteOption,
        Typeface customTypeface,
        HearthI18n i18n,
        boolean hasPauseEntity,
        boolean hasOpeningsEntity,
        Listener listener
    ) {
        super(context);
        this.ksTheme = ksTheme;
        this.compactDevice = compactDevice;
        this.paletteOption = paletteOption;
        this.customTypeface = customTypeface;
        this.i18n = i18n;
        this.hasPauseEntity = hasPauseEntity;
        this.hasOpeningsEntity = hasOpeningsEntity;
        this.listener = listener;

        setOnClickListener(v -> {
            if (!isUrgentState()) {
                safeRun(listener::onDismiss);
            }
        });

        sheet = new LinearLayout(context);
        sheet.setOrientation(compactDevice ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        sheet.setClickable(true);

        LinearLayout infoCol = new LinearLayout(context);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topBar = new LinearLayout(context);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(context);
        titleView.setText(i18n.get("cards.alarm_title_default", "Home Alarm"));
        topBar.addView(titleView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        closeBtn = new TextView(context);
        closeBtn.setText("\u2715");
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setTextColor(0xFFABA195);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        closeBtn.setOnClickListener(v -> {
            if (!isUrgentState()) {
                safeRun(listener::onDismiss);
            }
        });
        int closePx = ksTheme.px(34);
        topBar.addView(closeBtn, new LinearLayout.LayoutParams(closePx, closePx));
        infoCol.addView(topBar);

        stateBadge = new TextView(context);
        stateBadge.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        badgeParams.topMargin = ksTheme.px(compactDevice ? 5 : 10);
        infoCol.addView(stateBadge, badgeParams);

        countdownBox = new LinearLayout(context);
        countdownBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout cdRow = new LinearLayout(context);
        cdRow.setOrientation(LinearLayout.HORIZONTAL);
        cdRow.setGravity(Gravity.CENTER_VERTICAL);
        countdownLabel = new TextView(context);
        cdRow.addView(countdownLabel, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        countdownValue = new TextView(context);
        countdownValue.setGravity(Gravity.END);
        cdRow.addView(countdownValue, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        countdownBox.addView(cdRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        countdownTrack = new FrameLayout(context);
        countdownFill = new View(context);
        countdownTrack.addView(countdownFill, new FrameLayout.LayoutParams(0, LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams trackP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ksTheme.px(5));
        trackP.topMargin = ksTheme.px(5);
        countdownBox.addView(countdownTrack, trackP);

        LinearLayout.LayoutParams cdBoxP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cdBoxP.topMargin = ksTheme.px(compactDevice ? 5 : 8);
        infoCol.addView(countdownBox, cdBoxP);

        triggeredBox = new TextView(context);
        triggeredBox.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams trigP = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        trigP.topMargin = ksTheme.px(compactDevice ? 5 : 8);
        infoCol.addView(triggeredBox, trigP);

        openingsLine = new TextView(context);
        openingsLine.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams opParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        opParams.topMargin = ksTheme.px(compactDevice ? 5 : 7);
        infoCol.addView(openingsLine, opParams);

        pinDisplay = new TextView(context);
        pinDisplay.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pinParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ksTheme.px(compactDevice ? 38 : 48));
        pinParams.topMargin = ksTheme.px(compactDevice ? 6 : 10);
        infoCol.addView(pinDisplay, pinParams);

        errorLine = new TextView(context);
        errorLine.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams errParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        errParams.topMargin = ksTheme.px(4);
        infoCol.addView(errorLine, errParams);

        armRow = new LinearLayout(context);
        armRow.setOrientation(LinearLayout.HORIZONTAL);
        armRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams armParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        armParams.topMargin = ksTheme.px(compactDevice ? 6 : 10);
        infoCol.addView(armRow, armParams);

        pauseButton = new TextView(context);
        pauseButton.setGravity(Gravity.CENTER);
        pauseButton.setOnClickListener(v -> safeRun(listener::onTogglePause));
        LinearLayout.LayoutParams pauseParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ksTheme.px(compactDevice ? 34 : 42));
        pauseParams.topMargin = ksTheme.px(compactDevice ? 5 : 8);
        infoCol.addView(pauseButton, pauseParams);

        keypadGrid = new LinearLayout(context);
        keypadGrid.setOrientation(LinearLayout.VERTICAL);

        if (compactDevice) {
            LinearLayout.LayoutParams leftP = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f);
            leftP.rightMargin = ksTheme.px(12);
            sheet.addView(infoCol, leftP);
            sheet.addView(keypadGrid, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.05f));
        } else {
            sheet.addView(infoCol, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            kp.topMargin = ksTheme.px(12);
            sheet.addView(keypadGrid, kp);
        }

        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int modalW = compactDevice
            ? Math.min(ksTheme.px(610), screenW - ksTheme.px(16))
            : Math.min(ksTheme.px(420), screenW - ksTheme.px(44));
        addView(sheet, new FrameLayout.LayoutParams(modalW, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        render();
    }

    void updateAlarmState(
        String nextState,
        boolean nextPauseOn,
        boolean nextOpeningsOpen,
        List<String> nextOpenSensorLabels,
        int nextCountdownSec,
        float nextCountdownPct,
        String nextTriggerLabel
    ) {
        this.alarmState = nextState == null ? "disarmed" : nextState;
        this.pauseOn = nextPauseOn;
        this.openingsOpen = nextOpeningsOpen;
        this.openSensorLabels = nextOpenSensorLabels == null
            ? Collections.<String>emptyList()
            : new ArrayList<>(nextOpenSensorLabels);
        this.countdownSec = nextCountdownSec;
        this.countdownPct = Math.max(0f, Math.min(100f, nextCountdownPct));
        this.triggerLabel = nextTriggerLabel == null ? "" : nextTriggerLabel;
        this.busy = false;
        render();
    }

    void showError(String message) {
        this.busy = false;
        this.pin = "";
        this.errorMessage = message == null ? "" : message;
        render();
    }

    void onHostThemeChanged(KsTheme nextTheme) {
        this.ksTheme = nextTheme;
        render();
    }

    private boolean isUrgentState() {
        return "pending".equals(alarmState) || "triggered".equals(alarmState);
    }

    private boolean isKeypadEnabled() {
        return !"disarmed".equals(alarmState) && !busy;
    }

    private void onDigit(String digit) {
        if (!isKeypadEnabled() || pin.length() >= 8) return;
        pin += digit;
        errorMessage = "";
        render();
    }

    private void onBackspace() {
        if (!isKeypadEnabled() || pin.isEmpty()) return;
        pin = pin.substring(0, pin.length() - 1);
        errorMessage = "";
        render();
    }

    private void onSubmit() {
        if (!isKeypadEnabled()) return;
        if (pin.length() < 4) {
            errorMessage = i18n.get("cards.alarm_pin_required", "Enter PIN code");
            render();
            return;
        }
        busy = true;
        errorMessage = "";
        String code = pin;
        render();
        safeRun(() -> listener.onSubmitPin(code));
    }

    private void render() {
        boolean dark = ksTheme.isDark();
        HearthPalette p = HearthPalette.resolve(paletteOption, dark, ksTheme);
        boolean urgent = isUrgentState();
        boolean disarmed = "disarmed".equals(alarmState);

        setBackgroundColor(urgent
            ? Color.argb(dark ? 210 : 175, 48, 10, 14)
            : Color.argb(dark ? 172 : 124, 0, 0, 0));

        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(HearthPalette.withAlpha(p.surface, compactDevice ? 252 : 246));
        sheetBg.setCornerRadius(ksTheme.px(22));
        sheetBg.setStroke(
            Math.max(1, ksTheme.px(urgent ? 2 : 1)),
            urgent ? HearthPalette.withAlpha(p.danger, 190) : HearthPalette.withAlpha(p.border, dark ? 56 : 42)
        );
        sheet.setBackground(sheetBg);
        int pad = ksTheme.px(compactDevice ? 11 : 18);
        sheet.setPadding(pad, pad, pad, pad);

        styleText(titleView, compactDevice ? 15f : 18f, true, p.text);
        closeBtn.setVisibility(urgent ? GONE : VISIBLE);

        int stColor = statusColor(alarmState, p);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(HearthPalette.withAlpha(stColor, dark ? 44 : 32));
        badgeBg.setCornerRadius(ksTheme.px(12));
        badgeBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(stColor, 130));
        stateBadge.setBackground(badgeBg);
        stateBadge.setPadding(ksTheme.px(10), ksTheme.px(compactDevice ? 4 : 7), ksTheme.px(10), ksTheme.px(compactDevice ? 4 : 7));
        styleText(stateBadge, compactDevice ? 13f : 14.5f, true, stColor);
        stateBadge.setText(formatAlarmState(alarmState));

        if (("pending".equals(alarmState) || "arming".equals(alarmState)) && countdownSec >= 0) {
            countdownBox.setVisibility(VISIBLE);
            int cdCol = "pending".equals(alarmState) ? p.danger : 0xFFF0B143;
            GradientDrawable cdBg = new GradientDrawable();
            cdBg.setColor(HearthPalette.withAlpha(cdCol, dark ? 36 : 24));
            cdBg.setCornerRadius(ksTheme.px(10));
            cdBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(cdCol, 120));
            countdownBox.setBackground(cdBg);
            countdownBox.setPadding(ksTheme.px(8), ksTheme.px(5), ksTheme.px(8), ksTheme.px(6));

            styleText(countdownLabel, 11.5f, true, p.text);
            countdownLabel.setText("pending".equals(alarmState)
                ? i18n.get("cards.alarm_countdown_pending", "Entry delay \u2014 enter PIN")
                : i18n.get("cards.alarm_countdown_arming", "Arming\u2026"));
            styleText(countdownValue, 12.5f, true, cdCol);
            countdownValue.setText(countdownSec + " s");

            GradientDrawable trBg = new GradientDrawable();
            trBg.setColor(HearthPalette.withAlpha(p.border, 50));
            trBg.setCornerRadius(ksTheme.px(3));
            countdownTrack.setBackground(trBg);

            GradientDrawable flBg = new GradientDrawable();
            flBg.setColor(cdCol);
            flBg.setCornerRadius(ksTheme.px(3));
            countdownFill.setBackground(flBg);

            int trackW = countdownTrack.getWidth();
            if (trackW <= 0) trackW = ksTheme.px(compactDevice ? 240 : 320);
            int fillW = Math.max(0, Math.round(trackW * (countdownPct / 100f)));
            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) countdownFill.getLayoutParams();
            if (flp.width != fillW) {
                flp.width = fillW;
                countdownFill.setLayoutParams(flp);
            }
        } else {
            countdownBox.setVisibility(GONE);
        }

        if ("triggered".equals(alarmState)) {
            triggeredBox.setVisibility(VISIBLE);
            GradientDrawable tBg = new GradientDrawable();
            tBg.setColor(HearthPalette.withAlpha(p.danger, dark ? 52 : 34));
            tBg.setCornerRadius(ksTheme.px(10));
            tBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.danger, 180));
            triggeredBox.setBackground(tBg);
            triggeredBox.setPadding(ksTheme.px(8), ksTheme.px(5), ksTheme.px(8), ksTheme.px(5));
            styleText(triggeredBox, 12f, true, p.danger);
            triggeredBox.setText(triggerLabel.isEmpty()
                ? i18n.get("cards.alarm_triggered_default", "INTRUSION DETECTED")
                : triggerLabel);
        } else {
            triggeredBox.setVisibility(GONE);
        }

        if (hasOpeningsEntity || !openSensorLabels.isEmpty()) {
            openingsLine.setVisibility(VISIBLE);
            boolean anyOpen = openingsOpen || !openSensorLabels.isEmpty();
            styleText(openingsLine, 11.5f, anyOpen, anyOpen ? 0xFFF0B143 : p.muted);
            if (!openSensorLabels.isEmpty()) {
                StringBuilder sb = new StringBuilder("\u26a0 ");
                int show = Math.min(3, openSensorLabels.size());
                for (int i = 0; i < show; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(openSensorLabels.get(i));
                }
                if (openSensorLabels.size() > show) {
                    sb.append(" +").append(openSensorLabels.size() - show);
                }
                openingsLine.setText(sb.toString());
            } else if (openingsOpen) {
                openingsLine.setText("\u26a0 " + i18n.get("cards.alarm_openings_open", "Opening open"));
            } else {
                openingsLine.setText(i18n.get("cards.alarm_openings_closed", "All openings closed"));
            }
        } else {
            openingsLine.setVisibility(GONE);
        }

        GradientDrawable pinBg = new GradientDrawable();
        pinBg.setColor(HearthPalette.withAlpha(p.surfaceElevated, dark ? 215 : 240));
        pinBg.setCornerRadius(ksTheme.px(12));
        pinBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(errorMessage.isEmpty() ? p.border : p.danger, errorMessage.isEmpty() ? 42 : 160));
        pinDisplay.setBackground(pinBg);
        styleText(pinDisplay, compactDevice ? 15.5f : 19f, true, pin.isEmpty() ? p.muted : p.text);
        if (busy) {
            pinDisplay.setText(i18n.get("cards.alarm_pin_checking", "Checking\u2026"));
        } else if (pin.isEmpty()) {
            pinDisplay.setText(disarmed
                ? i18n.get("cards.alarm_pin_ready", "Keypad ready (disarm)")
                : i18n.get("cards.alarm_pin_prompt", "Enter PIN code"));
        } else {
            StringBuilder dots = new StringBuilder();
            for (int i = 0; i < pin.length(); i++) {
                if (i > 0) dots.append(' ');
                dots.append('\u25cf');
            }
            pinDisplay.setText(dots.toString());
        }

        if (errorMessage.isEmpty()) {
            errorLine.setVisibility(GONE);
        } else {
            errorLine.setVisibility(VISIBLE);
            styleText(errorLine, 11.5f, true, p.danger);
            errorLine.setText(errorMessage);
        }

        armRow.removeAllViews();
        if (disarmed) {
            armRow.setVisibility(VISIBLE);
            String[][] modes = {
                {"night", i18n.get("cards.alarm_arm_night", "Night")},
                {"away", i18n.get("cards.alarm_arm_away", "Away")},
                {"vacation", i18n.get("cards.alarm_arm_vacation", "Vacation")}
            };
            for (int i = 0; i < modes.length; i++) {
                final String modeKey = modes[i][0];
                TextView chip = new TextView(getContext());
                chip.setText(modes[i][1]);
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(ksTheme.px(compactDevice ? 36 : 42));
                GradientDrawable cBg = new GradientDrawable();
                cBg.setColor(p.accentSoft);
                cBg.setCornerRadius(ksTheme.px(12));
                cBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.accent, 120));
                chip.setBackground(cBg);
                styleText(chip, compactDevice ? 12.5f : 13.5f, true, p.accent);
                chip.setOnClickListener(v -> safeRun(() -> listener.onArmMode(modeKey)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = ksTheme.px(6);
                armRow.addView(chip, lp);
            }
        } else {
            armRow.setVisibility(GONE);
        }

        if (hasPauseEntity && disarmed) {
            pauseButton.setVisibility(VISIBLE);
            GradientDrawable pb = new GradientDrawable();
            pb.setColor(pauseOn ? HearthPalette.withAlpha(0xFFF0B143, 46) : HearthPalette.withAlpha(p.surfaceElevated, 210));
            pb.setCornerRadius(ksTheme.px(12));
            pb.setStroke(Math.max(1, ksTheme.px(1)), pauseOn ? 0xCCF0B143 : HearthPalette.withAlpha(p.border, 38));
            pauseButton.setBackground(pb);
            styleText(pauseButton, 12.5f, true, pauseOn ? 0xFFF0B143 : p.muted);
            pauseButton.setText(pauseOn
                ? i18n.get("cards.alarm_pause_on", "Pause mode: ON")
                : i18n.get("cards.alarm_pause_off", "Pause mode: Off"));
        } else {
            pauseButton.setVisibility(GONE);
        }

        boolean enabled = isKeypadEnabled();
        keypadGrid.removeAllViews();
        String[][] rows = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {"\u232b", "0", "\u2713"}
        };
        int keyH = ksTheme.px(compactDevice ? 48 : 56);
        int gap = ksTheme.px(compactDevice ? 6 : 8);
        for (int r = 0; r < rows.length; r++) {
            LinearLayout rowLayout = new LinearLayout(getContext());
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 3; c++) {
                final String key = rows[r][c];
                boolean isSubmit = "\u2713".equals(key);
                boolean isBack = "\u232b".equals(key);

                TextView btn = new TextView(getContext());
                btn.setText(key);
                btn.setGravity(Gravity.CENTER);
                btn.setAlpha(enabled ? 1.0f : 0.42f);
                GradientDrawable kBg = new GradientDrawable();
                kBg.setCornerRadius(ksTheme.px(14));
                if (isSubmit) {
                    boolean ready = enabled && pin.length() >= 4;
                    kBg.setColor(ready ? p.accent : p.accentSoft);
                    styleText(btn, compactDevice ? 18f : 20f, true, ready ? (dark ? 0xFF1A1208 : 0xFFFFFFFF) : p.accent);
                } else {
                    kBg.setColor(HearthPalette.withAlpha(p.surfaceElevated, dark ? 215 : 240));
                    kBg.setStroke(Math.max(1, ksTheme.px(1)), HearthPalette.withAlpha(p.border, dark ? 38 : 28));
                    styleText(btn, compactDevice ? 18f : 21f, true, isBack ? p.muted : p.text);
                }
                btn.setBackground(kBg);
                btn.setOnClickListener(v -> {
                    if (!isKeypadEnabled()) return;
                    if (isBack) onBackspace();
                    else if (isSubmit) onSubmit();
                    else onDigit(key);
                });

                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, keyH, 1f);
                if (c > 0) kp.leftMargin = gap;
                rowLayout.addView(btn, kp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = gap;
            keypadGrid.addView(rowLayout, rlp);
        }
    }

    private static int statusColor(String state, HearthPalette p) {
        if ("triggered".equals(state)) return p.danger;
        if ("arming".equals(state) || "pending".equals(state)) return 0xFFF0B143;
        if ("disarmed".equals(state)) return p.success;
        return p.accent;
    }

    private String formatAlarmState(String state) {
        if ("disarmed".equals(state)) return i18n.get("cards.alarm_state_disarmed", "Disarmed");
        if ("armed_night".equals(state)) return i18n.get("cards.alarm_state_armed_night", "Armed \u00b7 Night");
        if ("armed_away".equals(state)) return i18n.get("cards.alarm_state_armed_away", "Armed \u00b7 Away");
        if ("armed_vacation".equals(state)) return i18n.get("cards.alarm_state_armed_vacation", "Armed \u00b7 Vacation");
        if ("armed_home".equals(state)) return i18n.get("cards.alarm_state_armed_home", "Armed \u00b7 Home");
        if ("arming".equals(state)) return i18n.get("cards.alarm_state_arming", "Arming\u2026");
        if ("pending".equals(state)) return i18n.get("cards.alarm_state_pending", "Entry delay\u2026");
        if ("triggered".equals(state)) return i18n.get("cards.alarm_state_triggered", "TRIGGERED!");
        return state == null || state.isEmpty() ? i18n.get("cards.alarm_title_short", "Alarm") : state;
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
