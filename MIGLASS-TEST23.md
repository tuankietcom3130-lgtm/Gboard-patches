# T23 — adjustable toolbar and permission-gated adaptive glass

- Start/end/top padding: 4dp each by default, 0–24dp; icon spacing: 0dp by default, 0–8dp. Offset stock padding in the measured header only. Margins apply only to verified horizontal icon rows with spare space. Stock geometry is restored on cleanup.
- Adaptive Off (default), Basic, Advanced. Only register for Android compositor median luma if READ_FRAME_BUFFER is already granted and a valid IME stop layer exists. No permission changes, screen capture fallback, pixel storage or null stop layer. The Android signature stub is compile-only.
- Basic picks the light/dark shader using 0.42/0.58 hysteresis and 200ms debounce. Advanced scales the existing tint using luma while preserving the original keyboard glyph palette. Unavailable sampling falls back to the keyboard theme.
- Keyboard and Frequently retain one common glass panel. Clipboard may reuse the adaptive profile or return to the keyboard palette. Switch popup retains stock rounded paint; no separate blur. Frequently APK unchanged.
- Requires device verification; the build does not prove ROM permissions or toolbar layout support.
