package com.suisuisui.moboxnative;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class ProcessTreeTerminatorTest {
    @Test public void parsesChildPidList() {
        assertEquals(Arrays.asList(123, 456, 789),
                ProcessTreeTerminator.parseChildPids("123 456\n789\n"));
    }

    @Test public void ignoresInvalidAndDuplicatePidTokens() {
        assertEquals(Arrays.asList(23, 42),
                ProcessTreeTerminator.parseChildPids("23 nope 0 -1 42 23 999999999999"));
    }

    @Test public void handlesEmptyChildList() {
        assertEquals(Collections.emptyList(), ProcessTreeTerminator.parseChildPids(""));
        assertEquals(Collections.emptyList(), ProcessTreeTerminator.parseChildPids(null));
    }

    @Test public void parsesNullSeparatedAndroidCommandLine() {
        byte[] command = new byte[]{
                '/', 's', 'y', 's', 't', 'e', 'm', '/', 'b', 'i', 'n', '/', 's', 'h', 0,
                '-', 'c', 0, 'e', 'c', 'h', 'o', 0
        };
        assertEquals(Arrays.asList("/system/bin/sh", "-c", "echo"),
                TrackedProcessLauncher.parseCommandLine(command));
    }
}
