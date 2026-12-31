// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import me.jxl.kiosk.plugins.AudioFrame;
import me.jxl.kiosk.plugins.VisualizerStage;
import me.jxl.kiosk.plugins.VisualizerView;

/**
 * Hearth UI "Ember Bars" Now Playing music visualizer (SDK 1 {@code visualizer}).
 *
 * <p>Draws mirrored, rounded tactile spectrum capsules centered on {@link VisualizerStage#focus()}
 * with floating peak dots and a subtle bass-reactive warm ember glow. Allocates nothing in
 * {@link #onDraw(Canvas)} and halts animation automatically once bars settle after pause.
 */
final class HearthBarsVisualizerView extends VisualizerView {
    static final String KEY = "hearth_ember_bars";
    static final String TITLE = "Hearth UI - Ember Bars";
    static final String THUMBNAIL = "visualizers/ember-bars.png";
    static final int BANDS = 32;

    private static final float BAR_FALL_PER_SEC = 1.65f;
    private static final float PEAK_FALL_PER_SEC = 0.65f;
    private static final float GLOW_DECAY_PER_SEC = 2.4f;
    private static final float EPSILON = 0.002f;

    private static final int[] FALLBACK_COLORS = new int[] {
        0xFFEBB872,
        0xFFDCA255,
        0xFFCB90B9,
        0xFF89B5A6
    };

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();

    private float[] left = new float[0];
    private float[] right = new float[0];
    private float[] peakLeft = new float[0];
    private float[] peakRight = new float[0];
    private int[] palette = FALLBACK_COLORS;

    private VisualizerStage stage;
    private float glowEnergy;
    private boolean playing;
    private boolean destroyed;
    private long lastDrawNanos;

