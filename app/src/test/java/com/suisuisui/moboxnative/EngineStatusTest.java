package com.suisuisui.moboxnative;

import org.junit.Test;
import static org.junit.Assert.*;

public class EngineStatusTest {
    @Test public void javaLaunchPipelineDoesNotRequireOptionalJniBridge() {
        EngineStatus.Report report = new EngineStatus.Report(
                false, true, true, true, true, true, "Java launch prerequisites are present");
        assertTrue(report.ready());
        assertFalse(report.bridgePresent);
    }

    @Test public void incompleteRuntimeBlocksLaunchPreflight() {
        assertFalse(new EngineStatus.Report(
                false, false, true, true, true, true, "PRoot missing").ready());
        assertFalse(new EngineStatus.Report(
                false, true, false, true, true, true, "Box64 missing").ready());
        assertFalse(new EngineStatus.Report(
                false, true, true, false, true, true, "Wine missing").ready());
        assertFalse(new EngineStatus.Report(
                false, true, true, true, false, true, "Wineboot missing").ready());
        assertFalse(new EngineStatus.Report(
                false, true, true, true, true, false, "root filesystem missing").ready());
    }

    @Test public void diagnosticsBridgeAloneNeverMeansEngineReady() {
        EngineStatus.Report report = new EngineStatus.Report(
                true, false, false, false, false, false, "diagnostics only");
        assertFalse(report.ready());
    }

    @Test public void completeRuntimeCanAttemptLaunchWithOrWithoutDiagnostics() {
        assertTrue(new EngineStatus.Report(
                true, true, true, true, true, true, "runtime files present").ready());
        assertTrue(new EngineStatus.Report(
                false, true, true, true, true, true, "runtime files present").ready());
    }
}
