// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.Locale;
import me.jxl.kiosk.plugins.KsTheme;

/**
 * Shared warm material palettes (Light & Dark) matching the four Hearth UI dashboard skins,
 * plus deterministic Voice Match speaker badge tints.
 */
public final class HearthPalette {
    public static final String KEY_WALNUT_HONEY = "walnut-honey";
    public static final String KEY_NOCTURNAL_PLUM = "nocturnal-plum";
    public static final String KEY_BRONZE_ESPRESSO = "bronze-espresso";
    public static final String KEY_WARM_STONE = "warm-stone";
    public static final String KEY_FOLLOW_KS = "follow-ks";

    public static final String OPT_WALNUT_HONEY = "Walnut & Honey";
    public static final String OPT_NOCTURNAL_PLUM = "Nocturnal Plum";
    public static final String OPT_BRONZE_ESPRESSO = "Bronze & Espresso";
    public static final String OPT_WARM_STONE = "Warm Stone";
    public static final String OPT_FOLLOW_KS = "Follow Kiosk Satellite theme";

    public static final String[] PALETTE_OPTIONS = new String[] {
        OPT_WALNUT_HONEY,
        OPT_NOCTURNAL_PLUM,
        OPT_BRONZE_ESPRESSO,
        OPT_WARM_STONE,
        OPT_FOLLOW_KS
    };

    private static final int[] SPEAKER_ACCENTS_DARK = new int[] {
        0xFFDCA255, // Honey
        0xFFCB90B9, // Plum
        0xFFD49B6A, // Bronze
        0xFF89B5A6  // Stone
    };

    private static final int[] SPEAKER_ACCENTS_LIGHT = new int[] {
        0xFFA86D28, // Honey
        0xFF7F4E71, // Plum
        0xFF9A6338, // Bronze
        0xFF527268  // Stone
    };

    public final int backdrop;
    public final int surface;
    public final int surfaceElevated;
    public final int border;
    public final int text;
    public final int muted;
    public final int accent;
    public final int accentSoft;
    public final int secondary;
    public final int danger;
    public final int success;

    private HearthPalette(
        int backdrop,
        int surface,
        int surfaceElevated,
        int border,
        int text,
        int muted,
        int accent,
        int accentSoft,
        int secondary,
        int danger,
        int success
    ) {
        this.backdrop = backdrop;
        this.surface = surface;
        this.surfaceElevated = surfaceElevated;
        this.border = border;
        this.text = text;
        this.muted = muted;
        this.accent = accent;
        this.accentSoft = accentSoft;
        this.secondary = secondary;
        this.danger = danger;
        this.success = success;
    }

    /** Normalizes a palette key or localized label to a canonical palette key. */
    public static String normalizeKey(String paletteOption) {
        if (paletteOption == null) return KEY_WALNUT_HONEY;
        String lower = paletteOption.trim().toLowerCase(Locale.ROOT);
        if (KEY_FOLLOW_KS.equals(lower)
            || "follow kiosk satellite theme".equals(lower)
            || "suivre le th\u00e8me ks".equals(lower)) {
            return KEY_FOLLOW_KS;
        }
        if (KEY_NOCTURNAL_PLUM.equals(lower)
            || "nocturnal plum".equals(lower)
            || "prune nocturne".equals(lower)) {
            return KEY_NOCTURNAL_PLUM;
        }
        if (KEY_BRONZE_ESPRESSO.equals(lower)
            || "bronze & espresso".equals(lower)
            || "bronze & expresso".equals(lower)) {
            return KEY_BRONZE_ESPRESSO;
        }
        if (KEY_WARM_STONE.equals(lower)
            || "warm stone".equals(lower)
            || "pierre chaude".equals(lower)) {
            return KEY_WARM_STONE;
        }
        return KEY_WALNUT_HONEY;
    }

