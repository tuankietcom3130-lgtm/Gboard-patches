# Miuix Glass T1

Experimental branch based on MiGlass T25; T25 stays untouched.

## Source provenance
compose-miuix-ui/miuix commit d15a2e270566cab3c5348e2439f9404f3a00681a, Apache-2.0.
Copied AGSL fragments from miuix-material MaterialAgsl.kt, internal/GlassShaderCore.kt (GLASS_RIM_SHADER), and internal/EdgeStrokeShader.kt (Vertical edge variant). Kotlin interpolation resolved verbatim; Android View adapter and ownership logic are new. Preset rim/edge uniforms come from GlassStyles and GlassEdgeStrokes. License preserved in licenses/miuix-LICENSE.txt.

## Rendering
Ordinary existing BackgroundBlurDrawable is the cross-window backdrop, with the existing draw-failure guard. Reuse validated OEM common panel geometry for Frequently/clipboard when admitted; fallback to keyboard-local ordinary blur. No native setMiGlass, material type, texture registration or framebuffer sampling. Port the Miuix rim and edge shaders as additive View overlays, with a geometry-keyed bounded paint cache, Android 13+ guard and draw-failure fallback. Per-key overlay toggle uses only existing visible keytop/space-bar backgrounds, never creates missing keycaps, changes glyphs or touch targets. The panel and individual key overlays use matching rounded-rect silhouettes (smoothing 0). The native cross-window buffer is not a RuntimeShader input, so the original refraction, multi-layer blend, continuous mask and physically sampled material are not ported. Neutral SrcOver tint approximates PuredThinGlass (existing sliders map to maximum 35% actual alpha). Adaptive theme removed. OEM shared-panel and stock-popup paths require device validation.

## Toolbar
Keep all five preference keys. Start/end and spacing retain existing behavior. Top/bottom now use outer margins on the header's slot in an identified unweighted vertical LinearLayout stack, only if the stack-to-root chain is wrap-content and the body is a separate sibling. No vertical icon padding. Verify that the keyboard height grows by the requested sum and header/body heights do not shrink, otherwise restore stock. Unsupported layouts report the class chain in toolbarOuter. This conservative admission is not verified on the user's SoftKeyboardView hierarchy yet.

## Verification
Workflow checks the actual extension dex for new shader and toolbar markers and absence of old native material calls. CI does not validate AGSL compilation on device, visual output or OEM layout geometry. No APK or firmware modifications outside the patch bundle.
