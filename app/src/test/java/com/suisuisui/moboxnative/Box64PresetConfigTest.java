package com.suisuisui.moboxnative;

import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.*;

public class Box64PresetConfigTest {
    @Test public void exposesFourSupportedPresets() {
        assertArrayEquals(new String[]{"STABILITY", "CONSERVATIVE", "INTERMEDIATE", "PERFORMANCE"},
                Box64PresetConfig.ids());
    }

    @Test public void stabilityPresetDisablesAggressiveDynarecShortcuts() {
        Map<String, String> env = Box64PresetConfig.environmentFor(Box64PresetConfig.STABILITY);
        assertEquals("0", env.get("BOX64_DYNAREC_BIGBLOCK"));
        assertEquals("2", env.get("BOX64_DYNAREC_STRONGMEM"));
        assertEquals("0", env.get("BOX64_DYNAREC_FASTNAN"));
        assertEquals("0", env.get("BOX64_DYNAREC_WAIT"));
    }

    @Test public void performancePresetEnablesHighThroughputDynarecValues() {
        Map<String, String> env = Box64PresetConfig.environmentFor(Box64PresetConfig.PERFORMANCE);
        assertEquals("3", env.get("BOX64_DYNAREC_BIGBLOCK"));
        assertEquals("512", env.get("BOX64_DYNAREC_FORWARD"));
        assertEquals("1", env.get("BOX64_DYNAREC_CALLRET"));
        assertEquals("1", env.get("BOX64_DYNAREC_NATIVEFLAGS"));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsUnknownPreset() {
        Box64PresetConfig.environmentFor("UNSAFE_OR_UNKNOWN");
    }
}
