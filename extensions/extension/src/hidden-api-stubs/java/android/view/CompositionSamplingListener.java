package android.view;
import java.util.concurrent.Executor;
/** Compile-only signature. Never include in extension dex. */
public abstract class CompositionSamplingListener {
    public CompositionSamplingListener(Executor executor){throw new UnsupportedOperationException();}
    public abstract void onSampleCollected(float medianLuma);
}
