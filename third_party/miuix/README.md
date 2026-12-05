# Miuix upstream provenance

Source: https://github.com/compose-miuix-ui/miuix/tree/d15a2e270566cab3c5348e2439f9404f3a00681a

Copyright 2026, compose-miuix-ui contributors. Apache-2.0; see LICENSE.

GboardMiuixGlassShaderSource.java contains the assembled, unmodified AGSL of the Vertical variant of the fused GlassEdge shader, with interpolation resolved from:
- miuix-material/.../agsl/MaterialAgsl.kt (SilhouetteSdf and RimLighting)
- miuix-material/.../internal/EdgeStrokeShader.kt (normal and Vertical light)
- miuix-material/.../internal/GlassShaderCore.kt (fused edge pass)

The Android View adapter uses the upstream GlassEdgeStrokes Big/Small light/dark presets and GlassDefaults.style light/dark rim parameters. It uses smoothing=0 so the shader matches the existing circular Gboard corner clip. It is an adaptation, not upstream's full Compose backdrop pipeline.
