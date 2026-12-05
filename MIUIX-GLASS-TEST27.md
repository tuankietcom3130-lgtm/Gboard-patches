# Miuix Glass Test 27

- Drop the adaptive MiGlass preference rows, accessors, native inverse tone map and its source. Existing saved adaptive keys are ignored. Native backing still provides window blur via the previously verified stock profile; the upstream Compose backdrop is not accessible across app windows.
- Use upstream standalone EdgeStroke, matching Miuix glassPanel/GlassIconButton flat or fallback mode instead of the T26 fused rim without refraction. Original shader and Big/Small presets.
- Add upstream GLASS_SHADOW_SHADER (Float for keys, Regular for toolbar), in a root overlay restricted to the admitted key/button bands, excluding key interiors so glyphs are not darkened. The original shadow extends outside the surface; the View adapter clips to the keyboard and safe gaps. Its source alpha is 0.05, intentionally subtle.
- Accept circular GradientDrawable fills within the verified main header, including an unlabelled trailing circular button, and reuse the key transparency (custom or measured theme alpha) rather than fading the icon. Skip unknown shape; diagnostic trailing=circle/alpha or unresolved. No assumption of an unverified resource ID.
- Circular corner clip remains smoothing=0. Full Miuix refraction and true background blending are not ported; real-device validation is required.
