package dev.jason.gboardpatches.extension.frostedglass;

import android.content.Context;
import android.content.SharedPreferences;

import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;

/** Settings owned by the module; the theme ZIP remains the source of palette and alpha. */
public final class GboardFrostedGlassSettings {
    public static final String PREF_KEY_ENABLED = "pref_frosted_glass_enabled";
    public static final String PREF_KEY_BLUR_RADIUS_PX = "pref_frosted_glass_blur_radius_px";
    public static final String PREF_KEY_TRANSPARENCY_MODE = "pref_frosted_glass_transparency_mode";
    public static final String PREF_KEY_CUSTOM_OPACITY = "pref_frosted_glass_custom_opacity";
    public static final String PREF_KEY_KEY_TRANSPARENCY_MODE = "pref_frosted_glass_key_transparency_mode";
    public static final String PREF_KEY_KEY_CUSTOM_OPACITY = "pref_frosted_glass_key_custom_opacity";
    // Keep the seamless navigation bar preference in the Frosted Glass settings page.
    public static final String PREF_KEY_SEAMLESS_NAV_BAR_ENABLED = "pref_seamless_nav_bar_enabled";
    public static final boolean DEFAULT_SEAMLESS_NAV_BAR_ENABLED = true;
    public static final String PREF_KEY_MATCH_BOTTOM_COLOR = "pref_miglass_match_oem_bottom_color";
    public static final String PREF_KEY_LIGHT_TINT = "pref_miglass_light_tint_percent";
    public static final String PREF_KEY_DARK_TINT = "pref_miglass_dark_tint_percent";
    public static final String[] TOOLBAR_KEYS = {
        "pref_miglass_toolbar_start_dp", "pref_miglass_toolbar_end_dp",
        "pref_miglass_toolbar_top_dp", "pref_miglass_toolbar_spacing_dp",
        "pref_miglass_toolbar_bottom_dp"
    };
    private static final int[] TOOLBAR_DEFAULTS = {4, 4, 4, 0, 0};
    public static int toolbarMax(int i) { return i == 3 ? 8 : 24; }
    public static int toolbarDp(SharedPreferences p, int i) {
        if (i < 0 || i >= TOOLBAR_KEYS.length) return 0;
        try {
            Object v = p == null ? null : p.getAll().get(TOOLBAR_KEYS[i]);
            int n = v instanceof Number ? ((Number)v).intValue() : Integer.parseInt(String.valueOf(v));
            return Math.max(0, Math.min(toolbarMax(i), n));
        } catch (Throwable ignored) { return TOOLBAR_DEFAULTS[i]; }
    }
    public static boolean writeToolbarDp(Context c, int i, int n) {
        return c != null && i >= 0 && i < TOOLBAR_KEYS.length && editor(c)
                .putInt(TOOLBAR_KEYS[i], Math.max(0, Math.min(toolbarMax(i), n))).commit();
    }
    public static final String PREF_MIUIX_SMOOTHING = "pref_miuix_glass_smoothing";
    public static final String PREF_MIUIX_SHADOW = "pref_miuix_glass_shadow";
    public static final String PREF_MIUIX_BOLD = "pref_miuix_glass_panel_bold";
    public static int readMiuixOpt(SharedPreferences p,boolean shadow) {
        int fallback=shadow?150:100;
        try{
            Object raw=p==null?null:p.getAll().get(shadow?PREF_MIUIX_SHADOW:PREF_MIUIX_SMOOTHING);
            int n=raw instanceof Number v?v.intValue():Integer.parseInt(String.valueOf(raw));
            return Math.max(0,Math.min(shadow?300:100,n));
        }catch(Throwable ignored){return fallback;}
    }
    public static boolean writeMiuixOpt(Context c,boolean shadow,int n){
        return c!=null&&editor(c).putInt(shadow?PREF_MIUIX_SHADOW:PREF_MIUIX_SMOOTHING,
                Math.max(0,Math.min(shadow?300:100,n))).commit();
    }
    public static boolean readMiuixBold(SharedPreferences p){
        return p!=null&&Boolean.TRUE.equals(p.getAll().get(PREF_MIUIX_BOLD));
    }
    public static boolean writeMiuixBold(Context c,boolean bold){
        return c!=null&&editor(c).putBoolean(PREF_MIUIX_BOLD,bold).commit();
    }
    public static final String PREF_MIUIX_SHELL = "pref_miuix_glass_shell_strength";
    public static final String PREF_MIUIX_KEYS = "pref_miuix_glass_key_strength";
    public static int readMiuixStrength(SharedPreferences p, boolean keys) {
        try {
            Object raw = p == null ? null : p.getAll().get(keys ? PREF_MIUIX_KEYS : PREF_MIUIX_SHELL);
            return sanitizeOpacity(raw instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(raw)));
        } catch (Throwable ignored) { return 100; }
    }
    public static boolean writeMiuixStrength(Context c, boolean keys, int strength) {
        return c != null && editor(c).putInt(keys ? PREF_MIUIX_KEYS : PREF_MIUIX_SHELL,
                sanitizeOpacity(strength)).commit();
    }

    public static final int DEFAULT_LIGHT_TINT = 40;
    public static final int DEFAULT_DARK_TINT = 60;

    public static int readContrastTint(SharedPreferences preferences, boolean dark) {
        int fallback = dark ? DEFAULT_DARK_TINT : DEFAULT_LIGHT_TINT;
        if (preferences == null) return fallback;
        try {
            Object raw = preferences.getAll().get(dark ? PREF_KEY_DARK_TINT : PREF_KEY_LIGHT_TINT);
            return sanitizeOpacity(raw instanceof Number n ? n.intValue()
                    : Integer.parseInt(String.valueOf(raw)));
        } catch (Throwable ignored) { return fallback; }
    }

    public static boolean writeContrastTint(Context context, boolean dark, int percent) {
        return context != null && editor(context)
                .putInt(dark ? PREF_KEY_DARK_TINT : PREF_KEY_LIGHT_TINT, sanitizeOpacity(percent)).commit();
    }

    public static boolean readMatchBottomColorEnabled(SharedPreferences preferences) {
        Object value = preferences == null ? null : preferences.getAll().get(PREF_KEY_MATCH_BOTTOM_COLOR);
        return Boolean.TRUE.equals(value) || (value instanceof String text && "true".equalsIgnoreCase(text));
    }

    public static boolean writeMatchBottomColorEnabled(Context context, boolean enabled) {
        return context != null && editor(context).putBoolean(PREF_KEY_MATCH_BOTTOM_COLOR, enabled).commit();
    }
    private static final String PREF_KEY_HEADER_ALPHA = "pref_frosted_glass_header_alpha";
    private static final String PREF_KEY_BODY_ALPHA = "pref_frosted_glass_body_alpha";
    private static final String PREF_KEY_KEYTOP_ALPHA = "pref_frosted_glass_keytop_alpha";
    public static final boolean DEFAULT_ENABLED = false;
    public static final int DEFAULT_BLUR_STRENGTH = 20;
    public static final String TRANSPARENCY_MODE_THEME = "theme";
    public static final String TRANSPARENCY_MODE_CUSTOM = "custom";
    public static final int DEFAULT_CUSTOM_OPACITY = 20;
    public static final int MIN_BLUR_STRENGTH = 1;
    public static final int MAX_BLUR_STRENGTH = 100;
    public static final int MIN_BLUR_RADIUS_PX = 1;
    public static final int MAX_BLUR_RADIUS_PX = 160;

    private GboardFrostedGlassSettings() {
    }

    public static boolean readEnabled(SharedPreferences preferences) {
        if (preferences == null) {
            return DEFAULT_ENABLED;
        }
        Object raw = preferences.getAll().get(PREF_KEY_ENABLED);
        if (raw instanceof Boolean value) {
            return value.booleanValue();
        }
        if (raw instanceof String value) {
            if ("true".equalsIgnoreCase(value)) {
                return true;
            }
            if ("false".equalsIgnoreCase(value)) {
                return false;
            }
        }
        return DEFAULT_ENABLED;
    }

    public static int readBlurStrength(SharedPreferences preferences) {
        if (preferences == null) {
            return DEFAULT_BLUR_STRENGTH;
        }
        Object raw = preferences.getAll().get(PREF_KEY_BLUR_RADIUS_PX);
        int value;
        try {
            value = raw instanceof Number number
                    ? number.intValue() : Integer.parseInt(String.valueOf(raw));
        } catch (Throwable ignored) {
            return DEFAULT_BLUR_STRENGTH;
        }
        return sanitizeBlurStrength(value);
    }

    public static String readTransparencyMode(SharedPreferences preferences) {
        if (preferences == null) {
            return TRANSPARENCY_MODE_THEME;
        }
        String value = preferences.getString(PREF_KEY_TRANSPARENCY_MODE,
                TRANSPARENCY_MODE_THEME);
        return TRANSPARENCY_MODE_CUSTOM.equals(value)
                ? TRANSPARENCY_MODE_CUSTOM : TRANSPARENCY_MODE_THEME;
    }

    public static int readCustomOpacity(SharedPreferences preferences) {
        return readOpacity(preferences, PREF_KEY_CUSTOM_OPACITY);
    }

    public static String readKeyTransparencyMode(SharedPreferences preferences) {
        Object value = preferences == null ? null : preferences.getAll().get(PREF_KEY_KEY_TRANSPARENCY_MODE);
        return TRANSPARENCY_MODE_CUSTOM.equals(value) ? TRANSPARENCY_MODE_CUSTOM : TRANSPARENCY_MODE_THEME;
    }

    public static int readKeyCustomOpacity(SharedPreferences preferences) {
        return readOpacity(preferences, PREF_KEY_KEY_CUSTOM_OPACITY);
    }

    public static boolean readSeamlessNavBarEnabled(SharedPreferences preferences) {
        Object value = preferences == null ? null : preferences.getAll().get(PREF_KEY_SEAMLESS_NAV_BAR_ENABLED);
        if (value instanceof Boolean enabled) return enabled;
        if (value instanceof String text) {
            if ("true".equalsIgnoreCase(text)) return true;
            if ("false".equalsIgnoreCase(text)) return false;
        }
        return DEFAULT_SEAMLESS_NAV_BAR_ENABLED;
    }

    private static int readOpacity(SharedPreferences preferences, String key) {
        if (preferences == null) {
            return DEFAULT_CUSTOM_OPACITY;
        }
        Object raw = preferences.getAll().get(key);
        try {
            int value = raw instanceof Number number
                    ? number.intValue() : Integer.parseInt(String.valueOf(raw));
            return sanitizeOpacity(value);
        } catch (Throwable ignored) {
            return DEFAULT_CUSTOM_OPACITY;
        }
    }

    public static int sanitizeOpacity(int value) {
        return Math.max(0, Math.min(100, value));
    }

    public static int sanitizeBlurStrength(int value) {
        return Math.max(MIN_BLUR_STRENGTH, Math.min(MAX_BLUR_STRENGTH, value));
    }

    public static int blurStrengthToRadiusPx(int value) {
        int strength = sanitizeBlurStrength(value);
        float span = MAX_BLUR_RADIUS_PX - MIN_BLUR_RADIUS_PX;
        float strengthSpan = MAX_BLUR_STRENGTH - MIN_BLUR_STRENGTH;
        return Math.round(MIN_BLUR_RADIUS_PX
                + (strength - MIN_BLUR_STRENGTH) * (span / strengthSpan));
    }

    public static void ensureDefaults(SharedPreferences preferences) {
        if (preferences != null && !preferences.contains(PREF_KEY_ENABLED)) {
            preferences.edit()
                    .putBoolean(PREF_KEY_ENABLED, DEFAULT_ENABLED)
                    .putString(PREF_KEY_BLUR_RADIUS_PX,
                            Integer.toString(DEFAULT_BLUR_STRENGTH))
                    .putString(PREF_KEY_TRANSPARENCY_MODE, TRANSPARENCY_MODE_THEME)
                    .putInt(PREF_KEY_CUSTOM_OPACITY, DEFAULT_CUSTOM_OPACITY)
                    .apply();
        } else if (preferences != null && !preferences.contains(PREF_KEY_BLUR_RADIUS_PX)) {
            preferences.edit().putString(PREF_KEY_BLUR_RADIUS_PX,
                    Integer.toString(DEFAULT_BLUR_STRENGTH)).apply();
        }
        if (preferences != null && !preferences.contains(PREF_KEY_TRANSPARENCY_MODE)) {
            preferences.edit().putString(PREF_KEY_TRANSPARENCY_MODE,
                    TRANSPARENCY_MODE_THEME).apply();
        }
        if (preferences != null && !preferences.contains(PREF_KEY_CUSTOM_OPACITY)) {
            preferences.edit().putInt(PREF_KEY_CUSTOM_OPACITY,
                    DEFAULT_CUSTOM_OPACITY).apply();
        }
        if (preferences != null && !preferences.contains(PREF_KEY_KEY_TRANSPARENCY_MODE)) {
            preferences.edit().putString(PREF_KEY_KEY_TRANSPARENCY_MODE,
                    TRANSPARENCY_MODE_THEME).apply();
        }
        if (preferences != null && !preferences.contains(PREF_KEY_KEY_CUSTOM_OPACITY)) {
            preferences.edit().putInt(PREF_KEY_KEY_CUSTOM_OPACITY, DEFAULT_CUSTOM_OPACITY).apply();
        }
    }

    public static boolean writeEnabled(Context context, boolean enabled) {
        if (context == null) {
            return false;
        }
        boolean committed = editor(context).putBoolean(PREF_KEY_ENABLED, enabled).commit();
        if (committed) {

        }
        return committed;
    }

    public static boolean writeBlurStrength(Context context, int strength) {
        if (context == null) {
            return false;
        }
        boolean committed = editor(context).putString(PREF_KEY_BLUR_RADIUS_PX,
                        Integer.toString(sanitizeBlurStrength(strength))).commit();
        if (committed) {

        }
        return committed;
    }

    public static boolean writeTransparencyMode(Context context, String mode) {
        return writeMode(context, PREF_KEY_TRANSPARENCY_MODE, mode);
    }

    public static boolean writeKeyTransparencyMode(Context context, String mode) {
        return writeMode(context, PREF_KEY_KEY_TRANSPARENCY_MODE, mode);
    }

    private static boolean writeMode(Context context, String key, String mode) {
        if (context == null) {
            return false;
        }
        String value = TRANSPARENCY_MODE_CUSTOM.equals(mode)
                ? TRANSPARENCY_MODE_CUSTOM : TRANSPARENCY_MODE_THEME;
        return editor(context)
                .putString(key, value).commit();
    }

    public static boolean writeCustomOpacity(Context context, int opacity) {
        return writeOpacity(context, PREF_KEY_CUSTOM_OPACITY, opacity);
    }

    public static boolean writeKeyCustomOpacity(Context context, int opacity) {
        return writeOpacity(context, PREF_KEY_KEY_CUSTOM_OPACITY, opacity);
    }

    private static boolean writeOpacity(Context context, String key, int opacity) {
        if (context == null) {
            return false;
        }
        SharedPreferences.Editor editor = editor(context)
                .putInt(key, sanitizeOpacity(opacity));
        if (PREF_KEY_CUSTOM_OPACITY.equals(key)) {
            editor.putString(PREF_KEY_HEADER_ALPHA, Integer.toString(alphaByte(opacity)))
                    .putString(PREF_KEY_BODY_ALPHA, Integer.toString(alphaByte(opacity)))
                    .putString(PREF_KEY_KEYTOP_ALPHA, Integer.toString(alphaByte(opacity)));
        }
        return editor.commit();
    }

    public static boolean writeSeamlessNavBarEnabled(Context context, boolean enabled) {
        if (context == null) {
            return false;
        }
        return editor(context)
                .putBoolean(PREF_KEY_SEAMLESS_NAV_BAR_ENABLED, enabled).commit();
    }

    /** The settings page's single write path; runtime reads use the guarded runtime store. */
    private static SharedPreferences.Editor editor(Context context) {
        return GboardPatchesSettings.preferences(context).edit();
    }

    private static int alphaByte(int opacity) {
        return Math.round((100 - sanitizeOpacity(opacity)) * 255f / 100f);
    }
}
