package dev.jason.gboardpatches.extension.frostedglass;

import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.util.Log;
import android.util.DisplayMetrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.IdentityHashMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.lsposed.hiddenapibypass.HiddenApiBypass;
import androidx.annotation.RequiresApi;

import dev.jason.gboardpatches.extension.flagsettings.GboardFlagRuntimeContext;
import dev.jason.gboardpatches.extension.roundedkeyboard.GboardRoundedKeyboardRuntime;

/** Android public-API runtime for a bounded IME background blur. */
@RequiresApi(Build.VERSION_CODES.S)
public final class GboardFrostedGlassRuntime {
    private static final String TAG = "GboardPatchesBlur";
    private static final String KEYBOARD_ROOT_TAG = ".keyboard-base-area.keyboard-outline";
    // Floating mode uses the same semantic root without the docked outline suffix.
    private static final String FLOATING_KEYBOARD_ROOT_TAG = ".keyboard-base-area";
    // A decor layout callback fires for every layout pass (e.g. each candidate update),
    // not only for geometry changes. Settings are refreshed on show/configure and at most
    // this often from layout, so a change made while the keyboard stays open still lands.
    private static final long SETTINGS_REFRESH_MS = 2000L;
    private static final long FIRST_FALLBACK_MS = 48L;
    private static final long SECOND_FALLBACK_MS = 144L;
    // Since Android 11 the IME gets onWindowHidden when its hide animation starts, so the
    // window keeps drawing while it slides out. Keep the glass until that animation ends.
    private static final long HIDE_RESTORE_MS = 500L;
    // OEM popup windows can show or dismiss without laying out the IME itself.
    // Shorter detection interval while docked IME is visible. No redraw on an
    // unchanged, closed popup; retain the existing hide/disable cancellation.
    private static final long OEM_POPUP_CHECK_MS = 48L;
    private static final int TARGET_SURFACE = 1;
    private static final int TARGET_KEY = 2;
    private static final int TARGET_ACTION_KEY = 4;
    // Gboard paints its own strip in InputView from this SDK; below it the strip is the
    // system-drawn Window navigation color (ewx.ak and rra.f share this gate).
    private static final int STOCK_STRIP_SDK = 36;
    private static final int OPAQUE = 255;
    private static final Map<Window, State> STATES = new WeakHashMap<>();
    private static final Map<Window, Boolean> CONFIGURED_EXCLUSIONS = new WeakHashMap<>();
    private static final AtomicBoolean HIDDEN_API_READY = new AtomicBoolean();
    private static volatile WeakReference<InputMethodService> activeService =
            new WeakReference<>(null);
    // A failed draw ends that keyboard session. Only a backend that keeps failing is abandoned
    // for the rest of this process, so one transient failure cannot end the glass for good.
    private static final int MAX_BLUR_DRAW_FAILURES = 3;
    private static final AtomicInteger BLUR_DRAW_FAILURES = new AtomicInteger();

    private GboardFrostedGlassRuntime() {
    }

    public static void onConfigureWindow(Object receiver, boolean fullscreen,
            boolean candidatesOnly) {
        try {
            if (!(receiver instanceof InputMethodService service)) {
                return;
            }
            activeService = new WeakReference<>(service);
            if (!isUserUnlocked(service)) {
                return;
            }
            Window window = windowOf(service);
            if (window == null) {
                return;
            }
            synchronized (STATES) {
                CONFIGURED_EXCLUSIONS.put(window, fullscreen || candidatesOnly);
            }
            if ((!GboardFrostedGlassSettingsRuntime.isEnabled()
                    && !GboardFrostedGlassSettingsRuntime.isMatchBottomColorEnabled())
                    || fullscreen || candidatesOnly) {
                disable(window);
                return;
            }
            ensureHiddenApiAccess();
            if (GboardFrostedGlassSettingsRuntime.isEnabled() && canUseBackgroundBlur(service)) scheduleApply(window, service);
            else prepareBeforeDraw(window, service);
        } catch (Throwable ignored) {
            // Lifecycle entry points must fail closed and never crash the IME.
        }
    }

    public static void afterConfigureWindow(Window window, boolean fullscreen,
            boolean candidatesOnly) {
        try {
            if (window == null) {
                return;
            }
            InputMethodService service = activeService.get();
            Context context = service != null ? service : contextOf(window);
            if (!isUserUnlocked(context)) {
                return;
            }
            synchronized (STATES) {
                CONFIGURED_EXCLUSIONS.put(window, fullscreen || candidatesOnly);
            }
            GboardMiGlassStatus.report(context, "IME configured; awaiting render");
            if ((!GboardFrostedGlassSettingsRuntime.isEnabled()
                    && !GboardFrostedGlassSettingsRuntime.isMatchBottomColorEnabled())
                    || fullscreen || candidatesOnly || context == null) {
                GboardMiGlassStatus.report(context, "IME configured: Frosted Glass disabled or excluded");
                disable(window);
                return;
            }
            ensureHiddenApiAccess();
            if (GboardFrostedGlassSettingsRuntime.isEnabled() && canUseBackgroundBlur(context)) scheduleApply(window, context);
            else prepareBeforeDraw(window, context);
        } catch (Throwable ignored) {
            // Lifecycle entry points must fail closed and never crash the IME.
        }
    }

    public static void onWindowShown(Object receiver) {
        try {
            if (!(receiver instanceof InputMethodService service)) {
                return;
            }
            activeService = new WeakReference<>(service);
            if (!isUserUnlocked(service)) {
                return;
            }
            Window window = windowOf(service);
            if (window == null) {
                return;
            }
            GboardMiGlassStatus.report(service, "IME shown; awaiting render");
            if ((!GboardFrostedGlassSettingsRuntime.isEnabled()
                    && !GboardFrostedGlassSettingsRuntime.isMatchBottomColorEnabled())
                    || isSurfaceExcluded(window, service)) {
                GboardMiGlassStatus.report(service, "IME shown: Frosted Glass disabled or fullscreen/candidates-only");
                disable(window);
                return;
            }
            ensureHiddenApiAccess();
            if (GboardFrostedGlassSettingsRuntime.isEnabled() && canUseBackgroundBlur(service)) scheduleApply(window, service);
            else prepareBeforeDraw(window, service);
        } catch (Throwable ignored) {
            // Lifecycle entry points must fail closed and never crash the IME.
        }
    }

    public static void onWindowHidden(Object receiver) {
        try {
            if (!(receiver instanceof InputMethodService service)) {
                activeService = new WeakReference<>(null);
                return;
            }
            if (!isUserUnlocked(service)) {
                activeService = new WeakReference<>(null);
                return;
            }
            Window window = windowOf(service);
            if (window != null) {
                hideAfterAnimation(window);
            }
            activeService = new WeakReference<>(null);
        } catch (Throwable ignored) {
            activeService = new WeakReference<>(null);
        }
    }

    /**
     * Stops all per-frame work at once, but restores the stock theme only after the hide
     * animation; restoring now would flash the opaque theme while the keyboard slides out.
     */
    private static void hideAfterAnimation(Window window) {
        State state;
        synchronized (STATES) {
            state = STATES.get(window);
        }
        View decor = window.getDecorView();
        long delay = hideRestoreDelayMs();
        if (state == null || decor == null || delay <= 0L) {
            disable(window);
            return;
        }
        ++state.layoutGeneration;
        state.hiding = true;
        if (state.blurCommitRedraw != null) {
            state.blurCommitPending = true;
        }
        cleanupStep(() -> cancelBlurCommitRedraw(state));
        cleanupStep(() -> cancelFallback(state));
        cleanupStep(() -> detachObservers(state));
        cancelHideRestore(state);
        Runnable restore = () -> cleanupStep(() -> {
            state.hideRestore = null;
            if (state.hiding && isCurrent(window, state)) disable(window);
        });
        state.hideRestore = restore;
        state.hideRestoreHost = decor;
        decor.postDelayed(restore, delay);
    }

