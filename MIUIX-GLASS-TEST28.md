# Miuix Glass T28 — correct compositing order

T27 device screenshot showed a square shadow patch and a solid trailing toolbar disk, while the shell rim was too flat. Preserve all three upstream AGSL programs unchanged.

- Draw fused GlassEdge on the measured backing's parent overlay when fully contained, using source Middle and CommonMediumRegular light/dark presets. The source's rim supplies additive edge lighting, not backdrop refraction.
- Draw original GlassShadow beneath key/button content on the already verified shared backing (first child); skip on a non-isolated backend. Remove rectangular key/toolbar shadow-band clips. Exclude known key interiors. No overlay over glyphs.
- Identify only a measured independent circular background/foreground of the trailing button in the verified header, including gradient/shape/layer/state wrappers. Remove stock circle alpha and retain its shader edge over the shared background. Never change a bitmap/vector glyph, ripple mask or hitbox. On unsupported drawable report candidate class/id/tag (no text), leave stock.
- Retain previous blur/navigation/clipboard and toolbar settings. No adaptive MiGlass. No continuous SDF mismatch or fabricated refraction. Full iOS-like optical refraction still needs the real backdrop texture. On-device visual verification remains necessary.
