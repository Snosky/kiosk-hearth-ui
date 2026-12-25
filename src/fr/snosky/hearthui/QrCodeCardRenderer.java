// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import java.util.Map;
import me.jxl.kiosk.plugins.CardRenderer;
import me.jxl.kiosk.plugins.CardSurface;

/**
 * Draws an offline-generated QR code onto a Kiosk Satellite native {@code texture} card surface.
 *
 * <p>Re-encodes only when the resolved payload changes and draws only when requested (appearance,
 * resize, or arg change) so steady-state CPU usage is zero.
 */
public final class QrCodeCardRenderer implements CardRenderer {
    public static final String RENDERER_KEY = "qr_code";

    private static final int DEFAULT_FG = Color.rgb(0x11, 0x11, 0x11);
    private static final int DEFAULT_BG = Color.WHITE;

    private final Paint bgPaint = new Paint();
    private final Paint fgPaint = new Paint();

    private String lastPayload = "";
    private boolean showFrame = true;
    private QrCodeEncoder.QrMatrix matrix;
    private boolean encodeError;

    public QrCodeCardRenderer(CardSurface surface, Map<String, Object> args) {
        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(DEFAULT_BG);
        bgPaint.setAntiAlias(false);

        fgPaint.setStyle(Paint.Style.FILL);
        fgPaint.setColor(DEFAULT_FG);
        fgPaint.setAntiAlias(false);

        applyArgs(args);
    }

    @Override
    public void onArgs(CardSurface surface, Map<String, Object> args) {
        boolean changed = applyArgs(args);
        if (changed) {
            surface.requestFrame();
        }
    }

    @Override
    public void onResize(CardSurface surface, int width, int height) {
        surface.requestFrame();
    }

    @Override
    public void onFrame(CardSurface surface, long frameTimeNanos) {
        Canvas canvas = surface.lockCanvas();
        if (canvas == null) return;
        try {
            int w = canvas.getWidth();
            int h = canvas.getHeight();
            if (w <= 0 || h <= 0) return;

            canvas.drawColor(showFrame ? DEFAULT_BG : Color.TRANSPARENT, PorterDuff.Mode.SRC);

            QrCodeEncoder.QrMatrix qr = this.matrix;
            if (qr == null || encodeError) {
                return;
            }

            int quietModules = showFrame ? 2 : 4;
            int totalModules = qr.size + quietModules * 2;
            int side = Math.min(w, h);
            float cellSize = (float) side / (float) totalModules;

            float originX = (w - cellSize * totalModules) * 0.5f;
            float originY = (h - cellSize * totalModules) * 0.5f;

            // Ensure crisp white backing directly behind the QR matrix even without outer frame.
            canvas.drawRect(
                originX,
                originY,
                originX + cellSize * totalModules,
                originY + cellSize * totalModules,
                bgPaint
            );

            for (int y = 0; y < qr.size; y++) {
                float top = originY + (y + quietModules) * cellSize;
                float bottom = originY + (y + quietModules + 1) * cellSize;
                int runStart = -1;
                for (int x = 0; x <= qr.size; x++) {
                    boolean dark = x < qr.size && qr.isDark(x, y);
                    if (dark && runStart < 0) {
                        runStart = x;
                    } else if (!dark && runStart >= 0) {
                        float left = originX + (runStart + quietModules) * cellSize;
                        float right = originX + (x + quietModules) * cellSize;
                        // Slight overlap avoids hairline seams between adjacent runs on fractional scales.
                        canvas.drawRect(left, top, right + 0.1f, bottom + 0.1f, fgPaint);
                        runStart = -1;
                    }
                }
            }
        } finally {
            surface.unlockCanvasAndPost(canvas);
        }
    }

    @Override
    public void onDestroy() {
        matrix = null;
        lastPayload = "";
    }

    private boolean applyArgs(Map<String, Object> args) {
        String payload = QrCodePayload.fromArgs(args);
        boolean nextShowFrame = args == null || QrCodePayload.bool(args, "show_frame", true);
        boolean frameChanged = nextShowFrame != showFrame;
        showFrame = nextShowFrame;

        if (payload.equals(lastPayload)) {
            return frameChanged;
        }
        lastPayload = payload;
        if (payload.isEmpty()) {
            matrix = null;
            encodeError = false;
            return true;
        }
        try {
            matrix = QrCodeEncoder.encode(payload);
            encodeError = false;
        } catch (IllegalArgumentException ignored) {
            matrix = null;
            encodeError = true;
        }
        return true;
    }
}
