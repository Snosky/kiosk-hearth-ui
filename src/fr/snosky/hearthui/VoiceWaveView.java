// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

/**
 * Zero-allocation hardware-Canvas organic wave visualizer for the Hearth UI Voice Skin.
 *
 * <p>Smoothly eases toward real-time {@code voice.level} readings (~30 Hz) and differentiates
 * listening / processing / responding / error / idle states without expensive blur shaders.
 */
final class VoiceWaveView extends View {
    private static final long ACTIVE_FRAME_MS = 33L; // ~30 FPS ceiling
    private static final long IDLE_FRAME_MS = 55L;   // ~18 FPS gentle rest breath
    private static final int WAVE_SAMPLES = 36;

    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            frameScheduled = false;
            if (!disposed) {
                invalidate();
            }
        }
    };

    private volatile float targetLevel;
    private volatile boolean reactive = true;
    private volatile String voiceState = "idle";
    private volatile int primaryColor = 0xFFDCA255;
    private volatile int secondaryColor = 0xFFEBB872;
    private volatile int dangerColor = 0xFFF26D78;

    private float shownLevel;
    private boolean frameScheduled;
    private boolean disposed;

    VoiceWaveView(Context context) {
        super(context);
        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);
        setWillNotDraw(false);
    }

    void setTargetLevel(float level) {
        this.targetLevel = Math.max(0f, Math.min(1f, level));
    }

    void setReactive(boolean reactive) {
        this.reactive = reactive;
    }

    void setVoiceState(String state) {
        this.voiceState = state == null ? "idle" : state;
        invalidate();
    }

    void setColors(int primary, int secondary, int danger) {
        this.primaryColor = primary;
        this.secondaryColor = secondary;
        this.dangerColor = danger;
        invalidate();
    }

    void dispose() {
        disposed = true;
        if (frameScheduled) {
            removeCallbacks(tickRunnable);
            frameScheduled = false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        dispose();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        try {
            if (disposed) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float density = getResources().getDisplayMetrics().density;
            if (density <= 0f) density = 1f;

            long nowMs = SystemClock.uptimeMillis();
            float timeSec = nowMs * 0.001f;
            String state = voiceState;
            float desired = reactive ? targetLevel : 0f;
            shownLevel += (desired - shownLevel) * 0.24f;
            if (shownLevel < 0.002f) shownLevel = 0f;

            float cy = h * 0.5f;
            int activePrimary = "error".equals(state) ? dangerColor : primaryColor;
            int activeSecondary = secondaryColor;

            if ("processing".equals(state)) {
                drawProcessingPulse(canvas, w, cy, density, timeSec, activePrimary, activeSecondary);
            } else {
                drawOrganicWaves(canvas, w, h, cy, density, timeSec, state, activePrimary, activeSecondary);
            }

            if (!frameScheduled && !disposed) {
                frameScheduled = true;
                long delay = "idle".equals(state) && shownLevel < 0.02f ? IDLE_FRAME_MS : ACTIVE_FRAME_MS;
                postDelayed(tickRunnable, delay);
            }
        } catch (Throwable ignored) {
            dispose();
        }
    }

    private void drawOrganicWaves(
        Canvas canvas,
        int w,
        int h,
        float cy,
        float density,
        float timeSec,
        String state,
        int colPrimary,
        int colSecondary
    ) {
        float maxAmp = Math.max(4f * density, h * 0.40f);
        boolean activeVoice = "listening".equals(state) || "responding".equals(state);
        float baseIdle = activeVoice ? 0.14f : 0.07f;
        float breath = (float) (0.5 + 0.5 * Math.sin(timeSec * (activeVoice ? 3.2f : 1.7f)));
        float energy = Math.min(1f, baseIdle + 0.06f * breath + shownLevel * 0.85f);

        // Soft glowing base horizon under the main wave
        glowPaint.setStrokeWidth(5.5f * density);
        glowPaint.setColor(Color.argb(Math.round(40 + 68 * energy), Color.red(colPrimary), Color.green(colPrimary), Color.blue(colPrimary)));
        buildWavePath(w, cy, maxAmp * energy * 0.92f, 2.2f, timeSec * 4.2f);
        canvas.drawPath(wavePath, glowPaint);

        // Secondary harmonic wave (subtle depth)
        wavePaint.setStrokeWidth(1.6f * density);
        wavePaint.setColor(Color.argb(Math.round(95 + 80 * energy), Color.red(colSecondary), Color.green(colSecondary), Color.blue(colSecondary)));
        buildWavePath(w, cy, maxAmp * energy * 0.66f, 3.1f, -timeSec * 3.1f + 1.4f);
        canvas.drawPath(wavePath, wavePaint);

        // Third whisper harmonic when speaking or listening with energy
        if (energy > 0.16f) {
            wavePaint.setStrokeWidth(1.2f * density);
            wavePaint.setColor(Color.argb(Math.round(55 + 75 * energy), Color.red(colPrimary), Color.green(colPrimary), Color.blue(colPrimary)));
            buildWavePath(w, cy, maxAmp * energy * 0.45f, 4.4f, timeSec * 5.6f + 2.6f);
            canvas.drawPath(wavePath, wavePaint);
        }

        // Crisp foreground main wave
        wavePaint.setStrokeWidth(2.3f * density);
        wavePaint.setColor(Color.argb(Math.round(185 + 70 * energy), Color.red(colPrimary), Color.green(colPrimary), Color.blue(colPrimary)));
        buildWavePath(w, cy, maxAmp * energy * 0.92f, 2.2f, timeSec * 4.2f);
        canvas.drawPath(wavePath, wavePaint);
    }

    private void buildWavePath(int w, float cy, float amplitude, float cycles, float phase) {
        wavePath.rewind();
        float padX = w * 0.04f;
        float span = w - padX * 2f;
        if (span <= 1f) return;

        for (int i = 0; i <= WAVE_SAMPLES; i++) {
            float u = i / (float) WAVE_SAMPLES;
            float x = padX + u * span;
            // Raised sine taper so endpoints meet the centerline gracefully
            float envelope = (float) Math.sin(u * Math.PI);
            envelope = envelope * envelope;
            float y = cy + (float) Math.sin(u * cycles * Math.PI * 2.0 + phase) * amplitude * envelope;
            if (i == 0) {
                wavePath.moveTo(x, y);
            } else {
                wavePath.lineTo(x, y);
            }
        }
    }

    private void drawProcessingPulse(
        Canvas canvas,
        int w,
        float cy,
        float density,
        float timeSec,
        int colPrimary,
        int colSecondary
    ) {
        float padX = w * 0.08f;
        float span = w - padX * 2f;

        // Subtle baseline track
        wavePaint.setStrokeWidth(1.4f * density);
        wavePaint.setColor(Color.argb(56, Color.red(colPrimary), Color.green(colPrimary), Color.blue(colPrimary)));
        canvas.drawLine(padX, cy, w - padX, cy, wavePaint);

        // Smooth ping-pong glowing ribbon
        float sweep = (float) (0.5 - 0.5 * Math.cos(timeSec * 2.6f));
        float cx = padX + sweep * span;
        float seg = Math.min(span * 0.34f, 52f * density);
        glowPaint.setStrokeWidth(6f * density);
        glowPaint.setColor(Color.argb(64, Color.red(colSecondary), Color.green(colSecondary), Color.blue(colSecondary)));
        canvas.drawLine(Math.max(padX, cx - seg * 0.5f), cy, Math.min(w - padX, cx + seg * 0.5f), cy, glowPaint);

        // Three gentle breathing dots centered
        float midX = w * 0.5f;
        float gap = 12f * density;
        for (int i = -1; i <= 1; i++) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(timeSec * 4.5f - (i + 1) * 0.9f));
            float r = (2.4f + 1.8f * pulse) * density;
            int col = (i == 0) ? colSecondary : colPrimary;
            fillPaint.setColor(Color.argb(Math.round(110 + 140 * pulse), Color.red(col), Color.green(col), Color.blue(col)));
            canvas.drawCircle(midX + i * gap, cy, r, fillPaint);
        }
    }
}
