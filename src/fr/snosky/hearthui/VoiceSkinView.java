// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import me.jxl.kiosk.plugins.KsTheme;

/**
 * Hearth UI organic Voice Skin view:
 * <ul>
 *   <li>Bottom-anchored floating Warm Glass / Warm Matte pill with state dot, localized status label,
 *       and fluid voice-reactive {@link VoiceWaveView}.</li>
 *   <li>Compact transcription card floating directly above the pill (auto-hidden when empty) with
 *       Voice Match speaker badge (name and/or circular profile photo / initial monogram), active
 *       tool/announcement badge, user transcript and assistant answer.</li>
 *   <li>Adapts cleanly to both {@code docked} and {@code full} Voice Satellite overlay modes
 *       (including fully opaque first-frame backdrop for {@code OverlaySpec.opaque(true)}),
 *       Appearance settings ({@code theme}, {@code background}, {@code textScale}, {@code reactive}),
 *       and compact 480p displays (e.g. Echo Show 5).</li>
 * </ul>
 */
final class VoiceSkinView extends FrameLayout {
    static final float DEFAULT_FULL_BACKDROP = 0.84f;
    static final float MIN_TEXT_SCALE = 0.6f;
    static final float MAX_TEXT_SCALE = 2.4f;

    private final boolean docked;
    private final boolean compactDevice;
    private final Typeface customTypeface;
    private HearthI18n i18n;

    private final LinearLayout dockColumn;
    private final LinearLayout transcriptCard;
    private final LinearLayout badgeRow;
    private final LinearLayout speakerBadge;
    private final SpeakerAvatarView speakerAvatar;
    private final View speakerDot;
    private final TextView speakerLabel;
    private final TextView metaBadge;
    private final TextView commandView;
    private final TextView answerView;

    private final LinearLayout pillContainer;
    private final View stateDot;
    private final TextView stateLabel;
    private final VoiceWaveView waveView;

    private KsTheme ksTheme;
    private VoiceSkinState state;

    static float clampTextScale(float textScale) {
        if (Float.isNaN(textScale) || Float.isInfinite(textScale)) {
            return 1.0f;
        }
        return Math.max(MIN_TEXT_SCALE, Math.min(MAX_TEXT_SCALE, textScale));
    }

    static float stateLabelSp(boolean compact, float textScale) {
        return (compact ? 16.5f : 19f) * clampTextScale(textScale);
    }

    static float speakerBadgeSp(boolean compact, float textScale) {
        return (compact ? 14f : 16f) * clampTextScale(textScale);
    }

    static float metaBadgeSp(boolean compact, float textScale) {
        return (compact ? 13.5f : 15f) * clampTextScale(textScale);
    }

    static float commandSp(boolean compact, boolean docked, float textScale) {
        float base = compact ? (docked ? 24f : 28f) : (docked ? 28f : 34f);
        return base * clampTextScale(textScale);
    }

    static float answerSp(boolean compact, boolean docked, float textScale) {
        float base = compact ? (docked ? 30f : 36f) : (docked ? 36f : 44f);
        return base * clampTextScale(textScale);
    }

    VoiceSkinView(
        Context context,
        KsTheme ksTheme,
        boolean docked,
        boolean compactDevice,
        Typeface customTypeface,
        HearthI18n i18n,
        VoiceSkinState initialState
    ) {
        super(context);
        this.ksTheme = ksTheme;
        this.docked = docked;
        this.compactDevice = compactDevice;
        this.customTypeface = customTypeface;
        this.i18n = i18n != null ? i18n : HearthI18n.load(null);
        this.state = initialState;

        int screenW = context.getResources().getDisplayMetrics().widthPixels;
        int maxDockDp = compactDevice ? 920 : (docked ? 1120 : 1240);
        int sideMarginDp = compactDevice ? 20 : (docked ? 36 : 24);
        int dockWidth = Math.min(ksTheme.px(maxDockDp), Math.max(ksTheme.px(280), screenW - ksTheme.px(sideMarginDp)));

        dockColumn = new LinearLayout(context);
        dockColumn.setOrientation(LinearLayout.VERTICAL);
        dockColumn.setGravity(Gravity.CENTER_HORIZONTAL);

        // 1. Transcription card (above pill)
        transcriptCard = new LinearLayout(context);
        transcriptCard.setOrientation(LinearLayout.VERTICAL);
        transcriptCard.setElevation(ksTheme.px(8));

        badgeRow = new LinearLayout(context);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);

