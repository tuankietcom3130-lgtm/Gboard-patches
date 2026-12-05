/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;

import android.content.Context;
import android.os.Build;
import android.os.UserManager;
import android.util.AtomicFile;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

/** Local-only diagnostic for the render backend, not keyboard input or editor data. */
final class GboardMiGlassStatus {
    static final String TAG = "GboardMiuixGlass26";
    static final String BUILD = "Miuix Glass Test 26";
    private static final String FILE = "miuix-glass-test26-status.txt";
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();
    private static String last;

    private GboardMiGlassStatus() {}

    static synchronized void report(Context context, String state) {
        try {
            if (context == null || state == null || state.equals(last)) return;
            UserManager users = context.getSystemService(UserManager.class);
            if (users == null || !users.isUserUnlocked()) return;
            Context app = context.getApplicationContext();
            if (app == null) app = context;
            final Context storage = app;
            last = state;
            Log.i(TAG, state);
            WRITER.execute(() -> write(storage, state));
        } catch (Throwable failure) {
            // Diagnostics must not change IME behavior.
        }
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), FILE));
    }

    private static void write(Context context, String state) {
        try {
            AtomicFile target = file(context);
            FileOutputStream stream = target.startWrite();
            try {
                stream.write(state.getBytes(StandardCharsets.UTF_8));
                target.finishWrite(stream);
            } catch (Throwable failure) {
                target.failWrite(stream);
            }
        } catch (Throwable ignored) {}
    }

    static String read(Context context) {
        try {
            return new String(file(context).readFully(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return "No IME report yet. Enable Frosted Glass, open the keyboard, then return here.";
        }
    }

    static String reason(Throwable failure) {
        Throwable cause = failure.getCause();
        if (cause == null) cause = failure;
        String message = cause.getMessage();
        return cause.getClass().getSimpleName()
                + (message == null ? "" : ": " + message.substring(0, Math.min(180, message.length())));
    }

    /** Read-only probe. View.getMiSupportedMaterialTypes is independent of attachment on the target ROM. */
    static String probe(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return "Android API below 31";
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
            Method method = View.class.getDeclaredMethod("getMiSupportedMaterialTypes", String.class);
            method.setAccessible(true);
            String pkg = context.getPackageName();
            View probe = new View(context);
            int mask = (Integer) method.invoke(probe, pkg);
            Method passMethod = View.class.getDeclaredMethod("isPassWindowBlurWhitelisted", String.class);
            passMethod.setAccessible(true);
            boolean pass = Boolean.TRUE.equals(passMethod.invoke(probe, pkg));
            WindowManager manager = context.getSystemService(WindowManager.class);
            boolean cross = manager != null && manager.isCrossWindowBlurEnabled();
            return pkg + "\nmask=0x" + Integer.toHexString(mask)
                    + " | MiGlass " + ((mask & 8) != 0 ? "allowed" : "not allowed")
                    + " | pass_blur=" + pass + " | cross-window blur=" + cross
                    + "\nAdaptive native tone mapping: " + (GboardMiGlassAdaptive.supported(Build.VERSION.SDK_INT)?"Android 37 inverse-tone shader; no sampling permission needed":"stock; shader ABI not verified");
        } catch (Throwable failure) {
            return "Material probe unavailable: " + reason(failure);
        }
    }
}
