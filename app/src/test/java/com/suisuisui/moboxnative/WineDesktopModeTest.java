package com.suisuisui.moboxnative;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class WineDesktopModeTest {
    @Test public void buildsExplorerShellDesktopAtContainerResolution() {
        List<String> args = WineDesktopMode.buildArguments(1280, 720);
        assertEquals("explorer", args.get(0));
        assertEquals("/desktop=shell,1280x720", args.get(1));
        assertEquals(2, args.size());
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsDesktopResolutionBelowMinimumWidth() {
        WineDesktopMode.buildArguments(320, 720);
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsDesktopResolutionAboveMaximumHeight() {
        WineDesktopMode.buildArguments(1280, 3000);
    }
}
