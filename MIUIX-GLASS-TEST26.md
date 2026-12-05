# Miuix Glass Test 26

Source revision: compose-miuix-ui/miuix@d15a2e270566cab3c5348e2439f9404f3a00681a.
Use the exact fused Vertical GlassEdge AGSL, assembled from upstream Kotlin shader fragments. Presets and uniform math are from GlassEdgeStrokes.Big/Small and GlassDefaults.style. Circular shape matches existing Gboard corner clip (smoothing=0). The Android View integration is new; no custom gradient edge code.

Two independent strengths, 0–100, default 100. The shell is admitted only on the isolated rounded native backing shared with Frequently and clipboard. Keycaps and tagged toolbar button fills use known existing geometry and small presets; transparent/unknown key fills are skipped. Android 13+ and a hardware-accelerated canvas are required. No extra blur material, screen capture or permissions. T25 underlying native blur, adaptive tone and toolbar preferences remain.

This is the upstream edge/rim shader port, NOT full Miuix backdrop refraction. The latter needs a child texture of the underlying content; Gboard cannot access arbitrary app windows through Compose layerBackdrop. No outer shadow beyond the IME clip. The AGSL compile and visibility must still be verified on device. See third_party/miuix for license and provenance.
