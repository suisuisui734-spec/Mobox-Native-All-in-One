package com.suisuisui.moboxnative;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class WineProcessSupervisorTest {
    @Test public void buildsBox64WineCommandForContainerExecutable() {
        List<String> command=WineProcessSupervisor.buildGuestCommand(
                "/container/games/selected-game.exe");
        assertEquals("/usr/local/bin/box64",command.get(0));
        assertEquals("/wine-rootfs/usr/lib/wine/wine64",command.get(1));
        assertEquals("/container/games/selected-game.exe",command.get(2));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsExecutableOutsideContainer() {
        WineProcessSupervisor.buildGuestCommand("/tmp/selected-game.exe");
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsContainerPathTraversal() {
        WineProcessSupervisor.buildGuestCommand("/container/../outside.exe");
    }

    @Test public void processEnvironmentReceivesSelectedBox64PresetAndCustomOverrides() {
        ContainerConfig config = new ContainerConfig("12345678-1234-1234-1234-123456789abc",
                "Game", "", "auto", 1280, 720)
                .withBox64Preset(Box64PresetConfig.PERFORMANCE)
                .withEnvironmentVariables("MESA_EXTENSION_MAX_YEAR=2003\nBOX64_DYNAREC_BIGBLOCK=1");
        java.util.Map<String, String> environment = new java.util.HashMap<>();
        WineProcessSupervisor.applyContainerSettings(environment, config);
        assertEquals("1", environment.get("BOX64_DYNAREC"));
        assertEquals("512", environment.get("BOX64_DYNAREC_FORWARD"));
        assertEquals("1", environment.get("BOX64_DYNAREC_BIGBLOCK"));
        assertEquals("2003", environment.get("MESA_EXTENSION_MAX_YEAR"));
    }

    @Test public void wined3dProfileForcesWineBuiltinDirect3dDlls() {
        ContainerConfig config = new ContainerConfig("12345678-1234-1234-1234-123456789abc",
                "Game", "", "wined3d", 1280, 720);
        java.util.Map<String, String> environment = new java.util.HashMap<>();
        WineProcessSupervisor.applyContainerSettings(environment, config);
        assertEquals("d3d8,d3d9,d3d10,d3d10core,d3d11,d3d12,d3d12core,dxgi=b",
                environment.get("WINEDLLOVERRIDES"));
    }

    @Test public void automaticGraphicsProfilePreservesCustomDllOverrides() {
        ContainerConfig config = new ContainerConfig("12345678-1234-1234-1234-123456789abc",
                "Game", "", "auto", 1280, 720)
                .withEnvironmentVariables("WINEDLLOVERRIDES=d3d11=n");
        java.util.Map<String, String> environment = new java.util.HashMap<>();
        WineProcessSupervisor.applyContainerSettings(environment, config);
        assertEquals("d3d11=n", environment.get("WINEDLLOVERRIDES"));
    }

    @Test public void wined3dProfileTakesPriorityOverCustomDllOverrides() {
        ContainerConfig config = new ContainerConfig("12345678-1234-1234-1234-123456789abc",
                "Game", "", "wined3d", 1280, 720)
                .withEnvironmentVariables("WINEDLLOVERRIDES=d3d11=n");
        java.util.Map<String, String> environment = new java.util.HashMap<>();
        WineProcessSupervisor.applyContainerSettings(environment, config);
        assertEquals("d3d8,d3d9,d3d10,d3d10core,d3d11,d3d12,d3d12core,dxgi=b",
                environment.get("WINEDLLOVERRIDES"));
    }

    @Test public void automaticGraphicsProfileDoesNotForceDllOverrides() {
        ContainerConfig config = new ContainerConfig("12345678-1234-1234-1234-123456789abc",
                "Game", "", "auto", 1280, 720);
        java.util.Map<String, String> environment = new java.util.HashMap<>();
        WineProcessSupervisor.applyContainerSettings(environment, config);
        assertFalse(environment.containsKey("WINEDLLOVERRIDES"));
    }

    @Test public void winebootUsesItsDedicatedWineCommandAlias() {
        List<String> command = WineProcessSupervisor.buildGuestCommand(
                java.util.Arrays.asList("wineboot", "-u"));
        assertEquals("/usr/local/bin/box64", command.get(0));
        assertEquals("/wine-rootfs/usr/lib/wine/wine64", command.get(1));
        assertEquals("/wine-rootfs/usr/lib/wine/x86_64-windows/wineboot.exe", command.get(2));
        assertEquals("-u", command.get(3));
    }

    @Test public void normalWineLaunchStillUsesWine64Loader() {
        List<String> command = WineProcessSupervisor.buildGuestCommand(
                java.util.Collections.singletonList("/container/games/game.exe"));
        assertEquals("/wine-rootfs/usr/lib/wine/wine64", command.get(1));
        assertEquals("/container/games/game.exe", command.get(2));
    }

    @Test public void gameRunsFromItsInstallDirectory() {
        assertEquals("/container/games/Example",
                WineProcessSupervisor.guestWorkingDirectoryFor("games/Example/game.exe"));
        assertEquals("/container",
                WineProcessSupervisor.guestWorkingDirectoryFor("setup.exe"));
    }

    @Test(expected=SecurityException.class)
    public void rejectsRelativeParentTraversalForWorkingDirectory() {
        WineProcessSupervisor.guestWorkingDirectoryFor("games/../outside/game.exe");
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsAbsoluteWorkingDirectoryPath() {
        WineProcessSupervisor.guestWorkingDirectoryFor("/tmp/game.exe");
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsNonExeWorkingDirectoryPath() {
        WineProcessSupervisor.guestWorkingDirectoryFor("games/game.dll");
    }
}
