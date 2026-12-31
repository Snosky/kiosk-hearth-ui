// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import me.jxl.kiosk.plugins.AudioFrame;
import me.jxl.kiosk.plugins.VisualizerStage;
import me.jxl.kiosk.plugins.VisualizerView;

/**
 * Hearth UI "Organic Wave" Now Playing music visualizer (SDK 1 {@code visualizer}).
 *
 * <p>Extends Hearth UI's organic {@link VoiceWaveView} ribbon language to Now Playing: four
 * layered sine ribbons shaped by {@code bass}, {@code mid}, {@code treble}, {@code loudness},
 * and {@code onset} across {@link VisualizerStage#focus()}. Zero per-frame allocations and
 * automatic idle halt once ribbons settle after pause.
 */
final class HearthWaveVisualizerView extends VisualizerView {
    static final String KEY = "hearth_organic_wave";
    static final String TITLE = "Hearth UI - Organic Wave";
    static final String THUMBNAIL = "visualizers/organic-wave.png";
    static final int BANDS = 32;

    private static final int SAMPLES = 48;
    private static final float EPSILON = 0.002f;
    private static final int[] FALLBACK_COLORS = new int[] {
        0xFFEBB872,
        0xFFDCA255,
        0xFFCB90B9,
        0xFF89B5A6
    };

    private final Paint ribbonPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final float[] envelope = new float[SAMPLES + 1];

    private VisualizerStage stage;
    private int[] palette = FALLBACK_COLORS;

    private float targetBass;
    private float targetMid;
    private float targetTreble;
    private float targetLoudness;
    private float smoothBass;
    private float smoothMid;
    private float smoothTreble;
    private float smoothLoudness;
    private float onsetPulse;
    private float phase;
    private boolean playing;
    private boolean destroyed;
    private long lastDrawNanos;

    HearthWaveVisualizerView(Context context) {
        super(context);
        ribbonPaint.setStyle(Paint.Style.STROKE);
        ribbonPaint.setStrokeCap(Paint.Cap.ROUND);
        ribbonPaint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.FILL);