    private static long hideRestoreDelayMs() {
        float scale = 1f;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                scale = android.animation.ValueAnimator.getDurationScale();
            }
        } catch (Throwable ignored) {
            // Use the unscaled duration.
        }
        return scale <= 0f ? 0L : Math.round(HIDE_RESTORE_MS * scale);
    }

    private static void cancelHideRestore(State state) {
        if (state.hideRestore != null && state.hideRestoreHost != null) {
            state.hideRestoreHost.removeCallbacks(state.hideRestore);
        }
        state.hideRestore = null;
    }

    /** A show during the hide animation keeps the existing glass; no restore/reapply flash. */
    private static void resumeFromHide(State state) {
        if (!state.hiding) return;
        cancelHideRestore(state);
        state.hiding = false;
        state.structureDirty = true;
    }

    private static void detachObservers(State state) {
        cancelOemPopupWatch(state);
        if (state.preDrawTree != null && state.preDrawTree.isAlive())
            state.preDrawTree.removeOnPreDrawListener(state.preDrawObserver);
        if (state.observedDecor != null && state.preDrawObserver != null) {
            ViewTreeObserver currentTree = state.observedDecor.getViewTreeObserver();
            if (currentTree.isAlive()) currentTree.removeOnPreDrawListener(state.preDrawObserver);
        }
        if (state.decorLayoutObserverInstalled && state.observedDecor != null)
            state.observedDecor.removeOnLayoutChangeListener(state.decorLayoutObserver);
        state.preDrawTree = null;
        state.preDrawObserver = null;
        state.decorLayoutObserverInstalled = false;
        state.decorLayoutObserver = null;
    }

    static boolean isUserUnlocked(Context context) {
        return GboardFlagRuntimeContext.isUserUnlocked(context);
    }

    private static void reapplyAfterLayout(Window window, Context context,
            State state, long layoutGeneration) {
        if (!isCurrent(window, state) || state.layoutGeneration != layoutGeneration
                || !isUserUnlocked(context)) {
            return;
        }
        try {
            verifyAndApply(window, context, state);
        } catch (Throwable ignored) {
            // Delayed theme reapplication must remain fail closed.
        }
    }

    /** One coalesced fallback per state, only while the keyboard is not prepared yet. */
    private static void scheduleFallback(View host, Window window, Context context,
            State state, long generation) {
        cancelFallback(state);
        Runnable second = () -> cleanupStep(() -> {
            state.fallback = null;
            if (!state.ready) reapplyAfterLayout(window, context, state, generation);
        });
        Runnable first = () -> cleanupStep(() -> {
            state.fallback = null;
            if (state.ready) return;
            reapplyAfterLayout(window, context, state, generation);
            if (!state.ready && isCurrent(window, state) && state.layoutGeneration == generation) {
                state.fallback = second;
                host.postDelayed(second, SECOND_FALLBACK_MS - FIRST_FALLBACK_MS);
            }
        });
        state.fallback = first;
        state.fallbackHost = host;
        host.postDelayed(first, FIRST_FALLBACK_MS);
    }

    private static void cancelFallback(State state) {
        if (state.fallback != null && state.fallbackHost != null) {
            state.fallbackHost.removeCallbacks(state.fallback);
        }
        state.fallback = null;
    }

    /**
     * A BackgroundBlurDrawable created during dispatchOnPreDraw registers the framework's
     * blur pre-draw listener into a copy-on-write list after the current snapshot has started,
     * and its first RenderNode position arrives after that draw. Schedule one next-frame redraw
     * so the framework listener runs and commits the blur region even if the keyboard stays idle.
     */
    private static void scheduleBlurCommitRedraw(Window window, View decor, State state) {
        cancelBlurCommitRedraw(state);
        if (decor == null || !isCurrent(window, state) || state.hiding) return;
        Runnable[] slot = new Runnable[1];
        Runnable redraw = () -> cleanupStep(() -> {
            if (state.blurCommitRedraw != slot[0]) return;
            state.blurCommitRedraw = null;
            state.blurCommitRedrawHost = null;
            if (!isCurrent(window, state) || state.hiding) return;
            View blurView = state.localBlurView;
            if (blurView != null && blurView.isAttachedToWindow()) {
                blurView.invalidate();
            }
            View navInput = state.navigation.input;
            if (navInput != null && navInput.isAttachedToWindow()) {
                navInput.invalidate();
            }
            if (decor.isAttachedToWindow()) {
                decor.invalidate();
            }
        });
        slot[0] = redraw;
        state.blurCommitRedraw = redraw;
        state.blurCommitRedrawHost = decor;
        try {
            decor.postOnAnimation(redraw);
        } catch (Throwable ignored) {
            state.blurCommitRedraw = null;
            state.blurCommitRedrawHost = null;
        }
    }

    private static void cancelBlurCommitRedraw(State state) {
        Runnable pending = state.blurCommitRedraw;
        View host = state.blurCommitRedrawHost;
        state.blurCommitRedraw = null;
        state.blurCommitRedrawHost = null;
        if (pending != null && host != null) {
            cleanupStep(() -> host.removeCallbacks(pending));
        }
    }

    private static void installDecorLayoutObserver(Window window,
            Context context, View decor, State state) {
        installPreDrawObserver(window, context, decor, state);
        if (state.decorLayoutObserverInstalled) {
            return;
        }
        View.OnLayoutChangeListener listener = (view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            try {
                if (!isCurrent(window, state) || state.hiding || !isUserUnlocked(context)) {
                    return;
                }
                long generation = ++state.layoutGeneration;
                // Any view added or shown is laid out before it can draw, so this is the
                // structure signal. The pre-draw of this same traversal applies the result.
                state.structureDirty = true;
                if (SystemClock.uptimeMillis() - state.settingsLoadedAt >= SETTINGS_REFRESH_MS) {
                    state.settingsLoaded = false;
                }
                // An observer obtained before attach dies when merged; keep pre-draw alive.
                if (state.preDrawTree != view.getViewTreeObserver()) {
                    installPreDrawObserver(window, context, view, state);
                }
                if (!state.ready) scheduleFallback(view, window, context, state, generation);
            } catch (Throwable ignored) {
                // OEM/old-platform observer failures must not escape a layout traversal.
                cleanupStep(() -> disable(window));
            }
        };
        decor.addOnLayoutChangeListener(listener);
        state.observedDecor = decor;
        state.decorLayoutObserverInstalled = true;
        state.decorLayoutObserver = listener;
    }

    private static boolean isSurfaceExcluded(Window window, Context context) {
        synchronized (STATES) {
            return Boolean.TRUE.equals(CONFIGURED_EXCLUSIONS.get(window)) || (context instanceof InputMethodService service && service.isFullscreenMode());
        }
    }

    private static void installPreDrawObserver(Window window, Context context,
            View decor, State state) {
        ViewTreeObserver tree = decor.getViewTreeObserver();
        if (state.preDrawTree == tree) return;
        if (state.preDrawTree != null && state.preDrawTree.isAlive()) {
            state.preDrawTree.removeOnPreDrawListener(state.preDrawObserver);
        }
        // An observer obtained before attach is merged into the attached tree and dies.
        // Remove its transferred listener before registering on that new tree.
        if (state.preDrawObserver != null) tree.removeOnPreDrawListener(state.preDrawObserver);
        ViewTreeObserver.OnPreDrawListener listener = () -> {
            try {
                // The single per-frame unlock query; a locked frame skips without disposing.
                if (isCurrent(window, state) && !state.hiding && isUserUnlocked(context)) {
                    applyUnlocked(window, context, state);
                    if (state.blurCommitPending && isCurrent(window, state) && !state.hiding) {
                        state.blurCommitPending = false;
                        scheduleBlurCommitRedraw(window, decor, state);
                    }
                }
            } catch (Throwable ignored) {
                cleanupStep(() -> disable(window));
            }
            // Only postpone a frame whose toolbar padding actually requested layout.
            // Never wait for the compositor, or suppress repeated frames indefinitely.
            return !state.toolbarInset.deferPendingLayoutFrame();
        };
        tree.addOnPreDrawListener(listener);
        state.preDrawTree = tree;
        state.preDrawObserver = listener;
    }

    private static boolean canUseBackgroundBlur(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context == null) {
            return false;
        }
        try {
            WindowManager manager = context.getSystemService(WindowManager.class);
            return manager != null && manager.isCrossWindowBlurEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void scheduleApply(Window window, Context context) {
        try {
            State state = stateFor(window);
            state.geometryOwned = true;
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.BOTTOM);
            View decor = window.getDecorView();
            if (decor == null) {
                disable(window);
                return;
            }
            constrainKeyboardSurface(decor, state);
            prepareBeforeDraw(window, context);
        } catch (Throwable ignored) {
            disable(window);
        }
    }

    private static void prepareBeforeDraw(Window window, Context context) {
        View decor = window.getDecorView();
        if (decor == null) return;
        State state = stateFor(window);
        resumeFromHide(state);
        state.settingsLoaded = false;
        state.structureDirty = true;
        installDecorLayoutObserver(window, context, decor, state);
        verifyAndApply(window, context, state);
    }

    private static void verifyAndApply(Window window, Context context, State state) {
        if (!isCurrent(window, state)) return;
        if (!isUserUnlocked(context)) {
            disable(window);
            return;
        }
        applyUnlocked(window, context, state);
    }

    /** Caller has just checked {@link #isUserUnlocked}; this avoids a second query per frame. */
    private static void applyUnlocked(Window window, Context context, State state) {
        try {
            if (!isCurrent(window, state) || state.hiding) return;
            if (isSurfaceExcluded(window, context)) {
                disable(window);
                return;
            }
            // A draw callback never reloads CE/remote preferences. Show/configure and a
            // throttled layout refresh invalidate this snapshot; an unavailable setting
            // disables only this session.
            if (!state.settingsLoaded) {
                state.glassEnabled = GboardFrostedGlassSettingsRuntime.isEnabled();
                state.matchBottomColor = GboardFrostedGlassSettingsRuntime.isMatchBottomColorEnabled();
                if (!state.glassEnabled && !state.matchBottomColor) {
                    disable(window);
                    return;
                }
                state.radiusPx = GboardFrostedGlassSettingsRuntime.blurRadiusPx();
                state.customOpacity = GboardFrostedGlassSettingsRuntime.customOpacityPercent();
                state.customKeyOpacity = GboardFrostedGlassSettingsRuntime.customKeyOpacity();
                state.navigationEnabled = GboardFrostedGlassSettingsRuntime.isSeamlessNavBarEnabled();
                // Reuse the exact Rounded Keyboard preferences and TL/TR/BL/BR order.
                state.roundedRadiiDp =
                        GboardRoundedKeyboardRuntime.resolveEffectiveRadiiDp(KEYBOARD_ROOT_TAG);
                state.miGlass.setRoundedRadii(state.roundedRadiiDp);
                state.miGlass.setMiuixStrength(GboardFrostedGlassSettingsRuntime.miuixStrength(false));
                state.miuixKeyStrength = GboardFrostedGlassSettingsRuntime.miuixStrength(true);
                float miuixSmooth=GboardFrostedGlassSettingsRuntime.miuixOpt(false)/100f;
                state.miGlass.setMiuixStyle(0f,GboardFrostedGlassSettingsRuntime.miuixBold()); // T28 panel outline
                state.miuixKeys.setStyle(miuixSmooth,GboardFrostedGlassSettingsRuntime.miuixOpt(true));
                state.lightTint=GboardFrostedGlassSettingsRuntime.contrastTint(false);
                state.darkTint=GboardFrostedGlassSettingsRuntime.contrastTint(true);
                state.miGlass.setContrastTints(state.lightTint,state.darkTint);
                for(int i=0;i<state.toolbarDp.length;i++)state.toolbarDp[i]=GboardFrostedGlassSettingsRuntime.toolbarDp(i);
                state.settingsLoaded = true;
                state.settingsLoadedAt = SystemClock.uptimeMillis();
            }
            state.ready = false;
            ++state.pass;
            int radiusPx = state.radiusPx;
            int customOpacity = state.customOpacity;
            View decor = window.getDecorView();
            if (!state.glassEnabled) {
                if (!state.colorOnly) {
                    clearBlurEffects(window, state);
                    releaseWindowNavigation(window, state);
                    if (state.geometryOwned) {
                        restoreKeyboardLayout(state);
                        window.setLayout(state.originalWidth, state.originalHeight);
                        window.setGravity(state.originalGravity);
                        state.geometryOwned = false;
                    }
                    state.colorOnly = true;
                    state.structureDirty = true;
                }
                View stockRoot = resolveKeyboardRoot(decor, state);
                if (stockRoot != null && stockRoot.isShown()) {
                    ensureTargets(decor, stockRoot, state);
                    Integer color = solidThemeColor(navigationTheme(stockRoot, state), state);
                    if (color == null) color = solidThemeColor(stockRoot.getBackground(), state);
                    if (color == null) color = GboardSeamlessNavBarRuntime.stockThemeColor(window);
                    boolean matched = KEYBOARD_ROOT_TAG.equals(stockRoot.getTag())
                            && state.oemPanel.matchColor(window, stockRoot, color);
                    if (!matched) state.oemPanel.clearColor();
                    GboardMiGlassStatus.report(context, matched
                            ? "MiGlass off; OEM bottom=theme-color:#" + Integer.toHexString(color)
                            : "MiGlass off; OEM bottom=stock (no matching solid docked theme)");
                }
                state.ready = true;
                return;
            }
            if (state.colorOnly) {
                state.oemPanel.clearColor();
                state.colorOnly = false;
                state.structureDirty = true;
            }
            String popup = state.oemPanel.openPopup(window);
            if (!java.util.Objects.equals(popup, state.observedOemPopup)) {
                state.popupSince = SystemClock.uptimeMillis();
                state.clipboardRejected = false;
                state.clipboardPendingSince = state.popupSince;
                state.popupPaint.clear(window);
            }
            state.observedOemPopup = popup;
            scheduleOemPopupWatch(window, decor, state);
            android.widget.PopupWindow popupWindow = state.oemPanel.currentPopup(window, popup);
            View popupTarget = GboardMiGlassOemPopup.target(popupWindow, popup);
            if ("clipboard".equals(popup)) {
                state.miuixKeys.clear();
                state.miGlass.setMiuixKeysStatus("miuixKeys=clipboard");
                if (state.clipboardRejected) { state.ready = true; return; }
                boolean cross = canUseBackgroundBlur(context);
                View inputArea = GboardMiGlassOemPopup.inputArea(popupWindow, window);
                // Preserve exactly one native material in the IME; never blur a popup
                // independently (that would sample Gboard's glyphs).
                View common = null;
                if (state.navigationEnabled && cross && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        && state.localRenderNode == null && state.localBlurDrawable == null
                        && !state.windowBlurApplied) {
                    state.nativePanel.clear(window, state.miGlass);
                    common = state.oemPanel.prepareClipboard(window, state.miGlass, popupTarget, inputArea);
                    if (common != null) {
                        state.miGlass.setScope("nav=OEM-single-panel; " + state.oemPanel.reason);
                        boolean accepted = state.miGlass.applyBacking(window, common, radiusPx,
                                isBoundedKeyboardRoot(window, common), cross,
                                state.lastGlassDark, "shared-keyboard");
                        if (accepted && state.popupPaint.apply(window, popupWindow, popup, popupTarget,
                                true, radiusPx, state.lastGlassDark, "shared-keyboard", cross)) {
                            state.oemPanel.hideStock(state.miGlass);
                            state.clipboardPendingSince = 0;
                            state.ready = true;
                            state.miGlass.setScope("nav=OEM-single-panel; " + state.oemPanel.reason
                                    + "; " + state.popupPaint.reason);
                            GboardMiGlassStatus.report(context, state.miGlass.decision());
                            return;
                        }
                    }
                }
                // Keep stock paint during Xiaomi's post-show alignment and layout. A
                // pending measurement is not a permanent rejection. Retry briefly.
                if (state.clipboardPendingSince == 0)
                    state.clipboardPendingSince = SystemClock.uptimeMillis();
                if (SystemClock.uptimeMillis() - state.clipboardPendingSince < 1500L
                        && state.navigationEnabled && cross) {
                    // Keep the same backing material registered during relayout.
                    // Restore the stock popup fill until exact bounds are validated.
                    state.popupPaint.clear(window);
                    state.ready = true;
                    GboardMiGlassStatus.report(context, "popup=clipboard-pending; "
                            + state.oemPanel.reason + "; " + state.popupPaint.reason);
                    return;
                }
                String why = state.oemPanel.reason + "; " + state.popupPaint.reason
                        + "; native=" + state.miGlass.decision();
                state.clipboardRejected = true;
                suspendGlass(window, context, state, "OEM clipboard could not share bounded panel");
                GboardMiGlassStatus.report(context, "popup=clipboard-stock; " + why);
                return;
            }
            if (popup == null) state.popupPaint.clear(window);
            // Xiaomi clipboard can hide inputArea without hiding the IME Window.
            // Never leave a backing material spanning a now-hidden keyboard.
            View root = resolveKeyboardRoot(decor, state);
            if (root == null || !root.isAttachedToWindow() || !root.isShown()) {
                suspendGlass(window, context, state, "keyboard root not visible");
                return;
            }
            if (state.suspendedReason != null) {
                state.suspendedReason = null;
                state.structureDirty = true;
            }
            // Only the visible keyboard header gets insets, never the common panel.
            // The same root stays full width, preserving T14/T18 geometry.
            try {
                state.miGlass.setToolbarStatus(state.toolbarInset.apply(root, state.roundedRadiiDp,state.toolbarDp));
            } catch (Throwable failure) {
                cleanupStep(() -> state.toolbarInset.clear());
                state.miGlass.setToolbarStatus("toolbarInset=stock; " + GboardMiGlassStatus.reason(failure));
            }
            if (state.windowBackgroundChanged && state.windowBlurRoot == root) {
                GboardFrostedGlassShape shape = GboardFrostedGlassShape.resolve(root, root.getBackground());
                if (canUseBackgroundBlur(context) && isBoundedSurface(window)
                        && canUseWindowShape(window, root, shape, state.location)) {
                    applyWindowBlur(window, root, shape, radiusPx, customOpacity, state);
                    reconcileWindowStrip(window, root, customOpacity, state);
                    state.ready = true;
                    return;
                }
                window.setBackgroundBlurRadius(0);
                state.windowBlurApplied = false;
                window.setBackgroundDrawable(state.originalWindowBackground);
                state.windowBackgroundChanged = false;
            }
            // Prefer the keyboard-local compositor surface even for bounded windows: a
            // Window outline cannot express asymmetric corners or exclude the nav area.
            if (applyMiuiLocalBlur(window, decor, root, radiusPx, customOpacity, state)) {
                scheduleOemPopupWatch(window, decor, state);
                state.ready = true;
                if (state.miGlass.isActive()) {
                    state.lastGlassDark = state.miGlass.isDark();
                    if ("switch".equals(popup)) {
                        state.popupPaint.apply(window, popupWindow, popup, popupTarget, false,
                                radiusPx, state.lastGlassDark, "keyboard-theme", canUseBackgroundBlur(context));
                        GboardMiGlassStatus.report(context, state.miGlass.decision() + "; " + state.popupPaint.reason);
                    }
                } else state.popupPaint.clear(window);
                return;
            }
            GboardFrostedGlassShape shape = GboardFrostedGlassShape.resolve(root, root.getBackground());
            if (!canUseBackgroundBlur(context)
                    || state.localBlurDrawable != null || state.localRenderNode != null
                    || !isBoundedSurface(window) || !canUseWindowShape(window, root, shape, state.location)) {
                disable(window);
                return;
            }
            applyWindowBlur(window, root, shape, radiusPx, customOpacity, state);
            reconcileWindowStrip(window, root, customOpacity, state);
            state.ready = true;
        } catch (Throwable ignored) {
            disable(window);
        }
    }

    /** Restore only owned painting, preserving observers so keyboard glass resumes on close. */
    private static void suspendGlass(Window window, Context context, State state, String reason) {
        if (!reason.equals(state.suspendedReason) || state.applied || state.miGlass.isActive()
                || state.oemPanel.pending() || state.nativePanel.surface != null) {
            state.blurCommitPending = false;
            cancelBlurCommitRedraw(state);
            clearBlurEffects(window, state);
            releaseWindowNavigation(window, state);
            state.rootCache = null;
            state.structureDirty = true;
            state.suspendedReason = reason;
            GboardMiGlassStatus.report(context, "MiGlass temporarily suspended: " + reason
                    + "; stock paint restored; windowBlur=false");
        }
        // The normal pre-draw and popup watcher remain live; no fallback storm.
        state.ready = true;
    }

    private static void scheduleOemPopupWatch(Window window, View decor, State state) {
        if (state.oemPopupWatch != null || !state.oemPanel.canObservePopups()
                || state.hiding || decor == null || !decor.isAttachedToWindow()) return;
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (state.oemPopupWatch != this) return;
                if (!isCurrent(window, state) || state.hiding || !decor.isAttachedToWindow()) {
                    state.oemPopupWatch = null;
                    state.oemPopupWatchHost = null;
                    return;
                }
                String popup = state.oemPanel.openPopup(window);
                if (popup != null || !java.util.Objects.equals(popup, state.observedOemPopup))
                    decor.postInvalidateOnAnimation();
                decor.postDelayed(this, OEM_POPUP_CHECK_MS);
            }
        };
        state.oemPopupWatchHost = decor;
        state.oemPopupWatch = tick;
        decor.postDelayed(tick, OEM_POPUP_CHECK_MS);
    }

    private static void cancelOemPopupWatch(State state) {
        Runnable tick = state.oemPopupWatch;
        View decor = state.oemPopupWatchHost;
        state.oemPopupWatch = null;
        state.oemPopupWatchHost = null;
        if (tick != null && decor != null) cleanupStep(() -> decor.removeCallbacks(tick));
    }

    private static void applyWindowBlur(Window window, View root, GboardFrostedGlassShape shape,
            int radiusPx, int customOpacity, State state) {
        if (!state.windowBackgroundChanged) {
            state.originalWindowBackground = window.getDecorView().getBackground();
        }
        applyThemeOpacity(window.getDecorView(), root, customOpacity, state);
        if (!state.windowBackgroundChanged || !shape.sameGeometry(state.windowShape)) {
            window.setBackgroundDrawable(transparentBackground(shape));
        }
        if (!state.windowBackgroundChanged || state.windowRadiusPx != radiusPx) {
            window.setBackgroundBlurRadius(radiusPx);
        }
        state.windowBackgroundChanged = true;
        state.windowBlurApplied = true;
        state.windowBlurRoot = root;
        state.windowShape = shape;
        state.windowRadiusPx = radiusPx;
        state.applied = true;
    }

    static boolean isBoundedSurface(int surfaceHeight, int displayHeight) {
        return surfaceHeight > 0 && displayHeight > 0
                && surfaceHeight < Math.round(displayHeight * 0.80f);
    }

    private static boolean isBoundedKeyboardRoot(Window window, View root) {
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) return false;
        DisplayMetrics metrics = new DisplayMetrics();
        try {
            window.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        } catch (Throwable ignored) {
            metrics.heightPixels = window.getDecorView().getHeight();
        }
        return isBoundedSurface(root.getHeight(), metrics.heightPixels);
    }

    private static boolean isBoundedSurface(Window window) {
        View decor = window.getDecorView();
        if (decor == null || decor.getHeight() <= 0) {
            return false;
        }
        DisplayMetrics metrics = new DisplayMetrics();
        try {
            window.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        } catch (Throwable ignored) {
            metrics.heightPixels = decor.getRootView().getHeight();
        }
        return isBoundedSurface(decor.getHeight(), metrics.heightPixels);
    }

    private static State stateFor(Window window) {
        synchronized (STATES) {
            State state = STATES.get(window);
            if (state == null) {
                state = new State(window);
                STATES.put(window, state);
            }
            return state;
        }
    }

    /** Host-test entry: resolves the root itself, then runs one normal apply pass. */
    private static boolean applyMiuiLocalBlur(Window window, View decor, int radiusPx,
            int customOpacity, State state) {
        ++state.pass;
        return applyMiuiLocalBlur(window, decor, resolveKeyboardRoot(decor, state),
                radiusPx, customOpacity, state);
    }

    private static boolean applyMiuiLocalBlur(Window window, View decor, View root, int radiusPx,
            int customOpacity, State state) {
        boolean applied = applyKeyboardLocalBlur(window, decor, root, radiusPx, customOpacity, state);
        if (applied && state.miGlass.isActive()) {
            updateNativeNavigation(window, root, radiusPx, state);
            return true;
        }
        state.oemPanel.clear(window, state.miGlass);
        state.nativePanel.clear(window, state.miGlass);
        if (state.navigation.nativeOwned) state.navigation.clear();
        boolean navigationApplied = false;
        if (applied && state.navigationEnabled) {
            Drawable theme = state.localBlurDrawable != null
                    ? state.localOriginalBackground : root == null ? null : root.getBackground();
            resolveNavigation(root, theme, state);
            if (state.navigation.blurFailureListener == null) {
                state.navigation.blurFailureListener = blurFailureListener(window, state);
            }
            Object previousNavBlur = state.navigation.blur;
            navigationApplied = state.navigation.update(root, state.navInput, state.navTint, radiusPx);
            if (navigationApplied && state.navigation.blur != null
                    && state.navigation.blur != previousNavBlur) {
                state.blurCommitPending = true;
            }
            if (!navigationApplied && state.navInput != null && NavigationSurface.supportsTint(state.navTint)
                    && !"strip backdrop unavailable".equals(state.navReason)) {
                state.navReason = "strip backdrop unavailable";
                Log.i(TAG, "navigation kept stock: " + state.navReason);
            }
        } else {
            state.navigation.clear();
            if (applied && !"disabled by setting".equals(state.navReason)) {
                state.navReason = "disabled by setting";
                Log.i(TAG, "navigation kept stock: disabled by setting");
            }
        }
        // Only join contours after the navigation backdrop actually exists. Reconfigure
        // on ownership transitions, including clone/backend failure after an earlier join.
        if (state.navigationJoined != navigationApplied) {
            state.navigationJoined = navigationApplied;
            if (applied) {
                applied = applyKeyboardLocalBlur(window, decor, root, radiusPx, customOpacity, state);
                if (!applied) {
                    state.navigationJoined = navigationApplied = false;
                    state.navigation.clear();
                }
            }
        }
        if (state.settingsLoaded) {
            boolean wantGlass = applied && navigationApplied && root != null
                    && KEYBOARD_ROOT_TAG.equals(root.getTag());
            // Window navigation styling is owned per transition. Gboard's own nav-color
            // refresh is re-styled by the rra.f hook; layouts (configuration/inset changes)
            // re-assert it here. A stable frame performs no Window reads or writes.
            if (wantGlass) {
                if (!Boolean.TRUE.equals(state.seamlessGlass) || state.seamlessWindowAlpha >= 0
                        || state.structurePass == state.pass) {
                    state.seamlessWindowAlpha = -1;
                    if (!GboardSeamlessNavBarRuntime.onFrostedSurfaceApplied(window)) {
                        // Keep the panel blur, but do not retry an unsupported Window every draw.
                        // A later show/configure/layout refresh may admit navigation again.
                        state.navigationEnabled = state.navigationJoined = false;
                        state.navigation.clear();
                        state.seamlessGlass = Boolean.FALSE;
                        GboardSeamlessNavBarRuntime.restore(window);
                        return applyKeyboardLocalBlur(window, decor, root, radiusPx, customOpacity, state);
                    }
                    state.seamlessGlass = Boolean.TRUE;
                }
            } else if (applied) {
                reconcileWindowStrip(window, root, customOpacity, state);
            } else {
                releaseWindowNavigation(window, state);
            }
        }
        return applied;
    }

    /**
     * Below {@link #STOCK_STRIP_SDK} a docked keyboard usually has no InputView padding to take
     * over, so the opaque strip is the Window color. Follow the panel's alpha there; a system-drawn
     * strip keeps its color but has no local blur. A stable frame performs no Window writes.
     */
    private static void reconcileWindowStrip(Window window, View root, int customOpacity, State state) {
        int alpha = state.navigationEnabled ? windowStripAlpha(root, customOpacity, state) : -1;
        if (alpha < 0) {
            releaseWindowNavigation(window, state);
            return;
        }
        if (Boolean.TRUE.equals(state.seamlessGlass) && state.seamlessWindowAlpha == alpha
                && state.structurePass != state.pass) {
            return;
        }
        if (GboardSeamlessNavBarRuntime.onWindowStripApplied(window, alpha)) {
            state.seamlessGlass = Boolean.TRUE;
            state.seamlessWindowAlpha = alpha;
            return;
        }
        // Keep the panel, but do not retry an unsupported Window on every draw.
        state.navigationEnabled = false;
        releaseWindowNavigation(window, state);
    }

    private static void releaseWindowNavigation(Window window, State state) {
        state.seamlessWindowAlpha = -1;
        if (Boolean.FALSE.equals(state.seamlessGlass)) return;
        GboardSeamlessNavBarRuntime.restore(window);
        state.seamlessGlass = Boolean.FALSE;
    }

    /** The alpha the Window strip should take, or -1 when stock should keep it. */
    private static int windowStripAlpha(View root, int customOpacity, State state) {
        if (!NavigationSurface.usesWindowStrip(root)) return -1;
        Drawable theme = state.localBlurDrawable != null
                ? state.localOriginalBackground : root.getBackground();
        int alpha = customOpacity >= 0 ? customOpacity
                : effectiveAlpha(navigationTint(root, theme, state));
        return alpha >= 0 && alpha < OPAQUE ? alpha : -1;
    }

    private static int effectiveAlpha(Drawable drawable) {
        if (drawable == null) return -1;
        int alpha = drawable.getAlpha();
        if (drawable instanceof GradientDrawable gradient && gradient.getColor() != null) {
            int color = gradient.getColor().getColorForState(gradient.getState(),
                    gradient.getColor().getDefaultColor());
            return Math.round(alpha * Color.alpha(color) / (float) OPAQUE);
        }
        return alpha;
    }

    /** Holds the Window weakly: a State is the value of a WeakHashMap keyed by it. */
    private static Consumer<Throwable> blurFailureListener(Window window, State state) {
        WeakReference<Window> reference = new WeakReference<>(window);
        return failure -> {
            // The panel and the strip can both fail in one frame; that is one failed session.
            if (!state.blurDrawFailureCounted) {
                state.blurDrawFailureCounted = true;
                BLUR_DRAW_FAILURES.incrementAndGet();
            }
            Window current = reference.get();
            View decor = current == null ? null : current.getDecorView();
            // Called from draw: leave restoring the View tree to the next message.
            if (decor != null) {
                decor.post(() -> cleanupStep(() -> {
                    if (isCurrent(current, state)) disable(current);
                }));
            }
            Log.w(TAG, "blur drawable failed to draw; using the theme for this keyboard session",
                    failure);
        };
    }

    /** Resolves the navigation admission and tint once per apply pass. */
    private static void resolveNavigation(View root, Drawable original, State state) {
        if (state.navPass == state.pass && state.navRoot == root && state.navOriginal == original) return;
        state.navPass = state.pass;
        state.navRoot = root;
        state.navOriginal = original;
        state.navInput = state.navigationEnabled
                ? NavigationSurface.navigationInput(root, state.location, state.inputLocation) : null;
        state.navTint = state.navInput == null ? null : navigationTint(root, original, state);
        String reason = !state.navigationEnabled ? "disabled by setting"
                : state.navInput == null ? NavigationSurface.rejectReason
                : !NavigationSurface.supportsTint(state.navTint) ? "unsupported tint " + describe(state.navTint)
                : null;
        if (!java.util.Objects.equals(reason, state.navReason)) {
            state.navReason = reason;
            Log.i(TAG, reason == null ? "navigation admitted" : "navigation kept stock: " + reason);
        }
    }

    private static String describe(Drawable drawable) {
        if (drawable == null) return "null";
        if (drawable instanceof GradientDrawable gradient) {
            return "GradientDrawable shape=" + gradient.getShape() + " color="
                    + (gradient.getColor() != null) + " state=" + (drawable.getConstantState() != null);
        }
        return drawable.getClass().getName();
    }

    private static Drawable navigationTheme(View root, State state) {
        // Same answer as a depth-first search of root for the first visible body area with a
        // background, served from the discovered surface targets (kept in DFS order).
        if (root == null || root.getVisibility() != View.VISIBLE) return null;
        for (int i = 0; i < state.targets.size(); i++) {
            Target target = state.targets.get(i);
            if ((target.kinds & TARGET_SURFACE) == 0
                    || !target.tag.contains(".keyboard-body-area")) continue;
            View view = target.view.get();
            if (view == null || view.getBackground() == null) continue;
            if (visibleWithin(view, root)) return view.getBackground();
        }
        return null;
    }

    private static boolean visibleWithin(View view, View root) {
        View current = view;
        while (current != null) {
            if (current.getVisibility() != View.VISIBLE) return false;
            if (current == root) return true;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private static Drawable navigationTint(View root, Drawable theme, State state) {
        // Official color themes may intentionally give the outline/header a different
        // shade. Continue the key area's actual palette and its live color filter.
        Drawable body = navigationTheme(root, state);
        return opacityTarget(body != null ? body : theme);
    }

    /** Resolve the original keyboard palette before fading its background. The
     * transparent backing child has no theme of its own and must not select the shader. */
    private static final class GlassTheme {
        final boolean dark;
        final String source;
        GlassTheme(boolean dark, String source) { this.dark = dark; this.source = source; }
    }

    private static Integer solidThemeColor(Drawable drawable, State state) {
        Drawable d = opacityTarget(drawable);
        if (d == null || d.getColorFilter() != null) return null;
        SurfaceAlpha saved = state.originalSurfaceAlphas.get(d);
        if (saved != null ? saved.original == 0 : d.getAlpha() == 0) return null;
        if (d instanceof ColorDrawable color) return color.getColor() | 0xff000000;
        if (d instanceof GradientDrawable gradient && gradient.getColor() != null) {
            int value = gradient.getColor().getColorForState(d.getState(), gradient.getColor().getDefaultColor());
            return Color.alpha(value) == 0 ? null : value | 0xff000000;
        }
        return null;
    }

    private static GlassTheme resolveGlassTheme(Window window, View root, Drawable original, State state) {
        boolean systemDark = (root.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        String suffix = ", systemDark=" + systemDark;
        Integer color = solidThemeColor(navigationTheme(root, state), state);
        String source = "keyboard-body";
        if (color == null) {
            color = solidThemeColor(original, state);
            source = "keyboard-outline";
        }
        if (color == null) {
            color = GboardSeamlessNavBarRuntime.stockThemeColor(window);
            source = "stock-nav-color";
        }
        // The standard black/white contrast crossover is used only for solid colors.
        // Image/gradient/filter themes fall back to the original Xiaomi theme attribute.
        if (color != null) return new GlassTheme(Color.luminance(color) < 0.179f,
                source + ":#" + Integer.toHexString(color) + suffix);
        TypedValue value = new TypedValue();
        try {
            if (root.getContext().getTheme().resolveAttribute(android.R.attr.isLightTheme, value, true)
                    && value.type == TypedValue.TYPE_INT_BOOLEAN)
                return new GlassTheme(value.data == 0, "isLightTheme" + suffix);
        } catch (Throwable ignored) { /* Configuration remains the stock fallback. */ }
        return new GlassTheme(systemDark, "uiMode" + suffix);
    }

    /** Only the last padding pixels are eligible, even in a full-height InputView. */
    static boolean isNativeNavGeometry(int left, int top, int rootWidth, int rootHeight,
            int inputWidth, int inputHeight, int bottomPadding) {
        return left == 0 && top >= 0 && rootWidth > 0 && rootHeight > 0
                && rootWidth == inputWidth && bottomPadding > 0 && bottomPadding < inputHeight
                && (long) top + rootHeight == (long) inputHeight - bottomPadding;
    }

    private static boolean applyNativeGlass(Window window, View root, int radiusPx, State state,
            GlassTheme theme) {
        NativeGlassPanel panel = state.nativePanel;
        boolean cross = canUseBackgroundBlur(window.getContext());
        GboardMiGlassOemPanel oem = state.oemPanel;
        View inputForOem = state.navigationEnabled
                ? NavigationSurface.navigationInput(root, state.location, state.inputLocation, panel.surface) : null;
        if (inputForOem != null && cross && KEYBOARD_ROOT_TAG.equals(root.getTag())) {
            View unified = oem.prepare(window, state.miGlass, root, inputForOem);
            if (unified != null) {
                panel.clear(window, state.miGlass);
                state.miGlass.setScope("nav=OEM-single-panel; " + oem.reason);
                if (state.miGlass.applyBacking(window, unified, radiusPx, isBoundedKeyboardRoot(window, unified), cross,
                        theme.dark, theme.source)) {
                    oem.hideStock(state.miGlass);
                    return true;
                }
                oem.reject(window, state.miGlass, state.miGlass.decision());
            } else if (oem.pending()) {
                panel.clear(window, state.miGlass);
                state.miGlass.setScope(oem.reason);
                View retained = oem.panel();
                // Reuse the bounded backing during a normal relayout instead of
                // switching to root for one frame and back to the panel next frame.
                if (retained != null && retained.isAttachedToWindow() && retained.isShown()
                        && retained.getWindowToken() == root.getWindowToken()
                        && state.miGlass.isActive() && state.miGlass.owns(retained)
                        && isBoundedKeyboardRoot(window, retained)) return true;
                return state.miGlass.apply(window, root, radiusPx, isBoundedKeyboardRoot(window, root), cross,
                        theme.dark, theme.source);
            }
        } else {
            oem.clear(window, state.miGlass);
        }
        View input = state.navigationEnabled
                ? NavigationSurface.navigationInput(root, state.location, state.inputLocation, panel.surface) : null;
        String reason = !state.navigationEnabled ? "nav disabled by setting"
                : input == null ? "nav stock: " + NavigationSurface.rejectReason : "nav pending";
        if (input instanceof android.widget.FrameLayout frame) {
            int left = state.location[0] - state.inputLocation[0];
            int top = state.location[1] - state.inputLocation[1];
            int padding = input.getPaddingBottom();
            if (isNativeNavGeometry(left, top, root.getWidth(), root.getHeight(),
                    input.getWidth(), input.getHeight(), padding)
                    && input.isAttachedToWindow() && input.getWindowToken() == root.getWindowToken()
                    && isBoundedKeyboardRoot(window, root)) {
                if (!state.navigation.nativeOwned) state.navigation.clear();
                View surface = panel.prepare(window, state.miGlass, frame, root, top,
                        root.getHeight() + padding);
                reason = panel.reason;
                if (surface != null) {
                    state.miGlass.setScope("nav=single-panel " + surface.getWidth() + "x"
                            + surface.getHeight() + ", padding=" + padding + "; " + oem.reason);
                    if (state.miGlass.applyBacking(window, surface, radiusPx,
                            isBoundedKeyboardRoot(window, surface), cross,
                            theme.dark, theme.source)) return true;
                    reason = "nav stock: " + state.miGlass.decision();
                    panel.reject(window, state.miGlass, frame, reason);
                }
            } else {
                panel.clear(window, state.miGlass);
                reason = "nav stock: geometry mismatch, root=" + root.getWidth() + "x"
                        + root.getHeight() + ", input=" + input.getWidth() + "x" + input.getHeight()
                        + ", padding=" + padding + ", offset=" + left + "/" + top;
            }
        } else {
            panel.clear(window, state.miGlass);
        }
        // While measuring or after rejection retain the proven keyboard-local material.
        state.miGlass.setScope(reason + "; " + oem.reason);
        return state.miGlass.apply(window, root, radiusPx, isBoundedKeyboardRoot(window, root), cross,
                        theme.dark, theme.source);
    }

    private static void updateNativeNavigation(Window window, View root, int radiusPx, State state) {
        NativeGlassPanel panel = state.nativePanel;
        if (state.navigationEnabled && state.oemPanel.input() != null
                && state.miGlass.isActive() && state.miGlass.owns(state.oemPanel.panel())) {
            state.navigation.takeOverNative(state.oemPanel.input());
            // The OEM toolbar owns its icon/gesture colors. Do not add a second
            // navigation tint or blur over the shared backing material.
            if (state.settingsLoaded) releaseWindowNavigation(window, state);
            state.navigationJoined = false;
            state.miGlass.report(window);
            return;
        }
        boolean ready = state.navigationEnabled && panel.host != null
                && state.miGlass.isActive() && state.miGlass.owns(panel.surface);
        if (ready) {
            state.navigation.takeOverNative(panel.host);
            if (state.settingsLoaded && !state.nativeNavStylingRejected
                    && (!Boolean.TRUE.equals(state.seamlessGlass)
                    || state.seamlessWindowAlpha >= 0 || state.structurePass == state.pass)) {
                state.seamlessWindowAlpha = -1;
                if (GboardSeamlessNavBarRuntime.onFrostedSurfaceApplied(window)) {
                    state.seamlessGlass = Boolean.TRUE;
                } else {
                    state.nativeNavStylingRejected = true;
                    releaseWindowNavigation(window, state);
                }
            }
        } else {
            state.navigation.clear();
            if (state.settingsLoaded) releaseWindowNavigation(window, state);
        }
        state.navigationJoined = false;
        state.miGlass.report(window);
    }

    /** One bounded backing child, behind keys and padding; never the full-height InputView. */
    private static final class NativeGlassPanel {
        private android.widget.FrameLayout host;
        private View surface;
        private Object token;
        private boolean originalClipToPadding;
        private android.widget.FrameLayout rejectedHost;
        private Object rejectedToken;
        private int expectedWidth, expectedHeight, expectedPadding;
        private int pendingPasses;
        String reason = "nav not attempted";

        View prepare(Window window, GboardMiGlassBackend.Session glass,
                android.widget.FrameLayout input, View root, int top, int height) {
            try {
                Object nextToken = input.getWindowToken();
                int width = input.getWidth(), padding = input.getPaddingBottom();
                if (nextToken == null || width <= 0 || height <= 0 || top < 0
                        || (long) top + height != input.getHeight()
                        || input.getPaddingLeft() != 0 || input.getPaddingRight() != 0
                        || !isBoundedSurface(height, input.getResources().getDisplayMetrics().heightPixels)) {
                    clear(window, glass);
                    reason = "nav stock: single panel outside bounded geometry";
                    return null;
                }
                if (input == rejectedHost && nextToken == rejectedToken) return null;
                if (host != input || token != nextToken || surface == null
                        || surface.getParent() != input) {
                    clear(window, glass);
                    host = input;
                    token = nextToken;
                    originalClipToPadding = input.getClipToPadding();
                    surface = new View(input.getContext());
                    surface.setBackgroundColor(Color.TRANSPARENT);
                    surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    surface.setFocusable(false);
                    surface.setClickable(false);
                    surface.setWillNotDraw(false);
                    // FrameLayout positions this child behind the stock key holders.
                    // The negative margin includes the existing padding without resizing siblings.
                    input.setClipToPadding(false);
                    input.addView(surface, 0, params(width, height, padding));
                    expectedWidth = width;
                    expectedHeight = height;
                    expectedPadding = padding;
                    pendingPasses = 0;
                    reason = "nav pending: single panel layout";
                    input.postInvalidateOnAnimation();
                    return null;
                }
                if (expectedWidth != width || expectedHeight != height || expectedPadding != padding) {
                    expectedWidth = width;
                    expectedHeight = height;
                    expectedPadding = padding;
                    pendingPasses = 0;
                    surface.setLayoutParams(params(width, height, padding));
                    reason = "nav pending: single panel relayout";
                    input.postInvalidateOnAnimation();
                    return null;
                }
                int[] panelLocation = new int[2];
                int[] rootLocation = new int[2];
                surface.getLocationInWindow(panelLocation);
                root.getLocationInWindow(rootLocation);
                boolean valid = surface.isAttachedToWindow() && surface.getWindowToken() == nextToken
                        && surface.getParent() == input && input.indexOfChild(surface) == 0
                        && surface.getLeft() == 0 && surface.getTop() == top
                        && surface.getWidth() == width && surface.getHeight() == height
                        && panelLocation[0] == rootLocation[0] && panelLocation[1] == rootLocation[1];
                if (!valid) {
                    if (++pendingPasses > 12) {
                        reject(window, glass, input, "nav stock: single panel measured bounds mismatch");
                    } else {
                        reason = "nav pending: measured bounds " + surface.getWidth() + "x"
                                + surface.getHeight() + " at " + surface.getLeft() + "/" + surface.getTop();
                        input.postInvalidateOnAnimation();
                    }
                    return null;
                }
                pendingPasses = 0;
                if (input.getClipToPadding()) input.setClipToPadding(false);
                reason = "nav single panel measured";
                return surface;
            } catch (Throwable failure) {
                reject(window, glass, input, "nav stock: " + GboardMiGlassStatus.reason(failure));
                return null;
            }
        }

        private static android.widget.FrameLayout.LayoutParams params(int width, int height, int padding) {
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                    width, height, Gravity.BOTTOM | Gravity.LEFT);
            lp.bottomMargin = -padding;
            return lp;
        }

        void reject(Window window, GboardMiGlassBackend.Session glass,
                android.widget.FrameLayout input, String why) {
            Object nextToken = input.getWindowToken();
            clear(window, glass);
            rejectedHost = input;
            rejectedToken = nextToken;
            reason = why;
        }

        void clear(Window window, GboardMiGlassBackend.Session glass) {
            View oldSurface = surface;
            android.widget.FrameLayout oldHost = host;
            boolean oldClip = originalClipToPadding;
            if (glass.owns(oldSurface)) glass.clear(window);
            surface = null;
            host = null;
            token = null;
            pendingPasses = 0;
            if (oldHost != null) {
                if (oldSurface != null) cleanupStep(() -> oldHost.removeView(oldSurface));
                cleanupStep(() -> oldHost.setClipToPadding(oldClip));
                cleanupStep(oldHost::invalidate);
            }
        }
    }

    private static boolean applyKeyboardLocalBlur(Window window, View decor, View keyboardRoot,
            int radiusPx, int customOpacity, State state) {
        try {
            if (keyboardRoot == null) return false;
            // Do not retain a legacy decor blur when the IME grows to full display height.
            if (state.localRenderNode != null && !isBoundedSurface(window)) {
                window.setBackgroundBlurRadius(0);
                state.windowBlurApplied = false;
                clearRenderNode(state);
                state.applied = false;
            }
            // Surface targets (and the navigation body tint) come from one discovery.
            ensureTargets(decor, keyboardRoot, state);
            // A theme can replace the background on the same View. Never use our own
            // composite as a new theme source or stack another blur layer on it.
            if (state.localBlurDrawable != null
                    && (state.localBlurView != keyboardRoot
                    || keyboardRoot.getBackground() != state.localCombinedBackground
                    || movedToAnotherWindow(keyboardRoot, state.localBlurWindowToken))) {
                restoreLocalBackground(state);
            }
            Drawable original = state.localBlurView == keyboardRoot
                    && state.localBlurDrawable != null
                    ? state.localOriginalBackground : keyboardRoot.getBackground();
            GboardFrostedGlassShape shape = GboardFrostedGlassShape.resolve(keyboardRoot, original);
            if (shape == null) {
                GboardMiGlassStatus.report(window.getContext(), "MiGlass fallback: keyboard shape unavailable");
                return false;
            }
            // The lower edge is internal when the glass continues into the nav area.
            // Use a session-owned shape; never rewrite the theme or its saved radii.
            boolean joined = false;
            if (state.navigationEnabled && state.navigationJoined) {
                resolveNavigation(keyboardRoot, original, state);
                joined = state.navInput != null && NavigationSurface.supportsTint(state.navTint)
                        && keyboardRoot.getWidth() == state.navInput.getWidth()
                        && shape.bounds.left == 0 && shape.bounds.top == 0
                        && shape.bounds.right == keyboardRoot.getWidth()
                        && shape.bounds.bottom == keyboardRoot.getHeight()
                        && (shape.bottomLeft > 0 || shape.bottomRight > 0);
            }
            if (joined) shape = shape.withoutBottomCorners();
            GlassTheme glassTheme = resolveGlassTheme(window, keyboardRoot, original, state);
            state.miuixDark = glassTheme.dark;
            applyThemeOpacity(decor, keyboardRoot, customOpacity, state);
            // MiGlass is an optional native backend, never layered over the stock blur drawable.
            if (state.localBlurDrawable == null && state.localRenderNode == null
                    && !state.windowBackgroundChanged) {
                if (applyNativeGlass(window, keyboardRoot, radiusPx, state, glassTheme)) {
                    try{
                        state.miGlass.setMiuixShadowStatus(state.miuixKeys.updateShadows(
                                keyboardRoot,state.miGlass.backingForEffects()));
                    }catch(Throwable ignored){
                        cleanupStep(() -> state.miuixKeys.clearShadows());
                        state.miGlass.setMiuixShadowStatus("miuixShadow=stock");
                    }
                    state.applied = true;
                    return true;
                }
            } else {
                GboardMiGlassStatus.report(window.getContext(), state.miGlass.decision());
            }
            cleanupStep(() -> state.miuixKeys.clearShadows());
            state.miGlass.setMiuixShadowStatus("miuixShadow=off");
            if (state.localRenderNode != null && isBoundedSurface(window)
                    && canUseWindowShape(window, keyboardRoot, shape, state.location)
                    && state.localRenderRoot == keyboardRoot
                    && state.localRadiusPx == radiusPx && shape.sameGeometry(state.localShape)) {
                return state.applied;
            }
            if (state.localRenderNode != null && !canUseWindowShape(window, keyboardRoot, shape, state.location)) {
                window.setBackgroundBlurRadius(0);
                state.windowBlurApplied = false;
                clearRenderNode(state);
                state.applied = false;
            }
            if (state.localBlurView == keyboardRoot && state.localBlurDrawable != null) {
                if (state.localRadiusPx != radiusPx || !shape.sameGeometry(state.localShape)) {
                    configureBlurDrawable(state.localBlurDrawable, radiusPx, shape);
                    ((ThemeBlurBackground) state.localCombinedBackground).updateBounds(
                            shape, keyboardRoot.getWidth(), keyboardRoot.getHeight(), joined);
                    state.localRadiusPx = radiusPx;
                    state.localShape = shape;
                    keyboardRoot.invalidate();
                    keyboardRoot.invalidateOutline();
                }
                return true;
            }
            Object blurDrawable = null;
            try {
                blurDrawable = createBackgroundBlurDrawable(keyboardRoot, radiusPx, shape);
            } catch (ReflectiveOperationException unavailable) {
                // OEM RenderNode is a separate fallback, not a reason to invent geometry.
            }
            if (blurDrawable != null) {
                // A previous backend may have covered a larger surface. Do not leave it
                // underneath a newly available keyboard-local drawable.
                if (state.localRenderNode != null || state.windowBackgroundChanged) {
                    clearRenderNode(state);
                    window.setBackgroundBlurRadius(0);
                    state.windowBlurApplied = false;
                    if (state.windowBackgroundChanged) {
                        window.setBackgroundDrawable(state.originalWindowBackground);
                        state.windowBackgroundChanged = false;
                    }
                }
                ThemeBlurBackground combined = new ThemeBlurBackground(original, (Drawable) blurDrawable);
                combined.updateBounds(shape, keyboardRoot.getWidth(), keyboardRoot.getHeight(), joined);
                combined.setBlurFailureListener(blurFailureListener(window, state));
                keyboardRoot.setBackground(combined);
                keyboardRoot.invalidate();
                state.localBlurView = keyboardRoot;
                state.localBlurWindowToken = keyboardRoot.getWindowToken();
                state.localBlurDrawable = blurDrawable;
                state.localOriginalBackground = original;
                state.localCombinedBackground = combined;
                state.localRadiusPx = radiusPx;
                state.localShape = shape;
                state.blurCommitPending = true;
                state.applied = true;
                Log.i(TAG, "applied local radius=" + radiusPx + " corners="
                        + shape.topLeft + "," + shape.topRight + ","
                        + shape.bottomLeft + "," + shape.bottomRight);
                return true;
            }
            // HyperOS Test 7 proved that a decor RenderNode path does not constrain
            // Window background blur on this ROM. Do not enter that fallback unless
            // the entire window is a bounded keyboard surface with matching geometry.
            if (!isBoundedSurface(window) || !canUseWindowShape(window, keyboardRoot, shape, state.location)) {
                GboardMiGlassStatus.report(window.getContext(),
                        state.miGlass.decision() + "; full-window fallback blocked");
                return false;
            }
            View rootDecor = keyboardRoot.getRootView();
            if (rootDecor == null) {
                return false;
            }
            Field renderNodeField = View.class.getDeclaredField("mRenderNode");
            renderNodeField.setAccessible(true);
            Object renderNode = renderNodeField.get(rootDecor);
            if (renderNode == null) {
                return false;
            }
            Class<?> renderNodeClass = renderNode.getClass();
            Method setMode = renderNodeClass.getDeclaredMethod(
                    "setBackgroundBlurMode", int.class);
            Method setRadius = renderNodeClass.getDeclaredMethod(
                    "setBackgroundBlurRadius", int.class);
            Method setScale = renderNodeClass.getDeclaredMethod(
                    "setBackgroundBlurScaleRatio", float.class);
            Method setPath = renderNodeClass.getDeclaredMethod(
                    "setMiBackgroundBlurPath", Path.class);
            setMode.setAccessible(true);
            setRadius.setAccessible(true);
            setScale.setAccessible(true);
            setPath.setAccessible(true);
            int[] keyboardLocation = new int[2];
            int[] decorLocation = new int[2];
            keyboardRoot.getLocationInWindow(keyboardLocation);
            rootDecor.getLocationInWindow(decorLocation);
            float left = keyboardLocation[0] - decorLocation[0];
            float top = keyboardLocation[1] - decorLocation[1];
            Path blurPath = shape.path(left, top);
            // Save before the first mutation so even a partially failing OEM call is cleaned up.
            state.localBlurView = rootDecor;
            state.localRenderNode = renderNode;
            boolean modeApplied = Boolean.TRUE.equals(setMode.invoke(renderNode, 1));
            boolean radiusApplied = Boolean.TRUE.equals(setRadius.invoke(renderNode, radiusPx));
            setScale.invoke(renderNode, 0.5f);
            setPath.invoke(renderNode, blurPath);
            try {
                Method enhance = renderNodeClass.getDeclaredMethod(
                        "setMiBackgroundBlurEnhanceFlag", int.class);
                enhance.setAccessible(true);
                enhance.invoke(renderNode, 1);
            } catch (Throwable ignored) {
                // Enhancement is optional; mode + radius own the effect.
            }
            // Xiaomi's RenderNode path only becomes a backdrop sample when the Window
            // compositor blur is enabled as well. The path above clips it to the keyboard root.
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            window.setBackgroundBlurRadius(radiusPx);
            state.windowBlurApplied = true;
            rootDecor.invalidate();
            state.localBlurView = rootDecor;
            state.localRenderNode = renderNode;
            state.applied = modeApplied || radiusApplied;
            if (state.applied) {
                state.localRenderRoot = keyboardRoot;
                state.localRadiusPx = radiusPx;
                state.localShape = shape;
            }
            return state.applied;
        } catch (Throwable throwable) {
            Log.w(TAG, "clipped blur unavailable: " + throwable.getClass().getSimpleName(),
                    throwable);
            return false;
        }
    }

    private static Object createBackgroundBlurDrawable(View target, int radiusPx,
            GboardFrostedGlassShape shape)
            throws ReflectiveOperationException {
        if (BLUR_DRAW_FAILURES.get() >= MAX_BLUR_DRAW_FAILURES) return null;
        Method getViewRoot = View.class.getDeclaredMethod("getViewRootImpl");
        getViewRoot.setAccessible(true);
        Object viewRoot = getViewRoot.invoke(target);
        if (viewRoot == null) {
            return null;
        }
        Method create = viewRoot.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
        create.setAccessible(true);
        Object drawable = create.invoke(viewRoot);
        if (!(drawable instanceof Drawable)) {
            return null;
        }
        configureBlurDrawable(drawable, radiusPx, shape);
        Method setVisible = drawable.getClass().getDeclaredMethod(
                "setVisible", boolean.class, boolean.class);
        setVisible.setAccessible(true);
        setVisible.invoke(drawable, true, false);
        return drawable;
    }

    /**
     * A blur drawable reports to the ViewRootImpl that created it, and the Window token is unique
     * per ViewRootImpl. A root re-added to a new one must get a new drawable; a momentarily
     * detached root has no token and keeps what it has.
     */
    private static boolean movedToAnotherWindow(View view, Object token) {
        Object current = view.getWindowToken();
        return current != null && current != token;
    }

    private static void configureBlurDrawable(Object drawable, int radiusPx,
            GboardFrostedGlassShape shape) throws ReflectiveOperationException {
        Method setRadius = drawable.getClass().getDeclaredMethod("setBlurRadius", int.class);
        setRadius.setAccessible(true);
        setRadius.invoke(drawable, radiusPx);
        try {
            Method setCorners = drawable.getClass().getDeclaredMethod("setCornerRadius",
                    float.class, float.class, float.class, float.class);
            setCorners.setAccessible(true);
            setCorners.invoke(drawable, shape.topLeft, shape.topRight,
                    shape.bottomLeft, shape.bottomRight);
        } catch (NoSuchMethodException unavailable) {
            if (!shape.isUniform()) throw unavailable;
            Method setCorner = drawable.getClass().getDeclaredMethod("setCornerRadius", float.class);
            setCorner.setAccessible(true);
            setCorner.invoke(drawable, shape.topLeft);
        }
    }

    private static View findKeyboardRoot(View decor) {
        View root = findUsableViewWithTag(decor, KEYBOARD_ROOT_TAG);
        return root != null ? root : findUsableViewWithTag(decor, FLOATING_KEYBOARD_ROOT_TAG);
    }

    /**
     * Reuses the last root while the structure is unchanged. A docked/floating switch,
     * reinflate or new root is laid out (structureDirty) or detaches the old root; a tag
     * that appears later without layout is still found because a miss searches every pass.
     */
    private static View resolveKeyboardRoot(View decor, State state) {
        View cached = state.rootCache;
        if (!state.structureDirty && cached != null && state.rootCacheTag != null
                && state.rootCacheTag.equals(cached.getTag())
                && cached.isAttachedToWindow() && isUsableRoot(cached)
                && cached.getRootView() == decor) {
            return cached;
        }
        View root = findKeyboardRoot(decor);
        state.rootCache = root;
        state.rootCacheTag = root == null ? null : root.getTag();
        return root;
    }

    private static boolean canUseWindowShape(Window window, View root,
            GboardFrostedGlassShape shape) {
        return canUseWindowShape(window, root, shape, new int[2]);
    }

    private static boolean canUseWindowShape(Window window, View root,
            GboardFrostedGlassShape shape, int[] location) {
        if (root == null || shape == null || !shape.isUniform()) return false;
        View decor = window.getDecorView();
        root.getLocationInWindow(location);
        return location[0] == 0 && location[1] == 0
                && shape.bounds.left == 0 && shape.bounds.top == 0
                && shape.bounds.right == decor.getWidth() && shape.bounds.bottom == decor.getHeight();
    }

    /** Preserve the theme outline, except at a validated internal navigation join. */
    private static final class ThemeBlurBackground extends GboardFrostedGlassLayerDrawable {
        private final Drawable theme;
        private Path joinedPath;

        ThemeBlurBackground(Drawable theme, Drawable blur) {
            super(theme == null ? new Drawable[]{blur} : new Drawable[]{theme, blur}, blur);
            this.theme = theme;
        }

        void updateBounds(GboardFrostedGlassShape shape, int width, int height, boolean joined) {
            joinedPath = joined ? shape.path(0, 0) : null;
            setLayerInset(getNumberOfLayers() - 1, shape.bounds.left, shape.bounds.top,
                    width - shape.bounds.right, height - shape.bounds.bottom);
        }

        @Override public void getOutline(Outline outline) {
            try {
                if (joinedPath != null) outline.setPath(joinedPath);
                else if (theme != null) theme.getOutline(outline);
                else outline.setEmpty();
            } catch (Throwable ignored) {
                // Runs during the View traversal, outside every lifecycle boundary.
                outline.setEmpty();
            }
        }
    }

    private static View findUsableViewWithTag(View view, String expectedTag) {
        if (view == null) {
            return null;
        }
        Object tag = view.getTag();
        if (expectedTag.equals(tag) && isUsableRoot(view)) {
            return view;
        }
        if (view instanceof android.view.ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                View match = findUsableViewWithTag(group.getChildAt(index), expectedTag);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static boolean isUsableRoot(View view) {
        return view.getVisibility() == View.VISIBLE
                && view.getWidth() > 0
                && view.getHeight() > 0
                && view.isShown();
    }

    /** Host-test entry: one pass over {@code scope}, which is both search scope and root. */
    private static void applyThemeOpacity(View scope, int customOpacity, State state) {
        ++state.pass;
        applyThemeOpacity(scope, scope, customOpacity, state);
    }

    /**
     * Applies the theme/key opacity to the discovered targets only. Full discovery runs
     * when the structure may have changed; a draw-only frame touches O(targets) views.
     */
    private static void applyThemeOpacity(View decor, View root, int customOpacity, State state) {
        if (decor == null) return;
        ensureTargets(decor, root, state);
        if (state.customKeyOpacity < 0) restoreKeyOpacity(state);
        for (int i = 0; i < state.targets.size(); i++) {
            Target target = state.targets.get(i);
            View view = target.view.get();
            if (view == null || !target.tag.equals(view.getTag())
                    || (view != decor && view.getParent() == null)) {
                // Removed or re-tagged without a layout pass: rediscover once in this pass.
                if (state.structurePass != state.pass) {
                    discoverTargets(decor, root, state);
                    i = -1;
                }
                continue;
            }
            if ((target.kinds & TARGET_KEY) != 0 && state.customKeyOpacity >= 0) {
                applyKeyOpacity(view, view.getBackground(), state);
            }
            // The action-key fill can be an image separate from its foreground icon.
            if ((target.kinds & TARGET_ACTION_KEY) != 0 && state.customKeyOpacity >= 0) {
                applyKeyOpacity(view, view.getBackground(), state);
                if (view instanceof android.widget.ImageView image)
                    applyKeyOpacity(view, image.getDrawable(), state);
            }
            if ((target.kinds & TARGET_SURFACE) != 0) {
                applySurfaceOpacity(view, customOpacity, state);
            }
        }
        updateMiuixKeys(root, state);
    }

    private static void updateMiuixKeys(View root, State state) {
        try {
            if (Build.VERSION.SDK_INT < 33 || state.miuixKeyStrength <= 0 || root == null) {
                state.miuixKeys.clear();
                state.miGlass.setMiuixKeysStatus("miuixKeys=off");
                return;
            }
            state.miuixKeys.begin();
            for (Target target : state.targets) {
                if ((target.kinds & (TARGET_KEY | TARGET_ACTION_KEY)) == 0) continue;
                View view = target.view.get();
                if (view == null || !target.tag.equals(view.getTag()) || !view.isShown()
                        || !view.isAttachedToWindow() || view.getWindowToken() != root.getWindowToken()) continue;
                View ancestor = view;
                while (ancestor != null && ancestor != root)
                    ancestor = ancestor.getParent() instanceof View v ? v : null;
                if (ancestor != root) continue;
                boolean toolbar = target.tag.startsWith(".access-point-menu-icon");
                Drawable fill = opacityTarget(view.getBackground());
                if (!state.miuixKeys.apply(view, view.getBackground(), fill, false,
                        state.miuixDark, state.miuixKeyStrength, toolbar)
                        && view instanceof android.widget.ImageView image
                        && (target.kinds & TARGET_ACTION_KEY) != 0) {
                    Drawable shape = opacityTarget(image.getDrawable());
                    if (shape instanceof GradientDrawable || shape instanceof ColorDrawable)
                        state.miuixKeys.apply(view, image.getDrawable(), shape, true,
                                state.miuixDark, state.miuixKeyStrength, false);
                }
            }
            state.miuixKeys.applyTrailing(state.toolbarInset.effectHeader(root),state.miuixDark,
                    state.miuixKeyStrength,state.customKeyOpacity);
            state.miGlass.setMiuixKeysStatus(state.miuixKeys.end(root));
        } catch (Throwable ignored) {
            cleanupStep(() -> state.miuixKeys.clear());
            state.miGlass.setMiuixKeysStatus("miuixKeys=stock");
        }
    }

    private static void applySurfaceOpacity(View view, int customOpacity, State state) {
        Drawable background = view == state.localBlurView && state.localBlurDrawable != null
                && view.getBackground() == state.localCombinedBackground
                ? state.localOriginalBackground : view.getBackground();
        background = opacityTarget(background);
        if (background == null) return;
        SurfaceAlpha saved = state.originalSurfaceAlphas.get(background);
        if (saved == null) {
            saved = new SurfaceAlpha(background.getAlpha());
            state.originalSurfaceAlphas.put(background, saved);
        }
        int alpha = customOpacity >= 0 ? customOpacity : saved.original;
        int current = background.getAlpha();
        if (saved.requested != alpha || saved.observed != current) {
            if (current != alpha) setSurfaceAlpha(background, alpha);
            saved.requested = alpha;
            saved.observed = background.getAlpha();
            if (saved.observed != current) view.invalidate();
        }
    }

    /** Runs discovery at most once per pass, and only when the structure may have changed. */
    private static void ensureTargets(View decor, View root, State state) {
        if (state.targetsPass == state.pass) return;
        if (state.structureDirty || state.targetsRoot != root
                || (root instanceof android.view.ViewGroup group
                        && group.getChildCount() != state.targetsRootChildCount)) {
            discoverTargets(decor, root, state);
        }
        state.targetsPass = state.pass;
    }

    private static void discoverTargets(View decor, View root, State state) {
        state.targets.clear();
        collectTargets(decor, state.targets);
        state.targetsRoot = root;
        state.targetsRootChildCount = root instanceof android.view.ViewGroup group
                ? group.getChildCount() : -1;
        state.structureDirty = false;
        state.targetsPass = state.pass;
        state.structurePass = state.pass;
        pruneKeyAlphas(state);
    }

    private static void collectTargets(View view, List<Target> out) {
        if (view == null) return;
        if (view.getTag() instanceof String tag) {
            int kinds = targetKinds(tag);
            if (kinds != 0) out.add(new Target(view, tag, kinds));
        }
        if (view instanceof android.view.ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                collectTargets(group.getChildAt(index), out);
            }
        }
    }

    static int targetKinds(String tag) {
        // Candidate fills belong to the theme, including their transparent released state.
        // Tracking a pressed fill here can make that released state visible again.
        if (tag.endsWith(".for-candidate-key") || tag.contains(".for-candidate-key.")) return 0;
        int kinds = 0;
        if (tag.equals(".keytop") || tag.startsWith(".keytop.")
                || tag.equals(".space_bar") || tag.startsWith(".space_bar.")
                || tag.equals(".background-icon.for-mic")
                || tag.startsWith(".background-icon.for-mic.")
                || tag.equals(".access-point-menu-icon")
                || tag.startsWith(".access-point-menu-icon.")) {
            kinds |= TARGET_KEY;
        }
        if (tag.equals(".background-icon.for-action-key")
                || tag.startsWith(".background-icon.for-action-key.")) {
            kinds |= TARGET_ACTION_KEY;
        }
        if (isThemeSurfaceTag(tag)) kinds |= TARGET_SURFACE;
        return kinds;
    }

    /** Restores key fills whose views were replaced, so the session map does not grow. */
    private static void pruneKeyAlphas(State state) {
        if (state.originalKeyAlphas.isEmpty()) return;
        Map<Drawable, Boolean> live = new IdentityHashMap<>();
        for (Target target : state.targets) {
            if ((target.kinds & (TARGET_KEY | TARGET_ACTION_KEY)) == 0) continue;
            View view = target.view.get();
            if (view == null) continue;
            Drawable background = opacityTarget(view.getBackground());
            if (background != null) live.put(background, Boolean.TRUE);
            if (view instanceof android.widget.ImageView image) {
                Drawable drawable = opacityTarget(image.getDrawable());
                if (drawable != null) live.put(drawable, Boolean.TRUE);
            }
        }
        var entries = state.originalKeyAlphas.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<Drawable, SurfaceAlpha> entry = entries.next();
            if (live.containsKey(entry.getKey())) continue;
            try { setSurfaceAlpha(entry.getKey(), entry.getValue().original); }
            catch (Throwable ignored) { /* A detached drawable must not block pruning. */ }
            entries.remove();
        }
    }

    private static final class Target {
        final WeakReference<View> view;
        final String tag;
        final int kinds;

        Target(View view, String tag, int kinds) {
            this.view = new WeakReference<>(view);
            this.tag = tag;
            this.kinds = kinds;
        }
    }

    private static void applyKeyOpacity(View view, Drawable source, State state) {
        Drawable target = opacityTarget(source);
        if (target == null || state.miuixKeys.ownsButtonFill(target) || state.miuixKeys.ownsButtonView(view)) return;
        SurfaceAlpha saved = state.originalKeyAlphas.get(target);
        int current = target.getAlpha();
        if (saved == null) {
            // Transparent placeholders are not visible keycaps; do not create a fill.
            if (current == 0) return;
            target.mutate();
            saved = new SurfaceAlpha(current);
            state.originalKeyAlphas.put(target, saved);
        } else if (current == 0 && saved.observed != 0) {
            // Theme state transition returned to a transparent idle/released fill.
            state.originalKeyAlphas.remove(target);
            return;
        }
        int alpha = state.customKeyOpacity;
        if (saved.requested != alpha || saved.observed != current) {
            if (current != alpha) setSurfaceAlpha(target, alpha);
            saved.requested = alpha;
            saved.observed = target.getAlpha();
            if (saved.observed != current) view.invalidate();
        }
    }

    private static void restoreKeyOpacity(State state) {
        restoreAlphas(state.originalKeyAlphas);
    }

    private static void restoreAlphas(Map<Drawable, SurfaceAlpha> alphas) {
        if (alphas.isEmpty()) return;
        for (Map.Entry<Drawable, SurfaceAlpha> entry : alphas.entrySet()) {
            try { setSurfaceAlpha(entry.getKey(), entry.getValue().original); }
            catch (Throwable ignored) { /* A bad theme drawable must not strand the other surfaces. */ }
        }
        alphas.clear();
    }

    private static Drawable opacityTarget(Drawable drawable) {
        // Some stock wrappers intentionally reject setAlpha; their public child still
        // supports it. Keep the wrapper installed so its outline/state/shape remain stock.
        // For RippleDrawable (e.g. header access-point pills), fade only the background
        // fill layer so the ripple mask and press highlight remain untouched.
        for (int depth = 0; depth < 16; depth++) {
            if (drawable instanceof DrawableWrapper wrapper) {
                drawable = wrapper.getDrawable();
            } else if (drawable instanceof android.graphics.drawable.RippleDrawable ripple) {
                Drawable background = ripple.findDrawableByLayerId(android.R.id.background);
                if (background == null || background == drawable) return null;
                drawable = background;
            } else {
                break;
            }
        }
        return drawable;
    }

    private static void setSurfaceAlpha(Drawable drawable, int alpha) {
        if (drawable instanceof ColorDrawable color) {
            // ColorDrawable.setAlpha multiplies its base color alpha and can read back
            // 76 for an opaque color requested at 77. Override only the alpha channel;
            // this also makes restoring a translucent original exact, without RGB drift.
            color.setColor((color.getColor() & 0x00ffffff) | (alpha << 24));
        } else {
            drawable.setAlpha(alpha);
        }
    }

    private static final class SurfaceAlpha {
        final int original;
        int requested = -1;
        int observed;

        SurfaceAlpha(int original) {
            this.original = original;
            observed = original;
        }
    }

    private static boolean isThemeSurfaceTag(String tag) {
        return tag.equals(".keyboard-base-area")
                || tag.equals(".keyboard-base-area.keyboard-outline")
                || tag.contains(".keyboard-header-area")
                || tag.contains(".keyboard-body-area")
                || tag.startsWith(".candidates-area");
    }

    private static void restoreLocalBackground(State state) {
        cleanupStep(() -> state.miuixKeys.clear());
        state.miGlass.setMiuixKeysStatus("miuixKeys=off");
        restoreKeyOpacity(state);
        state.navigation.clear();
        state.navigationJoined = false;
        restoreAlphas(state.originalSurfaceAlphas);
        if (state.localBlurView != null && state.localBlurDrawable != null) {
            cleanupStep(() -> {
                if (state.localBlurView.getBackground() == state.localCombinedBackground)
                    state.localBlurView.setBackground(state.localOriginalBackground);
            });
            cleanupStep(() -> state.localBlurView.invalidate());
            // Drop the compositor region now instead of waiting for positionLost on a later frame.
            Object blur = state.localBlurDrawable;
            if (blur instanceof Drawable drawable) cleanupStep(() -> drawable.setVisible(false, false));
        }
        state.localBlurView = null;
        state.localBlurWindowToken = null;
        state.localBlurDrawable = null;
        state.localOriginalBackground = null;
        state.localCombinedBackground = null;
        state.localShape = null;
    }

    private static Drawable transparentBackground(GboardFrostedGlassShape shape) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.TRANSPARENT);
        background.setCornerRadius(shape.topLeft);
        return background;
    }

    private static boolean isCurrent(Window window, State state) {
        synchronized (STATES) {
            return STATES.get(window) == state;
        }
    }

    private static void clearRenderNode(State state) throws ReflectiveOperationException {
        if (state.localRenderNode == null) return;
        Class<?> type = state.localRenderNode.getClass();
        Method radius = type.getDeclaredMethod("setBackgroundBlurRadius", int.class);
        Method mode = type.getDeclaredMethod("setBackgroundBlurMode", int.class);
        radius.setAccessible(true);
        mode.setAccessible(true);
        radius.invoke(state.localRenderNode, 0);
        mode.invoke(state.localRenderNode, 0);
        state.localRenderNode = null;
        state.localRenderRoot = null;
        if (state.localBlurView != null) state.localBlurView.invalidate();
    }

    private static void disable(Window window) {
        State state;
        synchronized (STATES) {
            state = STATES.remove(window);
        }
        if (state == null) {
            cleanupStep(() -> GboardSeamlessNavBarRuntime.restore(window));
            return;
        }
        ++state.layoutGeneration;
        state.hiding = false;
        state.blurCommitPending = false;
        cleanupStep(() -> cancelBlurCommitRedraw(state));
        cleanupStep(() -> cancelHideRestore(state));
        cleanupStep(() -> cancelFallback(state));
        cleanupStep(() -> detachObservers(state));
        clearBlurEffects(window, state);
        cleanupStep(() -> restoreKeyboardLayout(state));
        if (state.geometryOwned) {
            cleanupStep(() -> window.setLayout(state.originalWidth, state.originalHeight));
            cleanupStep(() -> window.setGravity(state.originalGravity));
        }
        cleanupStep(() -> GboardSeamlessNavBarRuntime.restore(window));
        Log.i(TAG, "cleared");
    }

    private static void clearBlurEffects(Window window, State state) {
        cleanupStep(() -> state.toolbarInset.clear());
        state.miGlass.setToolbarStatus("toolbarInset=stock");
        cleanupStep(() -> state.oemPanel.clearColor());
        cleanupStep(() -> state.popupPaint.clear(window));
        cleanupStep(() -> state.oemPanel.clear(window, state.miGlass));
        cleanupStep(() -> state.nativePanel.clear(window, state.miGlass));
        cleanupStep(() -> state.miGlass.clear(window));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && state.windowBlurApplied) {
            cleanupStep(() -> window.setBackgroundBlurRadius(0));
            state.windowBlurApplied = false;
        }
        if (state.localRenderNode != null) {
            cleanupStep(() -> {
                try {
                    clearRenderNode(state);
                } catch (ReflectiveOperationException unavailable) {
                    throw new IllegalStateException(unavailable);
                }
            });
            state.localRenderNode = null;
            state.localRenderRoot = null;
        }
        cleanupStep(() -> restoreLocalBackground(state));
        if (state.windowBackgroundChanged) {
            cleanupStep(() -> {
                window.setBackgroundDrawable(state.originalWindowBackground);
                View decor = window.getDecorView();
                if (decor != null) decor.setBackground(state.originalWindowBackground);
            });
            state.windowBackgroundChanged = false;
        }
        state.applied = false;
    }

    private static void cleanupStep(Runnable step) {
        try { step.run(); }
        catch (Throwable ignored) { /* Cleanup must not escape a draw or lifecycle callback. */ }
    }

    private static void ensureHiddenApiAccess() {
        if (HIDDEN_API_READY.get()) {
            return;
        }
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
            HIDDEN_API_READY.set(true);
            Log.i(TAG, "hidden API access enabled");
        } catch (Throwable failure) {
            Log.w(TAG, "hidden API access unavailable: "
                    + failure.getClass().getSimpleName());
        }
    }

    private static void constrainKeyboardSurface(View decor, State state) {
        View root = findVisibleViewWithTag(decor, KEYBOARD_ROOT_TAG);
        if (root == null) {
            root = findVisibleViewWithTag(decor, FLOATING_KEYBOARD_ROOT_TAG);
        }
        if (root == null) {
            Log.w(TAG, "keyboard surface tag not found");
            return;
        }
        boolean changed = setWrapContentBottom(root, state);
        View parent = root.getParent() instanceof View ? (View) root.getParent() : null;
        while (parent != null && parent != decor) {
            if ("com.google.android.libraries.inputmethod.inputview.InputView"
                    .equals(parent.getClass().getName())) {
                changed |= setWrapContentBottom(parent, state);
                break;
            }
            parent = parent.getParent() instanceof View ? (View) parent.getParent() : null;
        }
        View inputArea = decor.findViewById(android.R.id.inputArea);
        if (inputArea != null) changed |= setWrapContentBottom(inputArea, state);
        // setLayoutParams already requests layout for a changed View. An unchanged
        // configure/show must not start another decor layout pass.
        if (changed) root.requestLayout();
    }

    /** Returns whether the View's params were changed. */
    private static boolean setWrapContentBottom(View view, State state) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params == null) return false;
        if (!state.originalLayouts.containsKey(view)) {
            state.originalLayouts.put(view, new LayoutSnapshot(view));
        }
        boolean changed = params.height != ViewGroup.LayoutParams.WRAP_CONTENT;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        if (params instanceof android.widget.FrameLayout.LayoutParams frame) {
            changed |= frame.gravity != Gravity.BOTTOM;
            frame.gravity = Gravity.BOTTOM;
        }
        if (changed) view.setLayoutParams(params);
        return changed;
    }

    private static View findVisibleViewWithTag(View view, String expectedTag) {
        if (view == null) return null;
        if (expectedTag.equals(view.getTag()) && view.getVisibility() == View.VISIBLE) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findVisibleViewWithTag(group.getChildAt(i), expectedTag);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Context contextOf(Window window) {
        try {
            Context context = window.getContext();
            while (context instanceof ContextWrapper wrapper && context != wrapper.getBaseContext()) {
                if (context instanceof InputMethodService) {
                    return context;
                }
                context = wrapper.getBaseContext();
            }
            return context;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Window windowOf(InputMethodService service) {
        try {
            Dialog dialog = service.getWindow();
            return dialog == null ? null : dialog.getWindow();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** InputView.onDraw in the admitted 18.5.4 target paints only its nav padding. */
    private static final class NavigationSurface {
        private View input;
        private boolean originalWillNotDraw;
        private boolean nativeOwned;
        private Drawable source;
        private Drawable tint;
        private Drawable blur;
        private LayerDrawable surface;
        private Object windowToken;
        Consumer<Throwable> blurFailureListener;
        private final Rect bounds = new Rect();
        private final Rect nextBounds = new Rect();
        private int radius;
        private android.content.res.ColorStateList color;
        private int[] drawableState;

        static boolean supportsTint(Drawable theme) {
            return theme != null && theme.getConstantState() != null
                    && (theme instanceof ColorDrawable || theme instanceof GradientDrawable gradient
                    && gradient.getShape() == GradientDrawable.RECTANGLE && gradient.getColor() != null);
        }

        /** Suppress stock padding paint only when the unified native panel owns it. */
        void takeOverNative(View target) {
            if (input != target || !nativeOwned) {
                clear();
                input = target;
                windowToken = target.getWindowToken();
                originalWillNotDraw = target.willNotDraw();
                nativeOwned = true;
            }
            if (!target.willNotDraw()) {
                target.setWillNotDraw(true);
                target.invalidate();
            }
        }

        /** {@code target} is this pass's {@link #navigationInput} result for {@code root}. */
        boolean update(View root, View target, Drawable theme, int radiusPx) {
            if (nativeOwned) clear();
            try {
                if (target == null || !supportsTint(theme)) {
                    clear();
                    return false;
                }
                android.content.res.ColorStateList nextColor = theme instanceof GradientDrawable g
                        ? g.getColor() : null;
                nextBounds.set(0, target.getHeight() - target.getPaddingBottom(),
                        target.getWidth(), target.getHeight());
                if (input != target || source != theme || movedToAnotherWindow(target, windowToken)) {
                    clear();
                    Drawable nextTint = theme.getConstantState().newDrawable().mutate();
                    if (nextTint instanceof GradientDrawable g) {
                        g.setCornerRadii(null);
                        g.setCornerRadius(0);
                    }
                    Drawable nextBlur = (Drawable) createBackgroundBlurDrawable(target,
                            radiusPx, GboardFrostedGlassShape.rectangle(nextBounds));
                    if (nextBlur == null) return false;
                    input = target;
                    windowToken = target.getWindowToken();
                    originalWillNotDraw = target.willNotDraw();
                    source = theme;
                    tint = nextTint;
                    blur = nextBlur;
                    // BackgroundBlurDrawable cuts a transparent hole for the compositor.
                    // Draw the tint after that hole, as the keyboard's child surfaces do.
                    GboardFrostedGlassLayerDrawable layers = new GboardFrostedGlassLayerDrawable(
                            new Drawable[]{blur, tint}, blur);
                    layers.setBlurFailureListener(blurFailureListener);
                    surface = layers;
                    surface.setBounds(nextBounds);
                    bounds.set(nextBounds);
                    radius = radiusPx;
                    target.getOverlay().add(surface);
                }
                // InputView.a() can re-enable its stock opaque nav paint after a
                // palette/inset refresh. Reassert ownership before each glass draw.
                if (!target.willNotDraw()) target.setWillNotDraw(true);
                if (theme instanceof GradientDrawable && !java.util.Objects.equals(color, nextColor)) {
                    ((GradientDrawable) tint).setColor(nextColor);
                    color = nextColor;
                } else if (theme instanceof ColorDrawable c
                        && ((ColorDrawable) tint).getColor() != c.getColor()) {
                    ((ColorDrawable) tint).setColor(c.getColor());
                }
                if (tint.getAlpha() != theme.getAlpha()) setSurfaceAlpha(tint, theme.getAlpha());
                // ConstantState does not retain the live filter applied by Gboard's
                // theme renderer; base RGB alone can differ from the visible panel.
                if (tint.getColorFilter() != theme.getColorFilter()) tint.setColorFilter(theme.getColorFilter());
                if (tint.isStateful()) {
                    // View returns the same array until its drawable state is refreshed.
                    int[] nextState = root.getDrawableState();
                    if (nextState != drawableState) {
                        tint.setState(nextState);
                        drawableState = nextState;
                    }
                }
                if (!bounds.equals(nextBounds)) {
                    surface.setBounds(nextBounds);
                    bounds.set(nextBounds);
                }
                if (radius != radiusPx) {
                    configureBlurDrawable(blur, radiusPx,
                            GboardFrostedGlassShape.rectangle(nextBounds));
                    radius = radiusPx;
                }
                return true;
            } catch (Throwable ignored) {
                // If this backend cannot blur a separate strip, leave stock navigation intact.
                clear();
                return false;
            }
        }

        /** Why the last {@link #navigationInput} call returned null (UI thread only). */
        static String rejectReason;

        private static View navigationInput(View root, int[] rootLocation, int[] inputLocation) {
            return navigationInput(root, rootLocation, inputLocation, null);
        }

        private static View navigationInput(View root, int[] rootLocation, int[] inputLocation, View ownedPanel) {
            View input = navigationInputOrNull(root, rootLocation, inputLocation, ownedPanel);
            if (input != null) rejectReason = null;
            return input;
        }

        private static View navigationInputOrNull(View root, int[] rootLocation, int[] inputLocation, View ownedPanel) {
            if (root == null || !KEYBOARD_ROOT_TAG.equals(root.getTag())) {
                rejectReason = "not the docked keyboard root";
                return null;
            }
            android.view.ViewParent parent = root.getParent();
            while (parent instanceof View view) {
                if (view.getClass().getName().equals(
                        "com.google.android.libraries.inputmethod.inputview.InputView")) {
                    int padding = view.getPaddingBottom();
                    if (padding <= 0 || padding >= view.getHeight() || view.getBackground() != null) {
                        rejectReason = "InputView padding=" + padding + " height=" + view.getHeight()
                                + " background=" + (view.getBackground() != null);
                        return null;
                    }
                    root.getLocationInWindow(rootLocation);
                    view.getLocationInWindow(inputLocation);
                    // One-handed and other narrow panels sit inside the full-width strip.
                    int left = rootLocation[0] - inputLocation[0];
                    if (left < 0 || left + root.getWidth() > view.getWidth()) {
                        rejectReason = "root outside InputView: left=" + left
                                + " width=" + root.getWidth() + "/" + view.getWidth();
                        return null;
                    }
                    if (rootLocation[1] - inputLocation[1] + root.getHeight()
                            != view.getHeight() - padding) {
                        rejectReason = "root not adjacent: rootY=" + rootLocation[1]
                                + " inputY=" + inputLocation[1] + " rootH=" + root.getHeight()
                                + " inputH=" + view.getHeight() + " padding=" + padding;
                        return null;
                    }
                    // Do not place an overlay over OEM navigation controls inside this View.
                    android.view.ViewGroup group = (android.view.ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child == ownedPanel) continue;
                        if (child.getVisibility() == View.VISIBLE && child.getHeight() > 0
                                && child.getBottom() > view.getHeight() - padding) {
                            rejectReason = "child in nav padding: " + child.getClass().getName()
                                    + " bottom=" + child.getBottom();
                            return null;
                        }
                    }
                    return view;
                }
                parent = view.getParent();
            }
            rejectReason = "no InputView ancestor";
            return null;
        }

        /** True when a docked keyboard's strip is the system-drawn Window navigation color. */
        static boolean usesWindowStrip(View root) {
            if (Build.VERSION.SDK_INT >= STOCK_STRIP_SDK || root == null
                    || !KEYBOARD_ROOT_TAG.equals(root.getTag())) {
                return false;
            }
            android.view.ViewParent parent = root.getParent();
            while (parent instanceof View view) {
                if (view.getClass().getName().equals(
                        "com.google.android.libraries.inputmethod.inputview.InputView")) {
                    return view.getPaddingBottom() == 0;
                }
                parent = view.getParent();
            }
            return false;
        }

        void clear() {
            View target = input;
            LayerDrawable oldSurface = surface;
            Drawable oldBlur = blur;
            boolean restoreWillNotDraw = originalWillNotDraw;
            input = null;
            windowToken = null;
            nativeOwned = false;
            source = null;
            tint = null;
            blur = null;
            surface = null;
            color = null;
            drawableState = null;
            if (target != null) {
                cleanupStep(() -> {
                    if (oldSurface != null) target.getOverlay().remove(oldSurface);
                });
                cleanupStep(() -> target.setWillNotDraw(restoreWillNotDraw));
                cleanupStep(target::invalidate);
            }
            if (oldBlur != null) cleanupStep(() -> oldBlur.setVisible(false, false));
        }
    }

    private static final class State {
        final GboardMiGlassBackend.Session miGlass = new GboardMiGlassBackend.Session();
        final GboardMiGlassToolbarInset toolbarInset = new GboardMiGlassToolbarInset();
        final GboardMiuixGlassEdge.Keys miuixKeys = new GboardMiuixGlassEdge.Keys();
        int miuixKeyStrength;
        boolean miuixDark;
        float[] roundedRadiiDp;
        final NativeGlassPanel nativePanel = new NativeGlassPanel();
        final GboardMiGlassOemPanel oemPanel = new GboardMiGlassOemPanel();
        final GboardMiGlassOemPopup popupPaint = new GboardMiGlassOemPopup();
        boolean lastGlassDark;
        final int[] toolbarDp=new int[5];
        int lightTint,darkTint;
        long popupSince;
        long clipboardPendingSince;
        boolean clipboardRejected;
        String observedOemPopup;
        String suspendedReason;
        Runnable oemPopupWatch;
        View oemPopupWatchHost;
        boolean nativeNavStylingRejected;
        final NavigationSurface navigation = new NavigationSurface();
        final Drawable originalBackground;
        final int originalWidth;
        final int originalHeight;
        final int originalGravity;
        boolean applied;
        boolean settingsLoaded;
        boolean glassEnabled, matchBottomColor, colorOnly, geometryOwned;
        boolean navigationEnabled = true;
        boolean navigationJoined;
        int radiusPx;
        int customOpacity;
        int customKeyOpacity = -1;
        int localRadiusPx;
        GboardFrostedGlassShape localShape;
        GboardFrostedGlassShape windowShape;
        View windowBlurRoot;
        int windowRadiusPx;
        View localRenderRoot;
        ViewTreeObserver preDrawTree;
        ViewTreeObserver.OnPreDrawListener preDrawObserver;
        View localBlurView;
        Object localRenderNode;
        Object localBlurDrawable;
        Object localBlurWindowToken;
        Drawable localOriginalBackground;
        Drawable localCombinedBackground;
        boolean windowBackgroundChanged;
        boolean windowBlurApplied;
        Drawable originalWindowBackground;
        final Map<View, LayoutSnapshot> originalLayouts = new IdentityHashMap<>();
        View observedDecor;
        final Map<Drawable, SurfaceAlpha> originalSurfaceAlphas = new IdentityHashMap<>();
        final Map<Drawable, SurfaceAlpha> originalKeyAlphas = new IdentityHashMap<>();
        long layoutGeneration;
        boolean decorLayoutObserverInstalled;
        View.OnLayoutChangeListener decorLayoutObserver;
        long settingsLoadedAt;
        // Set by the last apply pass; a layout schedules fallbacks only while not ready.
        boolean ready;
        Runnable fallback;
        View fallbackHost;
        boolean blurCommitPending;
        Runnable blurCommitRedraw;
        View blurCommitRedrawHost;
        // Apply-pass bookkeeping: each pre-draw/show/layout fallback is one pass.
        long pass;
        boolean structureDirty = true;
        long structurePass = -1;
        long targetsPass = -1;
        final List<Target> targets = new ArrayList<>();
        View targetsRoot;
        int targetsRootChildCount = -1;
        View rootCache;
        Object rootCacheTag;
        long navPass = -1;
        View navRoot;
        Drawable navOriginal;
        View navInput;
        Drawable navTint;
        // null: not yet reconciled with the Window navigation styling in this session.
        Boolean seamlessGlass;
        // >= 0: the Window navigation color carries this alpha instead of an overlay strip.
        int seamlessWindowAlpha = -1;
        boolean blurDrawFailureCounted;
        String navReason = "";
        boolean hiding;
        Runnable hideRestore;
        View hideRestoreHost;
        final int[] location = new int[2];
        final int[] inputLocation = new int[2];

        State(Window window) {
            WindowManager.LayoutParams attributes = window.getAttributes();
            originalBackground = window.getDecorView() == null
                    ? null : window.getDecorView().getBackground();
            originalWidth = attributes == null
                    ? WindowManager.LayoutParams.MATCH_PARENT : attributes.width;
            originalHeight = attributes == null
                    ? WindowManager.LayoutParams.MATCH_PARENT : attributes.height;
            originalGravity = attributes == null ? Gravity.NO_GRAVITY : attributes.gravity;
        }
    }

    private static void restoreKeyboardLayout(State state) {
        for (Map.Entry<View, LayoutSnapshot> entry : state.originalLayouts.entrySet()) {
            View view = entry.getKey();
            LayoutSnapshot snapshot = entry.getValue();
            cleanupStep(() -> {
                ViewGroup.LayoutParams params = view.getLayoutParams();
                if (params == null) return;
                params.height = snapshot.height;
                if (params instanceof android.widget.FrameLayout.LayoutParams frame
                        && snapshot.frameGravity != null) {
                    frame.gravity = snapshot.frameGravity;
                }
                view.setLayoutParams(params);
            });
        }
        state.originalLayouts.clear();
    }

    private static final class LayoutSnapshot {
        final int height;
        final Integer frameGravity;

        LayoutSnapshot(View view) {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            height = params == null ? ViewGroup.LayoutParams.WRAP_CONTENT : params.height;
            frameGravity = params instanceof android.widget.FrameLayout.LayoutParams frame
                    ? frame.gravity : null;
        }
    }

}
