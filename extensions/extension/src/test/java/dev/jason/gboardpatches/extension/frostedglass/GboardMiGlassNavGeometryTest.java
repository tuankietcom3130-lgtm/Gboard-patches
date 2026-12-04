package dev.jason.gboardpatches.extension.frostedglass;

import org.junit.Test;
import static org.junit.Assert.*;

public class GboardMiGlassNavGeometryTest {
    @Test public void admitsExactDockedRootAndPadding() {
        assertTrue(GboardFrostedGlassRuntime.isNativeNavGeometry(0, 0, 1280, 829, 1280, 881, 52));
        assertTrue(GboardFrostedGlassRuntime.isNativeNavGeometry(0, 1499, 1280, 923, 1280, 2474, 52));
        assertFalse(GboardFrostedGlassRuntime.isNativeNavGeometry(0, 1498, 1280, 923, 1280, 2474, 52));
    }
    @Test public void rejectsFloatingNarrowAndNonAdjacentRoots() {
        assertFalse(GboardFrostedGlassRuntime.isNativeNavGeometry(20, 0, 1000, 829, 1280, 881, 52));
        assertFalse(GboardFrostedGlassRuntime.isNativeNavGeometry(0, 2, 1280, 829, 1280, 881, 52));
        assertFalse(GboardFrostedGlassRuntime.isNativeNavGeometry(0, 0, 1280, 820, 1280, 881, 52));
        assertFalse(GboardFrostedGlassRuntime.isNativeNavGeometry(0, 0, 1280, 829, 1280, 829, 0));
    }
}
