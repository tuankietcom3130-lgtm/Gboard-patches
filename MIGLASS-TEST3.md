# Gboard MiGlass Test 3

Experimental fork of Jason Wu's Gboard-patches at cd1053467aca7fa97c817da93df33a949dd06bf0.
Target: 18.5.4.993608717-release-arm64-v8a. Upstream licensing and attribution remain unchanged.

- Original lifecycle hooks, pre-draw observers, retry, theme opacity, navigation and restore logic remain in place.
- Optional Xiaomi MiGlass backend uses the light/dark popup material presets (42 float words, radii 60/200) from the supplied MIUIFrequentPhrase APK, class LL2/d; and packing method LL2/n;->b.
- MiGlass requires the official package, cross-window blur, bounded window, and Xiaomi material bit 0x08. If unsupported or rejected, the stock upstream Frosted Glass remains available. No framework modifications.
- Default Package Rename options retain com.google.android.inputmethod.latin and the name Gboard.
- Frosted Glass remains OFF by default, as in upstream. Enable it from the patched Gboard settings; try custom transparency at 80% if the theme is opaque.
- Logs: GboardMiGlass3 and GboardPatchesBlur. Native-state readback does not prove compositor output.
- Workflow builds a local .mpp artifact, not a signed APK. If GitHub Packages authentication fails, configure the MORPHE_PACKAGES_TOKEN repository secret with a token authorized to read Morphe packages. Never commit credentials.
- Import the local .mpp into Morphe. Do not use the upstream release metadata to fetch this experimental bundle.
- A modified APK cannot retain a cryptographically valid original Google signature without the original private key. No signature preservation or signing is performed by this build.
- Java mock tests were performed on the standalone Test 3 backend; full Gradle compilation and physical HyperOS testing are not yet verified.
