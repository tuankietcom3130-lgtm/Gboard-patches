# Miuix Glass T30

Restore T28's default Regular fused panel and circular compositor outline independently of keycap smoothing. Bold remains optional and is off by default, with a new preference to reset T29's default-on behavior. Preserve keycap smoothing, shadow strength and upstream AGSL.

For the measured trailing toolbar circle, enumerate state-list children and same-geometry layer/wrapper fills. Suppress the independent fill color instead of relying on the active child's alpha; restore the owned values on replacement or hide. Non-solid recognized circles retain T28 alpha handling. Keep glyphs and ripple masks untouched. Diagnostics include selected/activated state and state-fills count.

This addresses verified differences in the source and state-drawable handling. A disk baked into artwork or a custom drawable with unrecognized geometry remains stock. Visual behavior on the actual Gboard version still needs testing. The Miuix shader source and native blur profile are unchanged.
