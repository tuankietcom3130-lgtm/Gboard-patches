# MiGlass Test 8

Test 7 device report: the background of the whole display was blurred, and lowering the strength to 1 reduced it. A native decor path accepted by the API was not enough to constrain Window blur.

This update removes the Test 7 decor clip and all Window-level blur calls from the MiGlass backend. It uses the measured keyboard View's own setMiBackgroundBlurRadius and setMiGlassBlurRadius APIs, with the same 42-float material preset. The two glass radii are scaled together (60/200 at maximum strength). Their previous values are released/reset as in the native session; the ordinary local blur radius is restored. PassBlur and its normal package admission are unchanged. The upstream drawable fallback remains local; decor/Window fallback is blocked for unbounded or mismatched keyboard windows. The existing navigation option is preserved. Native state acceptance is not proof of correct compositor sampling, so actual glass appearance still requires a device test. No property or framework changes required. If any whole-screen blur persists, turn off live blur and report.

Expected diagnostic: windowBlur=false, glassRadii=<small>/<large>, passBlur=true.
