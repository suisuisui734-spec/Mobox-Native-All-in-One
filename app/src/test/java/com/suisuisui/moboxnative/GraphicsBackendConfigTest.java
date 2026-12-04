package com.suisuisui.moboxnative;

import org.junit.Test;
import static org.junit.Assert.*;

public class GraphicsBackendConfigTest {
    @Test public void exposesBundledRendererChoices() {
        assertArrayEquals(new String[] {
                "Automatic (Wine default)",
                "WineD3D (built-in)",
                "DXVK 2.7 (Vulkan)",
                "VKD3D-Proton 3.2 (Direct3D 12)",
                "DXVK 2.7 + VKD3D-Proton 3.2"
        }, GraphicsBackendConfig.labels());
        for (String backend : new String[] {
                GraphicsBackendConfig.AUTO, GraphicsBackendConfig.WINE_D3D,
                GraphicsBackendConfig.DXVK, GraphicsBackendConfig.VKD3D,
                GraphicsBackendConfig.DXVK_VKD3D
        }) assertTrue(GraphicsBackendConfig.isSupported(backend));
    }

    @Test public void mapsAllRendererChoicesAndLabels() {
        for (int selection = 0; selection < GraphicsBackendConfig.labels().length; selection++) {
            String id = GraphicsBackendConfig.idForSelection(selection);
            assertEquals(selection, GraphicsBackendConfig.selectionFor(id));
            assertEquals(GraphicsBackendConfig.labels()[selection], GraphicsBackendConfig.labelFor(id));
        }
    }

    @Test public void wined3dForcesBuiltInDirect3dDlls() {
        assertEquals("d3d8,d3d9,d3d10,d3d10core,d3d11,d3d12,d3d12core,dxgi=b",
                GraphicsBackendConfig.wineDllOverrides(GraphicsBackendConfig.WINE_D3D));
    }

    @Test public void dxvkUsesNativeD3d9ToD3d11Dlls() {
        assertEquals("d3d8,d3d9,d3d10core,d3d11,dxgi=n,b",
                GraphicsBackendConfig.wineDllOverrides(GraphicsBackendConfig.DXVK));
        assertTrue(GraphicsBackendConfig.usesDxvk(GraphicsBackendConfig.DXVK));
        assertFalse(GraphicsBackendConfig.usesVkd3d(GraphicsBackendConfig.DXVK));
    }

    @Test public void vkd3dUsesNativeD3d12Dlls() {
        assertEquals("d3d12,d3d12core=n,b",
                GraphicsBackendConfig.wineDllOverrides(GraphicsBackendConfig.VKD3D));
        assertFalse(GraphicsBackendConfig.usesDxvk(GraphicsBackendConfig.VKD3D));
        assertTrue(GraphicsBackendConfig.usesVkd3d(GraphicsBackendConfig.VKD3D));
    }

    @Test public void combinedBackendEnablesBothDllFamilies() {
        assertEquals("d3d8,d3d9,d3d10core,d3d11,dxgi,d3d12,d3d12core=n,b",
                GraphicsBackendConfig.wineDllOverrides(GraphicsBackendConfig.DXVK_VKD3D));
        assertTrue(GraphicsBackendConfig.usesDxvk(GraphicsBackendConfig.DXVK_VKD3D));
        assertTrue(GraphicsBackendConfig.usesVkd3d(GraphicsBackendConfig.DXVK_VKD3D));
    }

    @Test public void automaticLeavesWineDefaultLoadOrderUnchanged() {
        assertEquals("", GraphicsBackendConfig.wineDllOverrides(GraphicsBackendConfig.AUTO));
    }

    @Test public void migratesObsoleteSoftwareAndPlaceholderChoicesToAutomatic() {
        for (String legacy : new String[] {"software", "turnip", "virgl", "system"}) {
            assertEquals(GraphicsBackendConfig.AUTO, GraphicsBackendConfig.normalize(legacy));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnknownBackend() {
        GraphicsBackendConfig.normalize("vulkan-placeholder");
    }
}
