package dev.jason.gboardpatches.extension.frostedglass;

import android.os.Build;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.Collections;

import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.frostedglass.GboardFrostedGlassSettings;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettingsContract;
import dev.jason.gboardpatches.extension.settings.GboardPatchesSettings;
import dev.jason.gboardpatches.extension.settings.GboardPatchesFeatureAvailability;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/** Settings entry for the Android 12+ live Window blur PoC. */
public final class GboardFrostedGlassSettingsFeature
        implements GboardPatchesSettingsContract.Feature {
    private static final String TAG = "GboardPatches";
    private static final String FAQ_NOT_WORKING_URL =
            "https://github.com/jasonwu1994/Gboard-patches/issues/68";
    private static final String FAQ_FLICKERING_URL =
            "https://github.com/jasonwu1994/Gboard-patches/issues/58";
    private final String entryTitle;
    private final String entrySummary;
    private final String headerBadge;
    private final String errorTitle;
    private final String errorSummary;
    private final String sectionTitle;
    private final String enabledTitle;
    private final String enabledSummary;
    private final String transparencyHelpTitle;
    private final String transparencyHelpSummary;
    private final String radiusTitle;
    private final String radiusSummary;
    private final String radiusHint;
    private final String transparencyTitle;
    private final String transparencySummary;
    private final String transparencyTheme;
    private final String transparencyCustom;
    private final String opacityTitle;
    private final String opacitySummary;
    private final String opacityHint;
    private final String keyTransparencyTitle;
    private final String keyTransparencySummary;
    private final String keyOpacityTitle;
    private final String keyOpacitySummary;
    private final String seamlessTitle;
    private final String seamlessSummary;
    private final String faqSection;
    private final String faqNotWorkingTitle;
    private final String faqFlickeringTitle;

    public GboardFrostedGlassSettingsFeature(Context context) {
        entryTitle = text(context, R.string.gboard_patches_frosted_glass_title) + " / Miuix Glass T29";
        entrySummary = text(context, R.string.gboard_patches_frosted_glass_summary);
        headerBadge = text(context, R.string.gboard_patches_header_badge);
        errorTitle = text(context, R.string.gboard_patches_frosted_glass_error_title);
        errorSummary = text(context, R.string.gboard_patches_frosted_glass_error_summary);
        sectionTitle = text(context, R.string.gboard_patches_frosted_glass_section);
        enabledTitle = text(context, R.string.gboard_patches_frosted_glass_enabled_title);
        enabledSummary = text(context, R.string.gboard_patches_frosted_glass_enabled_summary);
        transparencyHelpTitle = text(context, R.string.gboard_patches_frosted_glass_transparency_help_title);
        transparencyHelpSummary = text(context, R.string.gboard_patches_frosted_glass_transparency_help_summary);
        radiusTitle = text(context, R.string.gboard_patches_frosted_glass_radius_title);
        radiusSummary = text(context, R.string.gboard_patches_frosted_glass_radius_summary);
        radiusHint = text(context, R.string.gboard_patches_frosted_glass_radius_hint);
        transparencyTitle = text(context, R.string.gboard_patches_frosted_glass_transparency_title);
        transparencySummary = text(context, R.string.gboard_patches_frosted_glass_transparency_summary);
        transparencyTheme = text(context, R.string.gboard_patches_frosted_glass_transparency_theme);
        transparencyCustom = text(context, R.string.gboard_patches_frosted_glass_transparency_custom);
        opacityTitle = text(context, R.string.gboard_patches_frosted_glass_opacity_title);
        opacitySummary = text(context, R.string.gboard_patches_frosted_glass_opacity_summary);
        opacityHint = text(context, R.string.gboard_patches_frosted_glass_opacity_hint);
        keyTransparencyTitle = text(context, R.string.gboard_patches_frosted_glass_key_transparency_title);
        keyTransparencySummary = text(context, R.string.gboard_patches_frosted_glass_key_transparency_summary);
        keyOpacityTitle = text(context, R.string.gboard_patches_frosted_glass_key_opacity_title);
        keyOpacitySummary = text(context, R.string.gboard_patches_frosted_glass_key_opacity_summary);
        seamlessTitle = text(context, R.string.gboard_patches_frosted_glass_seamless_nav_bar_title);
        seamlessSummary = text(context, R.string.gboard_patches_frosted_glass_seamless_nav_bar_summary);
        faqSection = text(context, R.string.gboard_patches_frosted_glass_faq_section);
        faqNotWorkingTitle = text(context, R.string.gboard_patches_frosted_glass_faq_not_working_title);
        faqFlickeringTitle = text(context, R.string.gboard_patches_frosted_glass_faq_flickering_title);
    }

    private static String text(Context context, int resourceId) {
        return GboardSettingsText.get(context, resourceId);
    }

    @Override
    public String getEntryTitle() {
        return entryTitle;
    }

    @Override
    public String getEntrySummary() {
        return entrySummary;
    }

    @Override
    public boolean isAvailable(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && GboardPatchesFeatureAvailability.hasFeature(
                context, GboardPatchesFeatureAvailability.FEATURE_FROSTED_GLASS);
    }

    @Override
    public GboardPatchesSettingsContract.Screen buildScreen(
            GboardPatchesSettingsContract.FeatureHost host) {
        try {
            if (host == null || host.getContext() == null) {
                return errorScreen();
            }
            Context context = host.getContext();
            SharedPreferences preferences = GboardPatchesSettings.preferences(context);
            GboardFrostedGlassSettings.ensureDefaults(preferences);
            boolean enabled = GboardFrostedGlassSettings.readEnabled(preferences);
            int strength = GboardFrostedGlassSettings.readBlurStrength(preferences);
            String transparencyMode = GboardFrostedGlassSettings.readTransparencyMode(preferences);
            int opacity = GboardFrostedGlassSettings.readCustomOpacity(preferences);
            java.util.List<GboardPatchesSettingsContract.Row> rows =
                    new java.util.ArrayList<>();
            rows.add(new GboardPatchesSettingsContract.InfoRow(
                    GboardMiGlassStatus.BUILD, GboardMiGlassStatus.probe(context), true));
            rows.add(new GboardPatchesSettingsContract.InfoRow(
                    "Last IME render status", GboardMiGlassStatus.read(context), true));
            rows.add(new GboardPatchesSettingsContract.ActionRow(
                    "Refresh MiGlass status", "", true, () -> GboardPatchesSettingsContract.refresh(host)));
            rows.add(new GboardPatchesSettingsContract.ToggleRow(
                    enabledTitle, enabledSummary, true, enabled, value -> {
                        if (!GboardFrostedGlassSettings.writeEnabled(context, value)) {
                            Log.w(TAG, "Failed to persist frosted glass state");
                        }
                        GboardPatchesSettingsContract.refresh(host);
                        requestRestart(host);
                    }));
            rows.add(new GboardPatchesSettingsContract.ToggleRow(
                    text(context, R.string.gboard_patches_frosted_glass_match_bottom_color_title),
                    text(context, R.string.gboard_patches_frosted_glass_match_bottom_color_summary),
                    true, GboardFrostedGlassSettings.readMatchBottomColorEnabled(preferences), value -> {
                        if (!GboardFrostedGlassSettings.writeMatchBottomColorEnabled(context, value))
                            Log.w(TAG, "Failed to persist OEM bottom theme color");
                        GboardPatchesSettingsContract.refresh(host);
                        requestRestart(host);
                    }));
            rows.add(new GboardPatchesSettingsContract.InfoRow(
                    transparencyHelpTitle, transparencyHelpSummary, true));
            rows.add(new GboardPatchesSettingsContract.SelectorRow(
                    radiusTitle, radiusSummary, Integer.toString(strength), enabled,
                    () -> GboardPatchesSettingsContract.showPositiveIntegerDialog(host,
                            radiusTitle, radiusHint, strength, value -> {
                                if (!GboardFrostedGlassSettings.writeBlurStrength(context, value)) {
                                    Log.w(TAG, "Failed to persist frosted glass radius");
                                }
                                GboardPatchesSettingsContract.refresh(host);
                                requestRestart(host);
                            })));
            addMiuixRow(rows, host, context, preferences, enabled, false);
            addMiuixRow(rows, host, context, preferences, enabled, true);
            addMiuixOpt(rows,host,context,preferences,enabled,false);
            addMiuixOpt(rows,host,context,preferences,enabled,true);
            rows.add(new GboardPatchesSettingsContract.ToggleRow(
                    text(context,R.string.gboard_patches_miuix_bold_title),
                    text(context,R.string.gboard_patches_miuix_bold_summary),enabled,
                    GboardFrostedGlassSettings.readMiuixBold(preferences),value->{
                        GboardFrostedGlassSettings.writeMiuixBold(context,value);
                        GboardPatchesSettingsContract.refresh(host);requestRestart(host);
                    }));
            // Keep the T23 preference indices; display bottom directly after top.
            for (int i : new int[]{0,1,2,4,3}) addToolbarRow(rows, host, context, preferences, enabled, i);
            addContrastTintRow(rows, host, context, preferences, enabled, false);
            addContrastTintRow(rows, host, context, preferences, enabled, true);
            addTransparencyRows(rows, host, context, enabled, false, transparencyMode, opacity);
            addTransparencyRows(rows, host, context, enabled, true,
                    GboardFrostedGlassSettings.readKeyTransparencyMode(preferences),
                    GboardFrostedGlassSettings.readKeyCustomOpacity(preferences));
            rows.add(new GboardPatchesSettingsContract.ToggleRow(
                    seamlessTitle, seamlessSummary, enabled,
                    GboardFrostedGlassSettings.readSeamlessNavBarEnabled(preferences), value -> {
                        if (!GboardFrostedGlassSettings.writeSeamlessNavBarEnabled(context, value)) {
                            Log.w(TAG, "Failed to persist seamless navigation bar state");
                        }
                        GboardPatchesSettingsContract.refresh(host);
                        requestRestart(host);
                    }));
            return new GboardPatchesSettingsContract.Screen(
                    entryTitle,
                    headerBadge,
                    entryTitle,
                    "",
                    Collections.emptyList(),
                    java.util.Arrays.asList(
                            new GboardPatchesSettingsContract.Section(sectionTitle, rows),
                            faqSection(host)),
                    GboardPatchesSettingsContract.RefreshPolicy.none(),
                    GboardPatchesSettingsContract.PanelStyle.FLAT);
        } catch (Throwable throwable) {
            Log.w(TAG, "Failed to render frosted glass settings", throwable);
            return errorScreen();
        }
    }

    /** Stays enabled while the glass is off: these answer why it has no effect. */
    private GboardPatchesSettingsContract.Section faqSection(
            GboardPatchesSettingsContract.FeatureHost host) {
        return new GboardPatchesSettingsContract.Section(faqSection, java.util.Arrays.asList(
                faqRow(host, faqNotWorkingTitle, FAQ_NOT_WORKING_URL),
                faqRow(host, faqFlickeringTitle, FAQ_FLICKERING_URL)));
    }

    private static GboardPatchesSettingsContract.Row faqRow(
            GboardPatchesSettingsContract.FeatureHost host, String title, String url) {
        return new GboardPatchesSettingsContract.ActionRow(title, "", true,
                () -> openFaq(host, url));
    }

    private static void openFaq(GboardPatchesSettingsContract.FeatureHost host, String url) {
        try {
            GboardPatchesSettingsContract.openExternalUrl(host, url);
        } catch (Throwable failure) {
            Log.w(TAG, "Unable to open the frosted glass FAQ", failure);
        }
    }

    private void addMiuixOpt(java.util.List<GboardPatchesSettingsContract.Row> rows,
            GboardPatchesSettingsContract.FeatureHost host,Context context,
            SharedPreferences prefs,boolean enabled,boolean shadow){
        String title=text(context,shadow?R.string.gboard_patches_miuix_shadow_title:R.string.gboard_patches_miuix_smoothing_title);
        String summary=text(context,shadow?R.string.gboard_patches_miuix_shadow_summary:R.string.gboard_patches_miuix_smoothing_summary);
        int n=GboardFrostedGlassSettings.readMiuixOpt(prefs,shadow),max=shadow?300:100;
        String range="0–"+max;
        rows.add(new GboardPatchesSettingsContract.SelectorRow(title,summary,n+"%",enabled,
                ()->GboardPatchesSettingsContract.showTextInputDialog(host,title,range,Integer.toString(n),value->{
                    try{
                        int v=Integer.parseInt(value.trim());
                        if(v<0||v>max)throw new NumberFormatException();
                        GboardFrostedGlassSettings.writeMiuixOpt(context,shadow,v);
                        GboardPatchesSettingsContract.refresh(host);requestRestart(host);
                    }catch(NumberFormatException bad){GboardPatchesSettingsContract.showMessage(host,range);}
                })));
    }

    private void addMiuixRow(java.util.List<GboardPatchesSettingsContract.Row> rows,
            GboardPatchesSettingsContract.FeatureHost host, Context context,
            SharedPreferences prefs, boolean enabled, boolean keys) {
        String title = text(context, keys ? R.string.gboard_patches_miuix_glass_key_title
                : R.string.gboard_patches_miuix_glass_shell_title);
        String summary = text(context, keys ? R.string.gboard_patches_miuix_glass_key_summary
                : R.string.gboard_patches_miuix_glass_shell_summary);
        int strength = GboardFrostedGlassSettings.readMiuixStrength(prefs, keys);
        rows.add(new GboardPatchesSettingsContract.SelectorRow(title, summary, strength + "%", enabled,
                () -> GboardPatchesSettingsContract.showTextInputDialog(host, title, "0–100",
                        Integer.toString(strength), value -> {
                            try {
                                int n = Integer.parseInt(value.trim());
                                if (n < 0 || n > 100) throw new NumberFormatException();
                                GboardFrostedGlassSettings.writeMiuixStrength(context, keys, n);
                                GboardPatchesSettingsContract.refresh(host);
                                requestRestart(host);
                            } catch (NumberFormatException invalid) {
                                GboardPatchesSettingsContract.showMessage(host, "0–100");
                            }
                        })));
    }

    private void addToolbarRow(java.util.List<GboardPatchesSettingsContract.Row> rows,
            GboardPatchesSettingsContract.FeatureHost host, Context context,
            SharedPreferences prefs, boolean enabled, int index) {
        int[] ids={R.string.gboard_patches_miglass_toolbar_start,
            R.string.gboard_patches_miglass_toolbar_end,R.string.gboard_patches_miglass_toolbar_top,
            R.string.gboard_patches_miglass_toolbar_spacing,R.string.gboard_patches_miglass_toolbar_bottom};
        String title=text(context,ids[index]);
        int dp=GboardFrostedGlassSettings.toolbarDp(prefs,index);
        int max=GboardFrostedGlassSettings.toolbarMax(index);
        String range="0–"+max+" dp";
        rows.add(new GboardPatchesSettingsContract.SelectorRow(title,
            text(context,R.string.gboard_patches_miglass_toolbar_summary)+" ("+range+")",dp+" dp",enabled,
            () -> GboardPatchesSettingsContract.showTextInputDialog(host,title,range,Integer.toString(dp),value -> {
                try {
                    int n=Integer.parseInt(value.trim());
                    if(n<0||n>max)throw new NumberFormatException();
                    GboardFrostedGlassSettings.writeToolbarDp(context,index,n);
                    GboardPatchesSettingsContract.refresh(host); requestRestart(host);
                } catch(NumberFormatException bad){ GboardPatchesSettingsContract.showMessage(host,range); }
            })));
    }
    private void addContrastTintRow(java.util.List<GboardPatchesSettingsContract.Row> rows,
            GboardPatchesSettingsContract.FeatureHost host, Context context,
            SharedPreferences preferences, boolean enabled, boolean dark) {
        String title = text(context, dark ? R.string.gboard_patches_miglass_dark_tint_title
                : R.string.gboard_patches_miglass_light_tint_title);
        String summary = text(context, R.string.gboard_patches_miglass_contrast_tint_summary);
        int percent = GboardFrostedGlassSettings.readContrastTint(preferences, dark);
        rows.add(new GboardPatchesSettingsContract.SelectorRow(title, summary, percent + "%", enabled,
                () -> GboardPatchesSettingsContract.showTextInputDialog(host, title, opacityHint,
                        Integer.toString(percent), value -> {
                            try {
                                int parsed = Integer.parseInt(value.trim());
                                if (parsed < 0 || parsed > 100) {
                                    GboardPatchesSettingsContract.showMessage(host, opacityHint);
                                    return;
                                }
                                if (!GboardFrostedGlassSettings.writeContrastTint(context, dark, parsed))
                                    Log.w(TAG, "Failed to persist MiGlass contrast tint");
                                GboardPatchesSettingsContract.refresh(host);
                                requestRestart(host);
                            } catch (NumberFormatException invalid) {
                                GboardPatchesSettingsContract.showMessage(host, opacityHint);
                            }
                        })));
    }

    private void addTransparencyRows(java.util.List<GboardPatchesSettingsContract.Row> rows,
            GboardPatchesSettingsContract.FeatureHost host, Context context, boolean enabled,
            boolean keys, String mode, int opacity) {
        String title = keys ? keyTransparencyTitle : transparencyTitle;
        String customTitle = keys ? keyOpacityTitle : opacityTitle;
        rows.add(new GboardPatchesSettingsContract.SelectorRow(
                title, keys ? keyTransparencySummary : transparencySummary,
                GboardFrostedGlassSettings.TRANSPARENCY_MODE_CUSTOM.equals(mode)
                        ? transparencyCustom : transparencyTheme,
                enabled, () -> GboardPatchesSettingsContract.showChoiceDialog(host, title,
                        new String[]{transparencyTheme, transparencyCustom},
                        new String[]{GboardFrostedGlassSettings.TRANSPARENCY_MODE_THEME,
                                GboardFrostedGlassSettings.TRANSPARENCY_MODE_CUSTOM},
                        mode, "", () -> { }, value -> {
                            if (keys) GboardFrostedGlassSettings.writeKeyTransparencyMode(context, value);
                            else GboardFrostedGlassSettings.writeTransparencyMode(context, value);
                            GboardPatchesSettingsContract.refresh(host);
                        })));
        if (GboardFrostedGlassSettings.TRANSPARENCY_MODE_CUSTOM.equals(mode)) {
            rows.add(new GboardPatchesSettingsContract.SelectorRow(
                    customTitle, keys ? keyOpacitySummary : opacitySummary, opacity + "%", enabled,
                    () -> GboardPatchesSettingsContract.showTextInputDialog(host, customTitle,
                            opacityHint, Integer.toString(opacity), value -> {
                                try {
                                    int parsed = Integer.parseInt(value.trim());
                                    if (keys) GboardFrostedGlassSettings.writeKeyCustomOpacity(context, parsed);
                                    else GboardFrostedGlassSettings.writeCustomOpacity(context, parsed);
                                    GboardPatchesSettingsContract.refresh(host);
                                } catch (NumberFormatException invalid) {
                                    GboardPatchesSettingsContract.showMessage(host, opacityHint);
                                }
                            })));
        }
    }

    private GboardPatchesSettingsContract.Screen errorScreen() {
        return new GboardPatchesSettingsContract.Screen(
                entryTitle,
                headerBadge,
                entryTitle,
                "",
                Collections.singletonList(new GboardPatchesSettingsContract.StatusBlock(
                        errorTitle,
                        errorSummary,
                        GboardPatchesSettingsContract.StatusTone.WARNING)),
                Collections.emptyList());
    }

    private static void requestRestart(GboardPatchesSettingsContract.FeatureHost host) {
        if (host instanceof GboardPatchesSettingsContract.Host) {
            try {
                ((GboardPatchesSettingsContract.Host) host).requestTargetRestart();
            } catch (Throwable ignored) {
                // The next keyboard lifecycle still picks up the persisted value.
            }
        }
    }
}
