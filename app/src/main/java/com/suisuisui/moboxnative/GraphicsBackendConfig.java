package com.suisuisui.moboxnative;

/** Graphics choices backed by Wine's built-ins and the APK-bundled DXVK/VKD3D DLL payloads. */
public final class GraphicsBackendConfig {
    public static final String AUTO = "auto";
    public static final String WINE_D3D = "wined3d";
    public static final String DXVK = "dxvk";
    public static final String VKD3D = "vkd3d";
    public static final String DXVK_VKD3D = "dxvk-vkd3d";

    private static final String[] LABELS = {
            "Automatic (Wine default)",
            "WineD3D (built-in)",
            "DXVK 2.7 (Vulkan)",
            "VKD3D-Proton 3.2 (Direct3D 12)",
            "DXVK 2.7 + VKD3D-Proton 3.2"
    };

    private GraphicsBackendConfig() {}

    public static String normalize(String value) {
        if (value == null || value.isEmpty()
                || "software".equals(value)
                || "turnip".equals(value)
                || "virgl".equals(value)
                || "system".equals(value)) return AUTO;
        if (AUTO.equals(value) || WINE_D3D.equals(value) || DXVK.equals(value)
                || VKD3D.equals(value) || DXVK_VKD3D.equals(value)) return value;
        throw new IllegalArgumentException("Unsupported graphics backend: " + value);
    }

    public static boolean isSupported(String value) {
        try {
            normalize(value);
            return true;
        } catch (IllegalArgumentException unsupported) {
            return false;
        }
    }

    public static boolean usesDxvk(String value) {
        String backend = normalize(value);
        return DXVK.equals(backend) || DXVK_VKD3D.equals(backend);
    }

    public static boolean usesVkd3d(String value) {
        String backend = normalize(value);
        return VKD3D.equals(backend) || DXVK_VKD3D.equals(backend);
    }

    public static String[] labels() {
        return LABELS.clone();
    }

    public static String idForSelection(int selection) {
        switch (selection) {
            case 0: return AUTO;
            case 1: return WINE_D3D;
            case 2: return DXVK;
            case 3: return VKD3D;
            case 4: return DXVK_VKD3D;
            default: throw new IllegalArgumentException("Unknown graphics selection: " + selection);
        }
    }

    public static int selectionFor(String value) {
        String backend = normalize(value);
        if (WINE_D3D.equals(backend)) return 1;
        if (DXVK.equals(backend)) return 2;
        if (VKD3D.equals(backend)) return 3;
        if (DXVK_VKD3D.equals(backend)) return 4;
        return 0;
    }

    public static String labelFor(String value) {
        return LABELS[selectionFor(value)];
    }

    /** Forces the selected native DLL set; the DLL files are installed from APK assets per prefix. */
    public static String wineDllOverrides(String value) {
        String backend = normalize(value);
        if (WINE_D3D.equals(backend))
            return "d3d8,d3d9,d3d10,d3d10core,d3d11,d3d12,d3d12core,dxgi=b";
        if (DXVK.equals(backend))
            return "d3d8,d3d9,d3d10core,d3d11,dxgi=n,b";
        if (VKD3D.equals(backend))
            return "d3d12,d3d12core=n,b";
        if (DXVK_VKD3D.equals(backend))
            return "d3d8,d3d9,d3d10core,d3d11,dxgi,d3d12,d3d12core=n,b";
        return "";
    }

    public static String descriptionFor(String value) {
        String backend = normalize(value);
        if (WINE_D3D.equals(backend)) {
            return "Uses Wine 11's built-in WineD3D implementation. It relies on the guest OpenGL path.";
        }
        if (DXVK.equals(backend)) {
            return "Uses the APK-bundled DXVK 2.7 D3D9/10/11 DLLs. Requires Vulkan 1.3 plus VK_KHR_maintenance5; actual Mali/Box64 rendering remains device-dependent.";
        }
        if (VKD3D.equals(backend)) {
            return "Uses the APK-bundled VKD3D-Proton 3.2 Direct3D 12 DLLs. Requires the checked Vulkan feature set; actual rendering remains device-dependent.";
        }
        if (DXVK_VKD3D.equals(backend)) {
            return "Uses bundled DXVK 2.7 for D3D9/10/11 and VKD3D-Proton 3.2 for D3D12. Vulkan driver compatibility must pass the per-device checks.";
        }
        return "Leaves Wine's default graphics DLL load order unchanged.";
    }
}