    HearthBarsVisualizerView(Context context) {
        super(context);
        barPaint.setStyle(Paint.Style.FILL);
        capPaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void onStage(VisualizerStage stage) {
        if (destroyed) return;
        this.stage = stage;
        int[] stageColors = stage != null ? stage.colors() : null;
        this.palette = (stageColors != null && stageColors.length > 0) ? stageColors : FALLBACK_COLORS;
        invalidate();
    }

    @Override
    public void onPlaying(boolean playing) {
        if (destroyed) return;
        this.playing = playing;
        if (!playing) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public void onAudio(AudioFrame frame) {
        if (destroyed || frame == null) return;
        float[] specL = frame.spectrumLeft();
        float[] specR = frame.spectrumRight();
        if (specL != null && specL.length > 0) {
            left = raise(left, specL);
            peakLeft = raisePeaks(peakLeft, left);
        }
        if (specR != null && specR.length > 0) {
            right = raise(right, specR);
            peakRight = raisePeaks(peakRight, right);
        }
        float impulse = Math.max(frame.bass(), frame.onset() * 0.9f);
        if (frame.beat()) {
            impulse = Math.max(impulse, 0.85f);
        }
        if (impulse > glowEnergy) {
            glowEnergy = Math.min(1f, impulse);
        }
        invalidate();
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        stage = null;
        left = new float[0];
        right = new float[0];
        peakLeft = new float[0];
        peakRight = new float[0];
        glowEnergy = 0f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (destroyed || stage == null) return;
        int count = Math.min(left.length, right.length);
        if (count <= 0) return;

        long now = System.nanoTime();
        float dt = lastDrawNanos == 0L ? 0.016f : Math.min(0.1f, Math.max(0f, (now - lastDrawNanos) / 1e9f));
        lastDrawNanos = now;

        RectF focus = stage.focus();
        float focusW = focus.width();
        float focusH = focus.height();
        if (focusW <= 1f || focusH <= 1f) return;

        float intensity = clamp(stage.intensity(), 0.5f, 2.0f);
        float cx = focus.centerX();
        float cy = focus.centerY();

        // 1. Subtle warm ambient glow behind center focus
        if (glowEnergy > EPSILON) {
            int baseColor = palette[0];
            float glowRadius = Math.min(focusW, focusH) * (0.28f + 0.16f * glowEnergy * Math.min(1.4f, intensity));
            int alphaOuter = clampAlpha(Math.round(36f * glowEnergy));
            int alphaInner = clampAlpha(Math.round(52f * glowEnergy));
            glowPaint.setColor(withAlpha(baseColor, alphaOuter));
            canvas.drawCircle(cx, cy, glowRadius, glowPaint);
            glowPaint.setColor(withAlpha(palette[Math.min(1, palette.length - 1)], alphaInner));
            canvas.drawCircle(cx, cy, glowRadius * 0.58f, glowPaint);
        }

        // 2. Mirrored spectrum capsules (low frequencies near center, high frequencies outward)
        float step = focusW / (count * 2f);
        float barW = Math.max(2f, step * 0.62f);
        float radius = barW * 0.5f;
        float maxBarH = focusH * 0.78f;
        float capOffset = Math.max(3f, barW * 0.65f);

        for (int i = 0; i < count; i++) {
            float t = count > 1 ? (float) i / (float) (count - 1) : 0f;
            int barColor = interpolatePalette(palette, t);
            barPaint.setColor(withAlpha(barColor, 232));
            capPaint.setColor(withAlpha(barColor, 165));

            float xLeft = cx - (i + 0.5f) * step;
            float xRight = cx + (i + 0.5f) * step;

            drawBar(canvas, xLeft, cy, barW, radius, maxBarH, left[i] * intensity, peakLeft[i] * intensity, capOffset);
            drawBar(canvas, xRight, cy, barW, radius, maxBarH, right[i] * intensity, peakRight[i] * intensity, capOffset);
        }

        // 3. Smooth decay & automatic idle halt
        boolean moving = decay(left, BAR_FALL_PER_SEC * dt);
        moving |= decay(right, BAR_FALL_PER_SEC * dt);
        moving |= decay(peakLeft, PEAK_FALL_PER_SEC * dt);
        moving |= decay(peakRight, PEAK_FALL_PER_SEC * dt);
        if (glowEnergy > 0f) {
            glowEnergy = Math.max(0f, glowEnergy - GLOW_DECAY_PER_SEC * dt);
            if (glowEnergy > EPSILON) moving = true;
            else glowEnergy = 0f;
        }
        if (moving || playing) {
            if (moving) {
                postInvalidateOnAnimation();
            }
        }
    }

    private void drawBar(
        Canvas canvas,
        float x,
        float cy,
        float width,
        float radius,
        float maxH,
        float level,
        float peak,
        float capOffset
    ) {
        float clampedLevel = clamp(level, 0f, 1f);
        float h = Math.max(width, clampedLevel * maxH);
        float halfH = h * 0.5f;
        barRect.set(x - radius, cy - halfH, x + radius, cy + halfH);
        canvas.drawRoundRect(barRect, radius, radius, barPaint);

        float clampedPeak = clamp(peak, 0f, 1f);
        if (clampedPeak > clampedLevel + 0.04f && clampedPeak > 0.08f) {
            float peakHalfH = Math.max(width, clampedPeak * maxH) * 0.5f;
            float dotR = Math.max(1.5f, radius * 0.55f);
            canvas.drawCircle(x, cy - peakHalfH - capOffset * 0.5f, dotR, capPaint);
            canvas.drawCircle(x, cy + peakHalfH + capOffset * 0.5f, dotR, capPaint);
        }
    }

    static float[] raise(float[] current, float[] incoming) {
        float[] out = current.length == incoming.length ? current : new float[incoming.length];
        for (int i = 0; i < out.length; i++) {
            float v = incoming[i];
            if (Float.isNaN(v) || v < 0f) v = 0f;
            else if (v > 1f) v = 1f;
            if (v > out[i]) {
                out[i] = v;
            }
        }
        return out;
    }

    static float[] raisePeaks(float[] peaks, float[] levels) {
        float[] out = peaks.length == levels.length ? peaks : new float[levels.length];
        for (int i = 0; i < out.length; i++) {
            if (levels[i] > out[i]) {
                out[i] = levels[i];
            }
        }
        return out;
    }

    static boolean decay(float[] values, float delta) {
        boolean moving = false;
        for (int i = 0; i < values.length; i++) {
            float next = values[i] - delta;
            if (next > EPSILON) {
                values[i] = next;
                moving = true;
            } else {
                values[i] = 0f;
            }
        }
        return moving;
    }

    static int interpolatePalette(int[] colors, float t) {
        if (colors == null || colors.length == 0) return FALLBACK_COLORS[0];
        if (colors.length == 1) return colors[0];
        float scaled = clamp(t, 0f, 1f) * (colors.length - 1);
        int idx = Math.min(colors.length - 2, (int) scaled);
        float frac = scaled - idx;
        int c0 = colors[idx];
        int c1 = colors[idx + 1];
        int r = Math.round(Color.red(c0) + (Color.red(c1) - Color.red(c0)) * frac);
        int g = Math.round(Color.green(c0) + (Color.green(c1) - Color.green(c0)) * frac);
        int b = Math.round(Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * frac);
        return Color.argb(255, r, g, b);
    }

    private static int withAlpha(int argb, int alpha) {
        return (clampAlpha(alpha) << 24) | (argb & 0x00FFFFFF);
    }

    private static int clampAlpha(int alpha) {
        return Math.max(0, Math.min(255, alpha));
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