    /** Returns true when {@code value} is a recognized palette key or label. */
    public static boolean isValidOption(String value) {
        if (value == null || value.trim().isEmpty()) return false;
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return KEY_WALNUT_HONEY.equals(lower)
            || "walnut & honey".equals(lower)
            || "noyer & miel".equals(lower)
            || KEY_NOCTURNAL_PLUM.equals(lower)
            || "nocturnal plum".equals(lower)
            || "prune nocturne".equals(lower)
            || KEY_BRONZE_ESPRESSO.equals(lower)
            || "bronze & espresso".equals(lower)
            || "bronze & expresso".equals(lower)
            || KEY_WARM_STONE.equals(lower)
            || "warm stone".equals(lower)
            || "pierre chaude".equals(lower)
            || KEY_FOLLOW_KS.equals(lower)
            || "follow kiosk satellite theme".equals(lower)
            || "suivre le th\u00e8me ks".equals(lower);
    }

    /**
     * Normalizes a recognized palette key or localized label to its canonical {@code OPT_*} string,
     * or returns {@code null} if {@code value} is not recognized.
     */
    public static String normalizeOption(String value) {
        if (!isValidOption(value)) return null;
        String key = normalizeKey(value);
        if (KEY_FOLLOW_KS.equals(key)) return OPT_FOLLOW_KS;
        if (KEY_NOCTURNAL_PLUM.equals(key)) return OPT_NOCTURNAL_PLUM;
        if (KEY_BRONZE_ESPRESSO.equals(key)) return OPT_BRONZE_ESPRESSO;
        if (KEY_WARM_STONE.equals(key)) return OPT_WARM_STONE;
        return OPT_WALNUT_HONEY;
    }

    /** Resolves a {@link HearthPalette} for the given option, dark mode flag, and optional host theme. */
    public static HearthPalette resolve(String paletteOption, boolean dark, KsTheme ksTheme) {
        String key = normalizeKey(paletteOption);
        if (KEY_FOLLOW_KS.equals(key) && ksTheme != null) {
            return fromKsTheme(ksTheme, dark);
        }
        if (KEY_NOCTURNAL_PLUM.equals(key)) {
            return dark
                ? new HearthPalette(
                    0xFF130F12, 0xFF1C161A, 0xFF251E23, 0x26FFFFFF,
                    0xFFF3F4F6, 0xFFA49CA3, 0xFFCB90B9, 0x2CCB90B9,
                    0xFFDBAACE, 0xFFF26D78, 0xFF45C289)
                : new HearthPalette(
                    0xFFF5F2F4, 0xFFFDFBFC, 0xFFFFFFFF, 0x1A16171A,
                    0xFF16171A, 0xFF5A5F68, 0xFF7F4E71, 0x227F4E71,
                    0xFF9E6A8F, 0xFFCF3642, 0xFF1F8A5B);
        }
        if (KEY_BRONZE_ESPRESSO.equals(key)) {
            return dark
                ? new HearthPalette(
                    0xFF12100E, 0xFF1B1815, 0xFF24201C, 0x24F5EBDC,
                    0xFFF5F1EB, 0xFFABA195, 0xFFD49B6A, 0x2CD49B6A,
                    0xFFE3B286, 0xFFF26D78, 0xFF45C289)
                : new HearthPalette(
                    0xFFF6F2EC, 0xFFFDFBF8, 0xFFFFFFFF, 0x1A16171A,
                    0xFF16171A, 0xFF5A554F, 0xFF9A6338, 0x229A6338,
                    0xFFB87C4D, 0xFFCF3642, 0xFF1F8A5B);
        }
        if (KEY_WARM_STONE.equals(key)) {
            return dark
                ? new HearthPalette(
                    0xFF101212, 0xFF181B1B, 0xFF202424, 0x24F0F5F3,
                    0xFFF2F4F3, 0xFF9DA5A3, 0xFF89B5A6, 0x2C89B5A6,
                    0xFFA6CFC1, 0xFFF26D78, 0xFF45C289)
                : new HearthPalette(
                    0xFFF3F2EE, 0xFFFBFAF7, 0xFFFFFFFF, 0x1A16171A,
                    0xFF18191B, 0xFF5C5E62, 0xFF527268, 0x22527268,
                    0xFF6E9286, 0xFFCF3642, 0xFF1F8A5B);
        }
        // Default: Walnut & Honey
        return dark
            ? new HearthPalette(
                0xFF0D0B0A, 0xFF171411, 0xFF211C18, 0x24F5EBDC,
                0xFFF5F1EB, 0xFFABA195, 0xFFDCA255, 0x2CDCA255,
                0xFFEBB872, 0xFFF26D78, 0xFF45C289)
            : new HearthPalette(
                0xFFF4F0E8, 0xFFFCFAF6, 0xFFFFFFFF, 0x1A16171A,
                0xFF1A1613, 0xFF5F574E, 0xFFA86D28, 0x22A86D28,
                0xFFC4863C, 0xFFCF3642, 0xFF1F8A5B);
    }

