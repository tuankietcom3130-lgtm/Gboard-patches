# Miuix Glass T33 — selected toolbar disk / glyph

Based on T32. Keep the toolbar inset transition fix, all shader source, blur settings, shadow and key geometry.

- Prefer the measured header that contains at least two official `.icon.for-access-point-icon` glyphs; fallback to the already known `keyboard_header_view_holder` resource.
- Identify the trailing glyph by its existing native semantic tag and measured disk bounds, even if it is a sibling of the background rather than its descendant.
- Only with an independently identified glyph, collect coincident circular background/foreground fills at the same measured position, including state-list alternatives. Keep the ripple mask and glyph untouched by fill suppression. Apply a transparent SRC_IN filter to verified independent fills to prevent state tint from repainting the white disk. Restore owned colors/filters on release.
- Reuse the repository's existing SecondToolbarRuntime.extractImageViewTintColor helper for other native non-entry glyphs in the same row. Cache the peer drawable/filter/tint/state. Apply that tint only to the independent trailing glyph, restoring its previous filter on release.
- Diagnostics: trailing, state-fills, circleViews, glyph=peer-tint/official-tag, selected/activated, unresolved candidate image class. Does not log input text or editor data.

This is a Gboard View integration change, not a new Miuix shader. The exact drawable on the physical device has not yet been identified; custom or combined icon/background rendering may still need an exact target binding. Build and visual verification are required.