        // Voice Match speaker pill badge (avatar/monogram and/or color dot + name)
        speakerBadge = new LinearLayout(context);
        speakerBadge.setOrientation(LinearLayout.HORIZONTAL);
        speakerBadge.setGravity(Gravity.CENTER_VERTICAL);

        speakerAvatar = new SpeakerAvatarView(context, customTypeface);
        int avatarSize = ksTheme.px(compactDevice ? 24 : 28);
        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(avatarSize, avatarSize);
        speakerBadge.addView(speakerAvatar, avatarParams);

        speakerDot = new View(context);
        int sdotSize = ksTheme.px(compactDevice ? 8 : 9);
        LinearLayout.LayoutParams sdotParams = new LinearLayout.LayoutParams(sdotSize, sdotSize);
        sdotParams.rightMargin = ksTheme.px(7);
        speakerBadge.addView(speakerDot, sdotParams);

        speakerLabel = new TextView(context);
        speakerLabel.setSingleLine(true);
        speakerBadge.addView(speakerLabel);
        badgeRow.addView(speakerBadge);

        // Tool or Announcement badge
        metaBadge = new TextView(context);
        metaBadge.setSingleLine(true);
        metaBadge.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        metaParams.leftMargin = ksTheme.px(8);
        badgeRow.addView(metaBadge, metaParams);

        LinearLayout.LayoutParams badgeRowParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        badgeRowParams.bottomMargin = ksTheme.px(compactDevice ? 6 : 10);
        transcriptCard.addView(badgeRow, badgeRowParams);

        commandView = new TextView(context);
        commandView.setMaxLines(compactDevice ? 2 : (docked ? 2 : 3));
        commandView.setEllipsize(TextUtils.TruncateAt.END);
        commandView.setLineSpacing(ksTheme.px(2), 1.08f);
        transcriptCard.addView(commandView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        answerView = new TextView(context);
        answerView.setMaxLines(compactDevice ? (docked ? 3 : 4) : (docked ? 4 : 6));
        answerView.setEllipsize(TextUtils.TruncateAt.END);
        answerView.setLineSpacing(ksTheme.px(2), 1.10f);
        LinearLayout.LayoutParams ansParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ansParams.topMargin = ksTheme.px(compactDevice ? 6 : 10);
        transcriptCard.addView(answerView, ansParams);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = ksTheme.px(compactDevice ? 10 : 14);
        dockColumn.addView(transcriptCard, cardParams);

        // 2. Floating organic pill at the bottom
        pillContainer = new LinearLayout(context);
        pillContainer.setOrientation(LinearLayout.HORIZONTAL);
        pillContainer.setGravity(Gravity.CENTER_VERTICAL);
        pillContainer.setMinimumHeight(ksTheme.px(compactDevice ? 54 : 64));
        pillContainer.setElevation(ksTheme.px(10));

        stateDot = new View(context);
        int dotPx = ksTheme.px(compactDevice ? 11 : 13);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dotPx, dotPx);
        dotParams.rightMargin = ksTheme.px(compactDevice ? 10 : 12);
        pillContainer.addView(stateDot, dotParams);

        stateLabel = new TextView(context);
        stateLabel.setSingleLine(true);
        LinearLayout.LayoutParams lblParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lblParams.rightMargin = ksTheme.px(compactDevice ? 12 : 16);
        pillContainer.addView(stateLabel, lblParams);

        waveView = new VoiceWaveView(context);
        int waveHeight = ksTheme.px(compactDevice ? 32 : 40);
        LinearLayout.LayoutParams waveParams = new LinearLayout.LayoutParams(0, waveHeight, 1f);
        pillContainer.addView(waveView, waveParams);

