# Miuix upstream provenance

Source: https://github.com/compose-miuix-ui/miuix/tree/d15a2e270566cab3c5348e2439f9404f3a00681a

Copyright 2026, compose-miuix-ui contributors. Apache-2.0; see LICENSE.

GboardMiuixGlassShaderSource.java contains the assembled, unmodified AGSL of the Vertical variant of the fused GlassEdge shader, with interpolation resolved from:
- miuix-material/.../agsl/MaterialAgsl.kt (SilhouetteSdf and RimLighting)
- miuix-material/.../internal/EdgeStrokeShader.kt (normal and Vertical light)
- miuix-material/.../internal/GlassShaderCore.kt (fused edge pass)

The Android View adapter uses the upstream GlassEdgeStrokes Big/Small light/dark presets and GlassDefaults.style light/dark rim parameters. It uses smoothing=0 so the shader matches the existing circular Gboard corner clip. It is an adaptation, not upstream's full Compose backdrop pipeline.

T27 additionally assembles the original standalone Vertical EdgeStroke and GlassShadow AGSL from the same revision. Flat/fallback mode follows GlassPanel / GlassIconButton; no fused rim without the refraction pass. The View adapter uses Float/Regular shadows and clips to the known key/button bands.

T28 reuses the unmodified fused GlassEdge on the panel (MiddleLight/Dark) and standalone Small stroke on key/button surfaces. Shadows use the original GlassShadow falloff on the isolated backing beneath content. No change to any AGSL source.

T29 adds a CPU translation of MaterialAgsl.SilhouetteSdf solely for numerically tracing the Android clip outline. Original AGSL programs are unchanged; the View contour adapter is new and approximate to subpixel precision. Bold and Regular rim presets use the exact upstream style parameters; adjustable shadow alpha is a user multiplier of the source's 0.05.

T30 retains all upstream AGSL. Restores the default T28 Regular shell and circular clip; state-drawable circle handling is Gboard-specific interop.
