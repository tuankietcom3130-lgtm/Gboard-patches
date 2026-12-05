/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

/**
 * Tone mapping executed entirely by Xiaomi's existing glass shader.
 * ABI verified on Android 37 libhwui BuildID 2e1908f20556f1a1a7fd33bb17dc5bc3:
 * RenderNode JNI 0x9c2830 copies 42 floats; sync 0xa7f800 copies them into 0x410.
 * MiGlass::onMakeBackground 0xa92b30 and applyGlassColorProcess 0xa9d290
 * establish control points 0..3, curve amount 4, saturation 5, brightness 6,
 * darker 7 and darker range 8..9. No framebuffer access or sampling listener.
 */
final class GboardMiGlassAdaptive {
    private GboardMiGlassAdaptive() {}
    static boolean supported(int sdk) { return sdk == 37; }
    static String mode(int sdk, String requested) {
        return supported(sdk) && ("basic".equals(requested)||"advanced".equals(requested))
                ? requested : "off";
    }
    static int strength(String mode,int userPercent) {
        return "basic".equals(mode)?65:"advanced".equals(mode)
                ? Math.max(0,Math.min(100,userPercent)):0;
    }
    static float[] profile(float[] stock, boolean darkPalette, String mode, int strength) {
        float[] values=stock.clone();
        if(values.length!=42||"off".equals(mode)||strength<=0)return values;
        float k=Math.max(0,Math.min(100,strength))/100f;
        // T24 used ascending cubic control points, so white backdrops
        // stayed very bright. Reverse the tone response in the existing
        // glyph palette: dark backdrop -> lighter glass, bright -> darker.
        // This is a bounded tone map, not a host-theme detector or a glyph swap.
        if(darkPalette) {
            values[0]=.36f; values[1]=.28f; values[2]=.16f; values[3]=.07f;
        } else {
            values[0]=.92f; values[1]=.77f; values[2]=.62f; values[3]=.47f;
        }
        // Basic (65) yields a strong inverse response; Advanced may blend
        // more of the native backdrop back in. Zero returns the stock preset.
        values[4]=Math.min(1f,.72f+.28f*k);
        values[5]=1.05f; values[6]=0f;
        // The OEM darker stage runs BEFORE the cubic. Disable it here so it
        // does not map bright source pixels into the shadow-lifting part.
        values[7]=0f; values[8]=.30f; values[9]=.85f;
        return values;
    }
}
