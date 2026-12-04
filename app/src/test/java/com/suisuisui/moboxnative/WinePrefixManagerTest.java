package com.suisuisui.moboxnative;

import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class WinePrefixManagerTest {
    private File completePrefix() throws Exception {
        File prefix = Files.createTempDirectory("mobox-prefix").toFile();
        for (String hive : new String[] {"system.reg", "user.reg", "userdef.reg"}) {
            Files.write(new File(prefix, hive).toPath(), "WINE REGISTRY Version 2\n".getBytes("UTF-8"));
        }
        File windows = new File(prefix, "drive_c/windows");
        assertTrue(windows.mkdirs());
        return prefix;
    }

    @Test public void newOrPartialPrefixIsNotReady() throws Exception {
        File prefix = Files.createTempDirectory("mobox-prefix-empty").toFile();
        assertFalse(WinePrefixManager.hasInitializedPrefixLayout(prefix));
        assertFalse(WinePrefixManager.hasValidReadyMarker(prefix));
    }

    @Test public void allRegistryHivesAndWindowsDirectoryAreRequired() throws Exception {
        File prefix = completePrefix();
        assertTrue(WinePrefixManager.hasInitializedPrefixLayout(prefix));
        assertTrue(new File(prefix, "userdef.reg").delete());
        assertFalse(WinePrefixManager.hasInitializedPrefixLayout(prefix));
    }

    @Test public void markerIsWrittenOnlyForCompletePrefix() throws Exception {
        File prefix = completePrefix();
        assertFalse(WinePrefixManager.hasValidReadyMarker(prefix));
        WinePrefixManager.markReadyForNativeInitializer(prefix);
        assertTrue(WinePrefixManager.hasValidReadyMarker(prefix));
    }

    @Test public void staleOrForgedMarkerDoesNotMakePartialPrefixReady() throws Exception {
        File prefix = completePrefix();
        Files.write(new File(prefix, ".wine-prefix-ready").toPath(),
                "wine-prefix-v1\n".getBytes("UTF-8"));
        assertTrue(WinePrefixManager.hasValidReadyMarker(prefix));
        assertTrue(new File(prefix, "system.reg").delete());
        assertFalse(WinePrefixManager.hasValidReadyMarker(prefix));
    }

    @Test public void markerMustMatchExpectedVersion() throws Exception {
        File prefix = completePrefix();
        Files.write(new File(prefix, ".wine-prefix-ready").toPath(),
                "wine-prefix-v0\n".getBytes("UTF-8"));
        assertFalse(WinePrefixManager.hasValidReadyMarker(prefix));
    }
}
