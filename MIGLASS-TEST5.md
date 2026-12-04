# MiGlass Test 5

Device report confirmed Test 4: mask 0x16, cross-window blur true, attached token true, full-size decor (bounded=false).

Test 5 admits a bounded semantic keyboard root even when the decor spans the display. Only bounded windows get Window background blur; fullscreen decor uses the Xiaomi local RenderNode material without Window-wide blur. The native shader and existing lifecycle and fallback remain unchanged. A package-specific ROM material override may be necessary; CI does not modify the ROM or its properties. The Test 5 diagnostics report local dimensions and whether Window blur was used. Native acceptance does not guarantee compositor rendering. No physical device validation yet.