        dockColumn.addView(pillContainer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams rootParams = new FrameLayout.LayoutParams(dockWidth, LayoutParams.WRAP_CONTENT);
        if (docked) {
            rootParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        } else {
            rootParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            rootParams.bottomMargin = ksTheme.px(compactDevice ? 14 : 24);
        }
        addView(dockColumn, rootParams);

        applyState(initialState, ksTheme);
    }

    void updateLevel(float level) {
        waveView.setTargetLevel(level);
    }

    void onHostThemeChanged(KsTheme nextTheme) {
        this.ksTheme = nextTheme;
        applyState(this.state, nextTheme);
    }

    void applyState(VoiceSkinState nextState) {
        applyState(nextState, this.ksTheme);
    }

    void updateI18n(HearthI18n nextI18n) {
        if (nextI18n == null) return;
        this.i18n = nextI18n;
        applyState(this.state, this.ksTheme);
    }

    void dispose() {
        waveView.dispose();
        speakerAvatar.clear();
    }

    private void applyState(VoiceSkinState next, KsTheme theme) {
        if (next == null || theme == null) return;
        this.state = next;

        boolean dark = "dark".equals(next.appearanceTheme)
            || (!"light".equals(next.appearanceTheme) && theme.isDark());
        HearthPalette palette = HearthPalette.resolve(next.paletteOption, dark, theme);

        boolean hasSpeakerBadge = !next.speakerName.isEmpty() && (next.showSpeakerName || next.showSpeakerPicture);
        int speakerColor = hasSpeakerBadge
            ? (next.speakerColor != 0 ? next.speakerColor : HearthPalette.speakerAccent(next.speakerName, dark))
            : palette.accent;
        int activeAccent = "error".equals(next.voiceState)
            ? palette.danger
            : (hasSpeakerBadge ? speakerColor : palette.accent);

        // 1. Full-screen backdrop (docked stays completely transparent around the dock)
        if (docked) {
            setBackgroundColor(Color.TRANSPARENT);
        } else {
            float opacity = next.backdropOpacity != null ? next.backdropOpacity : DEFAULT_FULL_BACKDROP;
            int bgAlpha = Math.round(255f * Math.max(0f, Math.min(1f, opacity)));
            setBackgroundColor(HearthPalette.withAlpha(palette.backdrop, bgAlpha));
        }

        // High-contrast surface so text remains crisp over colorful dashboards
        int surfaceAlpha = compactDevice ? 252 : (dark ? 244 : 248);
        int borderAlpha = dark ? 68 : 48;
        int pillStrokeColor = HearthPalette.withAlpha(activeAccent, dark ? 140 : 115);
        int cardStrokeColor = HearthPalette.withAlpha(palette.border, borderAlpha);

        // 2. Style pill container
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(HearthPalette.withAlpha(palette.surfaceElevated, surfaceAlpha));
        pillBg.setCornerRadius(theme.px(compactDevice ? 28 : 34));
        pillBg.setStroke(Math.max(1, theme.px(1.5f)), pillStrokeColor);
        pillContainer.setBackground(pillBg);
        int pillPadH = theme.px(compactDevice ? 16 : 22);
        int pillPadV = theme.px(compactDevice ? 8 : 10);
        pillContainer.setPadding(pillPadH, pillPadV, pillPadH, pillPadV);

        // State dot & localized status text
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(activeAccent);
        stateDot.setBackground(dotBg);

        styleLabel(stateLabel, stateLabelSp(compactDevice, next.textScale), true, palette.text);
        stateLabel.setText(formatStateLabel(next, i18n));

        // 3. Configure organic wave
        waveView.setReactive(next.reactive);
        waveView.setVoiceState(next.voiceState);
        waveView.setColors(activeAccent, palette.secondary, palette.danger);

        // 4. Style & populate transcription card
        boolean hasCommand = !next.command.isEmpty();
        boolean hasAnswer = !next.answer.isEmpty();
        boolean hasTool = next.showTools && !next.latestTool.isEmpty();
        boolean hasTranscript = hasCommand || hasAnswer || hasTool || next.announcement || hasSpeakerBadge;

        if (!hasTranscript) {
            transcriptCard.setVisibility(GONE);
        } else {
            transcriptCard.setVisibility(VISIBLE);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(HearthPalette.withAlpha(palette.surface, surfaceAlpha));
            cardBg.setCornerRadius(theme.px(compactDevice ? 20 : 24));
            cardBg.setStroke(Math.max(1, theme.px(1.5f)), cardStrokeColor);
            transcriptCard.setBackground(cardBg);
            int padH = theme.px(compactDevice ? 16 : 22);
            int padV = theme.px(compactDevice ? 12 : 16);
            transcriptCard.setPadding(padH, padV, padH, padV);

            // Speaker badge (supports name only, picture only, or picture + name)
            if (hasSpeakerBadge) {
                speakerBadge.setVisibility(VISIBLE);
                boolean pictureOnly = next.showSpeakerPicture && !next.showSpeakerName;
                if (pictureOnly) {
                    speakerBadge.setBackground(null);
                    speakerBadge.setPadding(0, 0, 0, 0);
                } else {
                    GradientDrawable spBg = new GradientDrawable();
                    spBg.setColor(HearthPalette.withAlpha(speakerColor, dark ? 52 : 38));
                    spBg.setCornerRadius(theme.px(16));
                    spBg.setStroke(Math.max(1, theme.px(1) / 2), HearthPalette.withAlpha(speakerColor, 115));
                    speakerBadge.setBackground(spBg);
                    int leftPad = next.showSpeakerPicture ? theme.px(4) : theme.px(10);
                    speakerBadge.setPadding(leftPad, theme.px(4), theme.px(11), theme.px(4));
                }

                if (next.showSpeakerPicture) {
                    speakerAvatar.setVisibility(VISIBLE);
                    speakerDot.setVisibility(GONE);
                    LinearLayout.LayoutParams ap = (LinearLayout.LayoutParams) speakerAvatar.getLayoutParams();
                    ap.rightMargin = next.showSpeakerName ? theme.px(8) : 0;
                    speakerAvatar.setLayoutParams(ap);
                    speakerAvatar.bind(next.speakerPicture, next.speakerName, speakerColor, Math.max(1.5f, theme.px(1.5f)));
                } else {
                    speakerAvatar.setVisibility(GONE);
                    speakerDot.setVisibility(VISIBLE);
                    GradientDrawable sd = new GradientDrawable();
                    sd.setShape(GradientDrawable.OVAL);
                    sd.setColor(speakerColor);
                    speakerDot.setBackground(sd);
                }

                if (next.showSpeakerName) {
                    speakerLabel.setVisibility(VISIBLE);
                    styleLabel(speakerLabel, speakerBadgeSp(compactDevice, next.textScale), true, dark ? palette.text : speakerColor);
                    speakerLabel.setText(next.speakerName);
                } else {
                    speakerLabel.setVisibility(GONE);
                }
            } else {
                speakerBadge.setVisibility(GONE);
            }

            // Tool / Announcement badge
            if (next.announcement || hasTool) {
                metaBadge.setVisibility(VISIBLE);
                GradientDrawable mbBg = new GradientDrawable();
                mbBg.setColor(HearthPalette.withAlpha(palette.accent, dark ? 42 : 32));
                mbBg.setCornerRadius(theme.px(14));
                metaBadge.setBackground(mbBg);
                metaBadge.setPadding(theme.px(10), theme.px(4), theme.px(10), theme.px(4));
                int metaColor = HearthPalette.withAlpha(palette.text, dark ? 224 : 210);
                styleLabel(metaBadge, metaBadgeSp(compactDevice, next.textScale), false, metaColor);
                String announcementText = i18n.get("voice_skin.state_announcement", "Announcement");
                metaBadge.setText(next.announcement ? announcementText : ("\u26a1 " + next.latestTool));
            } else {
                metaBadge.setVisibility(GONE);
            }

            boolean anyBadge = hasSpeakerBadge || next.announcement || hasTool;
            badgeRow.setVisibility(anyBadge ? VISIBLE : GONE);

            // Command text (user): high contrast yet visually distinct from bold assistant answer
            if (hasCommand) {
                commandView.setVisibility(VISIBLE);
                int commandColor = HearthPalette.withAlpha(palette.text, dark ? 232 : 216);
                styleLabel(commandView, commandSp(compactDevice, docked, next.textScale), false, commandColor);
                String openQ = i18n.get("voice_skin.quote_open", "\u201c");
                String closeQ = i18n.get("voice_skin.quote_close", "\u201d");
                commandView.setText(openQ + next.command + closeQ);
            } else {
                commandView.setVisibility(GONE);
            }

            // Answer text (assistant)
            if (hasAnswer) {
                answerView.setVisibility(VISIBLE);
                styleLabel(answerView, answerSp(compactDevice, docked, next.textScale), true, palette.text);
                answerView.setText(next.streaming ? (next.answer + " \u25cf") : next.answer);
            } else {
                answerView.setVisibility(GONE);
            }
        }
    }