        for (int i = 0; i <= SAMPLES; i++) {
            float u = (float) i / (float) SAMPLES;
            double s = Math.sin(u * Math.PI);
            envelope[i] = (float) (s * Math.sqrt(Math.max(0.0, s)));
        }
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
            targetBass = 0f;
            targetMid = 0f;
            targetTreble = 0f;
            targetLoudness = 0f;
            postInvalidateOnAnimation();
        }
    }

    @Override
    public void onAudio(AudioFrame frame) {
        if (destroyed || frame == null) return;
        targetBass = clamp01(frame.bass());
        targetMid = clamp01(frame.mid());
        targetTreble = clamp01(frame.treble());
        targetLoudness = clamp01(frame.loudness());
        float hit = Math.max(frame.onset(), frame.beat() ? 0.9f : 0f);
        if (hit > onsetPulse) {
            onsetPulse = Math.min(1f, hit);
        }
        invalidate();
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        stage = null;
        targetBass = 0f;
        targetMid = 0f;
        targetTreble = 0f;
        targetLoudness = 0f;
        smoothBass = 0f;
        smoothMid = 0f;
        smoothTreble = 0f;
        smoothLoudness = 0f;
        onsetPulse = 0f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (destroyed || stage == null) return;

        long now = System.nanoTime();
        float dt = lastDrawNanos == 0L ? 0.016f : Math.min(0.1f, Math.max(0f, (now - lastDrawNanos) / 1e9f));
        lastDrawNanos = now;

        float rise = Math.min(1f, dt * 14f);
        float fall = Math.min(1f, dt * 4.5f);
        smoothBass = approach(smoothBass, targetBass, rise, fall);
        smoothMid = approach(smoothMid, targetMid, rise, fall);
        smoothTreble = approach(smoothTreble, targetTreble, rise, fall);
        smoothLoudness = approach(smoothLoudness, targetLoudness, rise, fall);
        onsetPulse = Math.max(0f, onsetPulse - dt * 2.6f);

        // Gently decay targets when audio frames stop arriving (e.g. after pause)
        if (!playing) {
            targetBass = Math.max(0f, targetBass - dt * 2.5f);
            targetMid = Math.max(0f, targetMid - dt * 2.5f);
            targetTreble = Math.max(0f, targetTreble - dt * 2.5f);
            targetLoudness = Math.max(0f, targetLoudness - dt * 2.5f);
        }

        float totalEnergy = smoothBass + smoothMid + smoothTreble + smoothLoudness + onsetPulse;
        if (totalEnergy <= EPSILON && !playing) {
            return;
        }

        RectF focus = stage.focus();
        float focusW = focus.width();
        float focusH = focus.height();
        if (focusW <= 1f || focusH <= 1f) return;

        float intensity = clamp(stage.intensity(), 0.5f, 2.0f);
        float speed = 1.6f + (smoothLoudness * 2.4f + onsetPulse * 1.4f) * Math.min(1.5f, intensity);
        phase += dt * speed;
        if (phase > 6283.185f) {
            phase -= 6283.185f;
        }

        float cx = focus.centerX();
        float cy = focus.centerY();
        float maxAmp = focusH * 0.34f * Math.min(1.45f, intensity);
        float baseStroke = Math.max(2f, Math.min(focusW, focusH) * 0.014f);

        // Soft ambient center glow
        float glowLevel = Math.max(smoothBass * 0.85f, onsetPulse * 0.7f);
        if (glowLevel > EPSILON) {
            float glowR = Math.min(focusW, focusH) * (0.24f + 0.14f * glowLevel);
            glowPaint.setColor(withAlpha(palette[0], Math.round(42f * glowLevel)));
            canvas.drawCircle(cx, cy, glowR, glowPaint);
        }

        // Four layered organic ribbons (back to front)
        drawRibbon(canvas, focus.left, focusW, cy, maxAmp * (0.35f + 0.65f * smoothTreble), 2.8f, phase * 1.45f + 2.4f, baseStroke * 0.7f, colorAt(3), 130);
        drawRibbon(canvas, focus.left, focusW, cy, maxAmp * (0.35f + 0.75f * smoothMid), 2.0f, -phase * 1.15f + 1.2f, baseStroke * 0.95f, colorAt(2), 165);
        drawRibbon(canvas, focus.left, focusW, cy, maxAmp * (0.40f + 0.85f * smoothBass), 1.35f, phase * 0.92f + 0.5f, baseStroke * 1.35f, colorAt(1), 205);
        drawRibbon(canvas, focus.left, focusW, cy, maxAmp * (0.45f + 0.95f * Math.max(smoothBass, smoothLoudness) + 0.2f * onsetPulse), 1.0f, phase, baseStroke * 1.75f, colorAt(0), 240);

        if (totalEnergy > EPSILON) {
            postInvalidateOnAnimation();
        }
    }

    private void drawRibbon(
        Canvas canvas,
        float startX,
        float width,
        float centerY,
        float amplitude,
        float cycles,
        float ribbonPhase,
        float strokeWidth,
        int color,
        int alpha
    ) {
        if (amplitude <= 0.5f) return;
        wavePath.reset();
        for (int i = 0; i <= SAMPLES; i++) {
            float u = (float) i / (float) SAMPLES;
            float x = startX + u * width;
            float angle = (float) (u * Math.PI * 2.0 * cycles + ribbonPhase);
            float harmonic = (float) Math.sin(angle * 0.5f - ribbonPhase * 0.6f) * 0.28f;
            float y = centerY + ((float) Math.sin(angle) + harmonic) * amplitude * envelope[i];
            if (i == 0) {
                wavePath.moveTo(x, y);
            } else {
                wavePath.lineTo(x, y);
            }
        }
        ribbonPaint.setStrokeWidth(strokeWidth);
        ribbonPaint.setColor(withAlpha(color, alpha));
        canvas.drawPath(wavePath, ribbonPaint);
    }

    private int colorAt(int index) {
        if (palette == null || palette.length == 0) return FALLBACK_COLORS[index % FALLBACK_COLORS.length];
        return palette[Math.min(index, palette.length - 1)];
    }

    static float approach(float current, float target, float riseAlpha, float fallAlpha) {
        float next = current + (target - current) * (target > current ? riseAlpha : fallAlpha);
        return next <= EPSILON && target <= EPSILON ? 0f : next;
    }

    private static int withAlpha(int argb, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (clamped << 24) | (argb & 0x00FFFFFF);
    }

    private static float clamp01(float value) {
        return clamp(value, 0f, 1f);
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
