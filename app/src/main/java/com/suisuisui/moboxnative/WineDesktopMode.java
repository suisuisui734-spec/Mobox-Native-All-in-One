package com.suisuisui.moboxnative;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Builds the Wine Explorer virtual-desktop command for a container's saved resolution. */
public final class WineDesktopMode {
    private WineDesktopMode() {}

    public static List<String> buildArguments(int width, int height) {
        if (width < 640 || width > 3840 || height < 480 || height > 2160) {
            throw new IllegalArgumentException("Desktop resolution is outside supported limits");
        }
        return Collections.unmodifiableList(Arrays.asList(
                "explorer",
                "/desktop=shell," + width + "x" + height
        ));
    }
}