    private static HearthPalette fromKsTheme(KsTheme theme, boolean dark) {
        int primary = safeRole(theme, "primary", dark ? 0xFFDCA255 : 0xFFA86D28);
        int tertiary = safeRole(theme, "tertiary", primary);
        int surface = safeRole(theme, "surfaceContainerHigh", dark ? 0xFF1E1B18 : 0xFFFCFAF6);
        int surfaceElevated = safeRole(theme, "surfaceContainerHighest", surface);
        int bg = safeRole(theme, "surface", dark ? 0xFF100E0C : 0xFFF4F0E8);
        int text = safeRole(theme, "onSurface", dark ? 0xFFF5F1EB : 0xFF1A1613);
        int muted = safeRole(theme, "onSurfaceVariant", dark ? 0xFFABA195 : 0xFF5F574E);
        int border = safeRole(theme, "outlineVariant", dark ? 0x26FFFFFF : 0x1F000000);
        int danger = safeRole(theme, "error", dark ? 0xFFF26D78 : 0xFFCF3642);
        int success = safeRole(theme, "success", dark ? 0xFF45C289 : 0xFF1F8A5B);
        int accentSoft = (0x28 << 24) | (primary & 0x00FFFFFF);
        return new HearthPalette(bg, surface, surfaceElevated, border, text, muted, primary, accentSoft, tertiary, danger, success);
    }

    private static int safeRole(KsTheme theme, String role, int fallback) {
        try {
            return theme.color(role);
        } catch (IllegalArgumentException | LinkageError ignored) {
            return fallback;
        }
    }

    /**
     * Deterministically selects a warm accent color for any Voice Match speaker name
     * without hardcoding personal identities.
     */
    public static int speakerAccent(String speakerName, boolean dark) {
        int[] pool = dark ? SPEAKER_ACCENTS_DARK : SPEAKER_ACCENTS_LIGHT;
        if (speakerName == null || speakerName.trim().isEmpty()) {
            return pool[0];
        }
        String normalized = speakerName.trim().toLowerCase(Locale.ROOT);
        int hash = normalized.hashCode();
        int idx = (hash & 0x7FFFFFFF) % pool.length;
        return pool[idx];
    }

    /**
     * Parses a {@code #RRGGBB} or {@code #AARRGGBB} hex color string into an ARGB int,
     * returning {@code 0} if the input is null, empty, or malformed.
     */
    public static int parseHexColor(String hex) {
        if (hex == null) return 0;
        String trimmed = hex.trim();
        if (!trimmed.startsWith("#")) return 0;
        String digits = trimmed.substring(1);
        if (digits.length() != 6 && digits.length() != 8) return 0;
        try {
            long value = Long.parseLong(digits, 16);
            if (digits.length() == 6) {
                value |= 0xFF000000L;
            }
            return (int) value;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public static int withAlpha(int argb, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (clamped << 24) | (argb & 0x00FFFFFF);
    }
}
