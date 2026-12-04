package com.suisuisui.moboxnative;

import org.junit.Test;
import static org.junit.Assert.*;

public class GraphicsCompatibilityTest {
    @Test public void reportsPositivePhysicalDeviceCount() {
        assertTrue(GraphicsCompatibility.hasEnumeratedPhysicalDevice(
                "Vulkan physical devices: 1\nGPU[0]: Mali-G57"));
        assertTrue(GraphicsCompatibility.hasEnumeratedPhysicalDevice(
                "Vulkan physical devices: 2"));
    }

    @Test public void rejectsZeroPhysicalDevices() {
        assertFalse(GraphicsCompatibility.hasEnumeratedPhysicalDevice(
                "Vulkan physical devices: 0"));
    }

    @Test public void readsFirstGpuFieldsWithoutLosingVersionInformation() {
        String probe = "Vulkan physical devices: 1\n"
                + "GPU[0]: Mali-G57; type=integrated; api=1.3.280; driver=1.2.3; "
                + "swapchain_extension=yes; maintenance5_extension=yes";
        assertEquals("1.3.280", GraphicsCompatibility.firstGpuField(probe, "api"));
        assertEquals("yes", GraphicsCompatibility.firstGpuField(probe, "swapchain_extension"));
        assertTrue(GraphicsCompatibility.firstGpuFlag(probe, "maintenance5_extension"));
    }

    @Test public void evaluatesDxvkAndVkd3dHostOnlyRequirementMarkers() {
        String probe = "Vulkan physical devices: 1\n"
                + "GPU[0]: Mali-G57; api=1.3.280; maintenance5_extension=yes; "
                + "descriptor_indexing_api_or_extension=yes; robustness2_extension=yes; push_descriptor_extension=yes";
        assertTrue(GraphicsCompatibility.hasDxvk27HostFloor(probe));
        assertFalse(GraphicsCompatibility.hasDxvk3HostApiFloor(probe));
        assertTrue(GraphicsCompatibility.hasVkd3dHostExtensionMarkers(probe));
    }

    @Test public void acceptsPromotedMaintenance5OnVulkan14() {
        String probe = "Vulkan physical devices: 1\n"
                + "GPU[0]: Mali-G57; api=1.4.0; maintenance5_extension=no";
        assertTrue(GraphicsCompatibility.hasDxvk27HostFloor(probe));
        assertTrue(GraphicsCompatibility.hasDxvk3HostApiFloor(probe));
    }

    @Test public void rejectsInsufficientOrIncompleteGraphicsRequirementMarkers() {
        String vulkan11 = "Vulkan physical devices: 1\n"
                + "GPU[0]: Mali-G57; api=1.1.128; maintenance5_extension=no; "
                + "descriptor_indexing_api_or_extension=no; robustness2_extension=no; push_descriptor_extension=no";
        assertFalse(GraphicsCompatibility.hasDxvk27HostFloor(vulkan11));
        assertFalse(GraphicsCompatibility.hasDxvk3HostApiFloor(vulkan11));
        assertFalse(GraphicsCompatibility.hasVkd3dHostExtensionMarkers(vulkan11));
        assertFalse(GraphicsCompatibility.isVulkanAtLeast("unknown", 1, 1));
        assertFalse(GraphicsCompatibility.isVulkanAtLeast("1.2.0", 1, 3));
        assertTrue(GraphicsCompatibility.isVulkanAtLeast("1.4.0", 1, 3));
    }

    @Test public void rejectsMalformedOrUnavailableProbe() {
        assertFalse(GraphicsCompatibility.hasEnumeratedPhysicalDevice(null));
        assertFalse(GraphicsCompatibility.hasEnumeratedPhysicalDevice(""));
        assertFalse(GraphicsCompatibility.hasEnumeratedPhysicalDevice(
                "Native diagnostics bridge unavailable"));
        assertFalse(GraphicsCompatibility.hasEnumeratedPhysicalDevice(
                "Vulkan physical devices: unknown"));
    }
}
