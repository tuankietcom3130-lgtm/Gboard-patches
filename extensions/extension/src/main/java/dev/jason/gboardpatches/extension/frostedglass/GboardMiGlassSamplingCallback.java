/* SPDX-License-Identifier: GPL-3.0-or-later */
package dev.jason.gboardpatches.extension.frostedglass;
import android.view.CompositionSamplingListener;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
/** Instantiated only when normal permission and stop-layer checks pass. */
final class GboardMiGlassSamplingCallback extends CompositionSamplingListener {
    private final Consumer<Float> callback;
    GboardMiGlassSamplingCallback(Executor executor,Consumer<Float> callback){super(executor);this.callback=callback;}
    @Override public void onSampleCollected(float luma){callback.accept(luma);}
}
