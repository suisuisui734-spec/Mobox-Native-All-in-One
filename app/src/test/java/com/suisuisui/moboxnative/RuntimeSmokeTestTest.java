package com.suisuisui.moboxnative;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class RuntimeSmokeTestTest {
    @Test public void prootSmokeChecksExpectedGuestLayout() {
        List<String> command = RuntimeSmokeTest.prootSmokeCommand();
        assertEquals("/bin/sh", command.get(0));
        assertEquals("-c", command.get(1));
        assertTrue(command.get(2).contains("/usr/local/bin/box64"));
        assertTrue(command.get(2).contains("/wine-rootfs/usr/lib/wine/wine64"));
    }

    @Test public void box64SmokeUsesNativeGuestBinary() {
        List<String> command = RuntimeSmokeTest.box64SmokeCommand();
        assertEquals("/usr/local/bin/box64", command.get(0));
        assertEquals("--version", command.get(1));
    }

    @Test public void wineSmokeRunsThroughBox64() {
        List<String> command = RuntimeSmokeTest.wineSmokeCommand();
        assertEquals("/usr/local/bin/box64", command.get(0));
        assertEquals("/wine-rootfs/usr/lib/wine/wine64", command.get(1));
        assertEquals("--version", command.get(2));
    }

    @Test public void smokeStagesRequireExpectedOutputMarkers() {
        assertTrue(RuntimeSmokeTest.outputMatchesExpected(
                "proot-smoke", "Mobox Native PRoot smoke test OK"));
        assertTrue(RuntimeSmokeTest.outputMatchesExpected(
                "box64-version", "Box64 with Dynarec v0.3.2"));
        assertTrue(RuntimeSmokeTest.outputMatchesExpected(
                "wine-version", "wine-11.0"));
    }

    @Test public void smokeStagesRejectUnrelatedSuccessfulOutput() {
        assertFalse(RuntimeSmokeTest.outputMatchesExpected("proot-smoke", "error: missing binary"));
        assertFalse(RuntimeSmokeTest.outputMatchesExpected("box64-version", "command completed"));
        assertFalse(RuntimeSmokeTest.outputMatchesExpected("wine-version", "wine-10.0"));
        assertFalse(RuntimeSmokeTest.outputMatchesExpected("unknown-stage", "anything"));
    }
}
