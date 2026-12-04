# MiGlass Test 6

Device Test 5 report: mask 0x0e, glass admitted, root 1280x829, windowBlur=false. Native configuration was accepted but no visible glass across the keyboard.

ROM inspection:
- View.MATERIAL_TYPE_MAP: pass_blur=0x01, glass=0x08.
- ViewRootImplStubImpl.isPassWindowBlurAllowed checks bit 0x01, independently of the glass bit.
- View.setPassWindowBlurEnabled(true) normally registers the view in ViewRootImpl's texture map and updates SurfaceFlinger state.
- No force-enable or global whitelist disable is used.
- Test 6 checks both bits and normal package admission, enables PassBlur before applying the Xiaomi material and restores the previous registration on teardown. It reports the registration, texture visibility, SurfaceFlinger state and texture availability after 180 ms. It preserves the keyboard-local scope and upstream fallback.
- For the target ROM, if the only debug override is the Test 5 Gboard entry, add "pass_blur" to that entry (91 ASCII bytes). Keep unrelated entries unchanged. Reboot to reload the static map. Expected mask 0x0f and pass_blur=true.
- No device render result or CI result is claimed yet. Avoid using this on other ROMs without checking their implementation.
