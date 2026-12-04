package com.suisuisui.moboxnative;

import org.junit.Test;
import org.json.JSONObject;
import static org.junit.Assert.*;

public class ContainerConfigTest {
    private static final String ID="12345678-1234-1234-1234-123456789abc";
    @Test public void acceptsDefaultContainerSettings() {
        ContainerConfig c=new ContainerConfig(ID,"My Game","","auto",1280,720);
        assertEquals(1280,c.width); assertEquals(720,c.height);
        assertEquals("My Game",c.name);
        assertEquals("auto",c.graphicsBackend);
    }
    @Test public void acceptsWineD3dGraphicsRenderer() {
        ContainerConfig config = new ContainerConfig(ID, "Game", "", "wined3d", 1280, 720);
        assertEquals("wined3d", config.graphicsBackend);
        assertEquals("wined3d", config.withBox64Preset(Box64PresetConfig.STABILITY).graphicsBackend);
    }

    @Test public void migratesUnusedSoftwareSelectionToAutomatic() {
        ContainerConfig config = new ContainerConfig(ID, "Game", "", "software", 1280, 720);
        assertEquals("auto", config.graphicsBackend);
    }

    @Test public void rejectsUnsafeName() {
        try { new ContainerConfig(ID,"../escape","","auto",1280,720); fail(); }
        catch(IllegalArgumentException expected) { }
    }
    @Test public void rejectsInvalidResolution() {
        try { new ContainerConfig(ID,"Test","","auto",320,200); fail(); }
        catch(IllegalArgumentException expected) { }
    }
    @Test public void acceptsImplementedGraphicsBackends() {
        for (String backend : new String[]{"auto", "wined3d", "dxvk", "vkd3d", "dxvk-vkd3d"}) {
            ContainerConfig config = new ContainerConfig(ID, "Test", "", backend, 1280, 720);
            assertEquals(backend, config.graphicsBackend);
        }
        try {
            new ContainerConfig(ID, "Test", "", "random", 1280, 720);
            fail("Unknown renderer IDs must still be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void containerSettingsPersistPresetAndEnvironmentVariables() throws Exception {
        ContainerConfig original = new ContainerConfig(ID, "Game", "", "auto", 1280, 720)
                .withBox64Preset(Box64PresetConfig.STABILITY)
                .withEnvironmentVariables("MESA_EXTENSION_MAX_YEAR=2003\nDXVK_HUD=fps");

        JSONObject saved = original.toJson();
        assertEquals(2, saved.getInt("schema_version"));
        ContainerConfig restored = ContainerConfig.fromJson(saved);
        assertEquals(Box64PresetConfig.STABILITY, restored.box64Preset);
        assertEquals("2003", restored.environmentMap().get("MESA_EXTENSION_MAX_YEAR"));
        assertEquals("fps", restored.environmentMap().get("DXVK_HUD"));
    }

    @Test public void wineD3dRendererChoicePersistsInContainerJson() throws Exception {
        ContainerConfig original = new ContainerConfig(ID, "Game", "", "auto", 1280, 720)
                .withGraphicsBackend("wined3d");
        ContainerConfig restored = ContainerConfig.fromJson(original.toJson());
        assertEquals("wined3d", restored.graphicsBackend);
    }

    @Test public void schemaOneContainersReceiveCurrentDefaults() throws Exception {
        JSONObject json = new JSONObject();
        json.put("schema_version", 1);
        json.put("id", ID);
        json.put("name", "Old container");
        ContainerConfig migrated = ContainerConfig.fromJson(json);
        assertEquals(Box64PresetConfig.PERFORMANCE, migrated.box64Preset);
        assertTrue(migrated.environmentVariables.isEmpty());
    }

    @Test public void environmentEditorShowsPresetDefaultsAndSavedOverrides() {
        ContainerConfig config = new ContainerConfig(ID, "Game", "", "auto", 1280, 720)
                .withBox64Preset(Box64PresetConfig.PERFORMANCE)
                .withEnvironmentVariables("DXVK_HUD=fps");
        String editor = ContainerConfig.environmentEditorText(
                config.box64Preset, config.environmentVariables);
        assertTrue(editor.contains("BOX64_DYNAREC=1"));
        assertTrue(editor.contains("BOX64_DYNAREC_FORWARD=512"));
        assertTrue(editor.contains("WINEDEBUG=-all"));
        assertTrue(editor.contains("DXVK_HUD=fps"));
    }

    @Test public void environmentEditorStoresOnlyChangesToPresetDefaults() {
        String raw = ContainerConfig.environmentEditorText(Box64PresetConfig.PERFORMANCE, "")
                .replace("BOX64_DYNAREC_FORWARD=512", "BOX64_DYNAREC_FORWARD=128")
                + "\nDXVK_HUD=fps";
        String overrides = ContainerConfig.customOverridesFromEnvironmentEditor(
                raw, Box64PresetConfig.PERFORMANCE);
        assertFalse(overrides.contains("WINEDEBUG=-all"));
        assertFalse(overrides.contains("BOX64_LOG=0"));
        assertFalse(overrides.contains("BOX64_DYNAREC=1"));
        assertTrue(overrides.contains("BOX64_DYNAREC_FORWARD=128"));
        assertTrue(overrides.contains("DXVK_HUD=fps"));
    }

    @Test public void rejectsReservedLauncherVariables() {
        try {
            new ContainerConfig(ID, "Game", "", "auto", 1280, 720)
                    .withEnvironmentVariables("WINEPREFIX=/tmp/other");
            fail("Launcher-owned environment variables must stay protected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsMalformedAndDuplicateEnvironmentVariables() {
        for (String raw : new String[]{"MESA_EXTENSION_MAX_YEAR", "1BAD=value",
                "DXVK_HUD=fps\nDXVK_HUD=devinfo"}) {
            try {
                new ContainerConfig(ID, "Game", "", "auto", 1280, 720)
                        .withEnvironmentVariables(raw);
                fail("Expected invalid environment variables: " + raw);
            } catch (IllegalArgumentException expected) { }
        }
    }

    @Test public void migratesLegacyGraphicsPlaceholdersToAuto() throws Exception {
        JSONObject json = new JSONObject();
        json.put("schema_version", 1);
        json.put("id", ID);
        json.put("name", "Legacy container");
        json.put("runtime_id", "");
        json.put("graphics_backend", "turnip");
        json.put("width", 1280);
        json.put("height", 720);
        ContainerConfig migrated = ContainerConfig.fromJson(json);
        assertEquals("auto", migrated.graphicsBackend);
    }
}