    private void styleLabel(TextView tv, float sp, boolean bold, int color) {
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

    static String formatStateLabel(VoiceSkinState s, HearthI18n i18n) {
        HearthI18n strings = i18n != null ? i18n : HearthI18n.load(null);
        if (s.announcement) return strings.get("voice_skin.state_announcement", "Announcement");
        if ("listening".equals(s.voiceState)) return strings.get("voice_skin.state_listening", "Listening\u2026");
        if ("processing".equals(s.voiceState)) return strings.get("voice_skin.state_processing", "Thinking\u2026");
        if ("responding".equals(s.voiceState)) return strings.get("voice_skin.state_responding", "Responding");
        if ("error".equals(s.voiceState)) return strings.get("voice_skin.state_error", "Error");
        return strings.get("voice_skin.brand", "Hearth UI");
    }

    /** Circular Voice Match avatar: draws a center-cropped photo or an initial monogram with a ring. */
    private static final class SpeakerAvatarView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix shaderMatrix = new Matrix();

        private Bitmap bitmap;
        private BitmapShader shader;
        private String initial = "";
        private int accentColor = 0xFFDCA255;
        private float ringWidth = 2f;

        SpeakerAvatarView(Context context, Typeface typeface) {
            super(context);
            fillPaint.setStyle(Paint.Style.FILL);
            ringPaint.setStyle(Paint.Style.STROKE);
            textPaint.setColor(Color.WHITE);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(typeface != null ? Typeface.create(typeface, Typeface.BOLD) : Typeface.DEFAULT_BOLD);
        }

        void bind(Bitmap picture, String name, int color, float borderPx) {
            this.accentColor = color;
            this.ringWidth = borderPx;
            String trimmed = name == null ? "" : name.trim();
            this.initial = trimmed.isEmpty() ? "?" : trimmed.substring(0, 1).toUpperCase(Locale.getDefault());
            if (this.bitmap != picture) {
                this.bitmap = picture;
                this.shader = picture != null ? new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) : null;
                imagePaint.setShader(this.shader);
            }
            invalidate();
        }

