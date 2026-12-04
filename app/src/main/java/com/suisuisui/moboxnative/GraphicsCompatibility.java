package com.suisuisui.moboxnative;

import android.content.Context;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageManager;

/**
 * Reports Android host Vulkan/OpenGL ES capabilities and selected Vulkan extension visibility.
 * Host capability checks do not prove that a guest x86_64 Vulkan loader can use the device.
 */
public final class GraphicsCompatibility {
    private GraphicsCompatibility() {}

    public static final class Report {
        public final boolean vulkanDeclared;
        public final boolean vulkanDeviceEnumerated;
        public final int hardwareLevel;
        public final int apiVersion;
        public final String hostVulkanApi;
        public final boolean dxvk27HostFloorObserved;
        public final boolean dxvk3HostApiFloorObserved;
        public final boolean vkd3dHostExtensionMarkersObserved;
        public final String nativeProbe;
        public final HostOpenGlesProbe.Result hostGles;
        public final String detail;

        Report(boolean declared, boolean enumerated, int level, int version,
               String hostVulkanApi, boolean dxvk27HostFloorObserved,
               boolean dxvk3HostApiFloorObserved, boolean vkd3dHostExtensionMarkersObserved,
               String nativeProbe, HostOpenGlesProbe.Result hostGles, String detail) {
            vulkanDeclared = declared;
            vulkanDeviceEnumerated = enumerated;
            hardwareLevel = level;
            apiVersion = version;
            this.hostVulkanApi = hostVulkanApi;
            this.dxvk27HostFloorObserved = dxvk27HostFloorObserved;
            this.dxvk3HostApiFloorObserved = dxvk3HostApiFloorObserved;
            this.vkd3dHostExtensionMarkersObserved = vkd3dHostExtensionMarkersObserved;
            this.nativeProbe = nativeProbe;
            this.hostGles = hostGles;
            this.detail = detail;
        }
    }

    private static int featureVersion(PackageManager pm, String featureName) {
        FeatureInfo[] features = pm.getSystemAvailableFeatures();
        if (features == null) return 0;
        for (FeatureInfo feature : features) {
            if (feature != null && featureName.equals(feature.name)) return feature.version;
        }
        return 0;
    }

    static boolean hasEnumeratedPhysicalDevice(String summary) {
        if (summary == null) return false;
        String firstLine = summary.split("\\R", 2)[0].trim();
        String prefix = "Vulkan physical devices:";
        if (!firstLine.startsWith(prefix)) return false;
        String countText = firstLine.substring(prefix.length()).trim();
        try {
            return Integer.parseInt(countText) > 0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    static String firstGpuField(String summary, String requestedField) {
        if (summary == null || requestedField == null || requestedField.isEmpty()) return "";
        String[] lines = summary.split("\\R");
        for (String line : lines) {
            if (!line.startsWith("GPU[0]:")) continue;
            String[] fields = line.split(";");
            for (String field : fields) {
                String item = field.trim();
                int equals = item.indexOf('=');
                if (equals > 0 && requestedField.equals(item.substring(0, equals).trim())) {
                    return item.substring(equals + 1).trim();
                }
            }
            return "";
        }
        return "";
    }

    static boolean firstGpuFlag(String summary, String requestedField) {
        return "yes".equalsIgnoreCase(firstGpuField(summary, requestedField));
    }

    static boolean isVulkanAtLeast(String version, int requiredMajor, int requiredMinor) {
        if (version == null || version.isEmpty()) return false;
        String[] parts = version.split("\\.");
        if (parts.length < 2) return false;
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            return major > requiredMajor || (major == requiredMajor && minor >= requiredMinor);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    static boolean hasDxvk27HostFloor(String summary) {
        String api = firstGpuField(summary, "api");
        return isVulkanAtLeast(api, 1, 4)
                || (isVulkanAtLeast(api, 1, 3)
                    && firstGpuFlag(summary, "maintenance5_extension"));
    }

    static boolean hasDxvk3HostApiFloor(String summary) {
        return isVulkanAtLeast(firstGpuField(summary, "api"), 1, 4);
    }

    static boolean hasVkd3dHostExtensionMarkers(String summary) {
        return isVulkanAtLeast(firstGpuField(summary, "api"), 1, 3)
                && firstGpuFlag(summary, "descriptor_indexing_api_or_extension")
                && firstGpuFlag(summary, "robustness2_extension")
                && firstGpuFlag(summary, "push_descriptor_extension");
    }

    public static Report inspect(Context context) {
        PackageManager pm = context.getPackageManager();
        boolean declared = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL);
        int level = featureVersion(pm, PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL);
        int version = featureVersion(pm, PackageManager.FEATURE_VULKAN_HARDWARE_VERSION);
        String probe = NativeEngine.vulkanSummary();
        boolean enumerated = hasEnumeratedPhysicalDevice(probe);
        String hostApi = firstGpuField(probe, "api");
        boolean dxvk27Floor = hasDxvk27HostFloor(probe);
        boolean dxvk3Floor = hasDxvk3HostApiFloor(probe);
        boolean vkd3dMarkers = hasVkd3dHostExtensionMarkers(probe);
        HostOpenGlesProbe.Result gles = HostOpenGlesProbe.inspect();

        StringBuilder vulkanDetail = new StringBuilder();
        if (enumerated) {
            vulkanDetail.append("Android host Vulkan enumerated a physical device. Host GPU API=")
                    .append(hostApi.isEmpty() ? "unknown" : hostApi)
                    .append("; swapchain=")
                    .append(firstGpuField(probe, "swapchain_extension"))
                    .append("; maintenance5=")
                    .append(firstGpuField(probe, "maintenance5_extension"))
                    .append("; descriptor_indexing_api_or_extension=")
                    .append(firstGpuField(probe, "descriptor_indexing_api_or_extension"))
                    .append("; robustness2=")
                    .append(firstGpuField(probe, "robustness2_extension"))
                    .append("; push_descriptor=")
                    .append(firstGpuField(probe, "push_descriptor_extension"))
                    .append(". ");
            vulkanDetail.append("Host-side DXVK 2.7 baseline markers: ")
                    .append(dxvk27Floor ? "observed" : "not observed")
                    .append("; DXVK 3.x Vulkan 1.4 API floor: ")
                    .append(dxvk3Floor ? "observed" : "not observed")
                    .append("; VKD3D-Proton extension markers: ")
                    .append(vkd3dMarkers ? "observed" : "not all observed")
                    .append(". These are host-side indicators only, not a compatibility certification. ");
            vulkanDetail.append(probe);
        } else if (declared) {
            vulkanDetail.append("Android declares Vulkan hardware level ").append(level)
                    .append(" and version ").append(version)
                    .append(", but the native loader did not enumerate a physical device. ")
                    .append(probe);
        } else {
            vulkanDetail.append("Android does not declare Vulkan hardware support and no native physical device was enumerated. ")
                    .append(probe);
        }

        String guestStatus = "DXVK 2.7 and VKD3D-Proton 3.2 Windows DLL payloads are bundled with the APK. "
                + "The feature flags above are Android-host compatibility gates only; they do not certify the "
                + "Box64 guest-to-Mali Vulkan path or any Windows game. WineD3D remains the fallback and uses "
                + "Wine's built-in OpenGL path. The host OpenGL ES probe does not prove guest GLX support.";
        String detail = vulkanDetail + " Host GLES probe: " + gles.detail + " " + guestStatus;
        return new Report(declared, enumerated, level, version, hostApi,
                dxvk27Floor, dxvk3Floor, vkd3dMarkers, probe, gles, detail);
    }
}