        void clear() {
            this.bitmap = null;
            this.shader = null;
            imagePaint.setShader(null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float outerR = Math.min(w, h) * 0.5f;
            float innerR = Math.max(1f, outerR - ringWidth);

            if (bitmap != null && shader != null && bitmap.getWidth() > 0 && bitmap.getHeight() > 0) {
                float bw = bitmap.getWidth();
                float bh = bitmap.getHeight();
                float diameter = innerR * 2f;
                float scale = Math.max(diameter / bw, diameter / bh);
                float dx = cx - (bw * scale) * 0.5f;
                float dy = cy - (bh * scale) * 0.5f;
                shaderMatrix.reset();
                shaderMatrix.setScale(scale, scale);
                shaderMatrix.postTranslate(dx, dy);
                shader.setLocalMatrix(shaderMatrix);
                canvas.drawCircle(cx, cy, innerR, imagePaint);
            } else {
                fillPaint.setColor(accentColor);
                canvas.drawCircle(cx, cy, innerR, fillPaint);
                textPaint.setTextSize(innerR * 1.15f);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                float baseline = cy - (fm.ascent + fm.descent) * 0.5f;
                canvas.drawText(initial, cx, baseline, textPaint);
            }

            ringPaint.setColor(accentColor);
            ringPaint.setStrokeWidth(ringWidth);
            canvas.drawCircle(cx, cy, outerR - ringWidth * 0.5f, ringPaint);
        }
    }
}
