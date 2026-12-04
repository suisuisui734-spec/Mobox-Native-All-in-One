package com.suisuisui.moboxnative;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Persisted per-container Wine, display, Box64 preset and environment configuration. */
public final class ContainerConfig {
    private static final Pattern ENV_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Set<String> RESERVED_ENV = Set.of(
            "HOME", "USER", "TMPDIR", "PATH", "DISPLAY", "XAUTHORITY",
            "WINEPREFIX", "WINEARCH", "LD_LIBRARY_PATH", "LD_PRELOAD", "LD_AUDIT", "LD_DEBUG",
            "BOX64_LD_LIBRARY_PATH", "PROOT_TMP_DIR", "PROOT_LOADER",
            "XDG_RUNTIME_DIR", "PIPEWIRE_RUNTIME_DIR", "PIPEWIRE_REMOTE",
            "PULSE_RUNTIME_PATH", "PULSE_SERVER"
    );

    public final String id, name, runtimeId, graphicsBackend;
    public final String box64Preset, environmentVariables;
    public final int width, height;

    public ContainerConfig(String id, String name, String runtimeId, String graphicsBackend,
                           int width, int height) {
        this(id, name, runtimeId, graphicsBackend, width, height,
                Box64PresetConfig.PERFORMANCE, "");
    }

    public ContainerConfig(String id, String name, String runtimeId, String graphicsBackend,
                           int width, int height, String box64Preset, String environmentVariables) {
        if (id == null || !id.matches("[a-f0-9-]{36}"))
            throw new IllegalArgumentException("Invalid container ID");
        if (name == null || name.trim().isEmpty() || name.length() > 40
                || !name.matches("[A-Za-z0-9 _.-]+"))
            throw new IllegalArgumentException("Invalid container name");
        if (width < 640 || width > 3840 || height < 480 || height > 2160)
            throw new IllegalArgumentException("Resolution outside supported limits");
        if (!Box64PresetConfig.isSupported(box64Preset))
            throw new IllegalArgumentException("Unsupported Box64 preset: " + box64Preset);

        this.id=id;
        this.name=name.trim();
        this.runtimeId=runtimeId == null ? "" : runtimeId;
        this.graphicsBackend=GraphicsBackendConfig.normalize(graphicsBackend);
        this.width=width;
        this.height=height;
        this.box64Preset=box64Preset;
        this.environmentVariables=normalizeEnvironmentVariables(environmentVariables);
    }

    public ContainerConfig withRuntime(String value) {
        return copy(name, value, width, height, box64Preset, environmentVariables);
    }

    public ContainerConfig withResolution(int newWidth, int newHeight) {
        return copy(name, runtimeId, newWidth, newHeight, box64Preset, environmentVariables);
    }

    public ContainerConfig withName(String value) {
        return copy(value, runtimeId, width, height, box64Preset, environmentVariables);
    }

    public ContainerConfig withGraphicsBackend(String value) {
        return new ContainerConfig(id, name, runtimeId, value, width, height,
                box64Preset, environmentVariables);
    }

    public ContainerConfig withBox64Preset(String value) {
        return copy(name, runtimeId, width, height, value, environmentVariables);
    }

    public ContainerConfig withEnvironmentVariables(String value) {
        return copy(name, runtimeId, width, height, box64Preset, value);
    }

    private ContainerConfig copy(String nextName, String nextRuntime, int nextWidth, int nextHeight,
                                 String nextPreset, String nextEnvironment) {
        return new ContainerConfig(id, nextName, nextRuntime, graphicsBackend,
                nextWidth, nextHeight, nextPreset, nextEnvironment);
    }

    /** Parsed custom environment overrides. Core launcher paths remain app-managed. */
    public Map<String, String> environmentMap() {
        return parseEnvironmentMap(environmentVariables);
    }

    /** Values shown in the editor: runtime defaults plus saved per-container overrides. */
    static Map<String, String> defaultEnvironmentMap(String box64Preset) {
        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put("WINEDEBUG", "-all");
        defaults.put("BOX64_LOG", "0");
        defaults.putAll(Box64PresetConfig.environmentFor(box64Preset));
        return Collections.unmodifiableMap(defaults);
    }

    static String environmentEditorText(String box64Preset, String customRaw) {
        Map<String, String> effective = new LinkedHashMap<>(defaultEnvironmentMap(box64Preset));
        effective.putAll(parseEnvironmentMap(normalizeEnvironmentVariables(customRaw)));
        return serializeEnvironmentMap(effective);
    }

    /** Persist only values that differ from the selected preset's automatic defaults. */
    static String customOverridesFromEnvironmentEditor(String raw, String box64Preset) {
        Map<String, String> entered = parseEnvironmentMap(normalizeEnvironmentVariables(raw));
        Map<String, String> defaults = defaultEnvironmentMap(box64Preset);
        Map<String, String> overrides = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : entered.entrySet()) {
            if (!entry.getValue().equals(defaults.get(entry.getKey()))) {
                overrides.put(entry.getKey(), entry.getValue());
            }
        }
        return serializeEnvironmentMap(overrides);
    }

    private static Map<String, String> parseEnvironmentMap(String normalized) {
        if (normalized == null || normalized.isEmpty()) return Collections.emptyMap();
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : normalized.split("\\n")) {
            int separator = line.indexOf('=');
            values.put(line.substring(0, separator), line.substring(separator + 1));
        }
        return Collections.unmodifiableMap(values);
    }

    private static String serializeEnvironmentMap(Map<String, String> values) {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (result.length() > 0) result.append('\n');
            result.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return result.toString();
    }

    static String normalizeEnvironmentVariables(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : normalized.split("\\n")) {
            String item = line.trim();
            if (item.isEmpty()) continue;
            int separator = item.indexOf('=');
            if (separator <= 0) {
                throw new IllegalArgumentException("Environment entries must use KEY=VALUE, one per line");
            }
            String key = item.substring(0, separator).trim();
            String value = item.substring(separator + 1);
            if (!ENV_NAME.matcher(key).matches()) {
                throw new IllegalArgumentException("Invalid environment variable name: " + key);
            }
            if (RESERVED_ENV.contains(key)) {
                throw new IllegalArgumentException("The launcher manages " + key + "; it cannot be overridden here");
            }
            if (value.indexOf('\0') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Environment variable values cannot contain line breaks or NUL");
            }
            if (values.put(key, value) != null) {
                throw new IllegalArgumentException("Duplicate environment variable: " + key);
            }
        }
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (result.length() > 0) result.append('\n');
            result.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return result.toString();
    }

    JSONObject toJson() throws JSONException {
        JSONObject o=new JSONObject();
        o.put("schema_version",2);
        o.put("id",id);
        o.put("name",name);
        o.put("runtime_id",runtimeId);
        o.put("graphics_backend",graphicsBackend);
        o.put("width",width);
        o.put("height",height);
        o.put("box64_preset",box64Preset);
        o.put("environment_variables",environmentVariables);
        o.put("wine_prefix_state","pending_wine_initialization");
        return o;
    }

    static ContainerConfig fromJson(JSONObject o) throws JSONException {
        int schema=o.optInt("schema_version",-1);
        if (schema != 1 && schema != 2) throw new JSONException("Unsupported container schema");
        String backend = o.optString("graphics_backend", "auto");
        // Older builds persisted these names before a real graphics backend was available.
        if ("virgl".equals(backend) || "turnip".equals(backend) || "system".equals(backend)) {
            backend = "auto";
        }
        String preset=o.optString("box64_preset",Box64PresetConfig.PERFORMANCE);
        String environment=o.optString("environment_variables","");
        try {
            return new ContainerConfig(o.getString("id"),o.getString("name"),
                o.optString("runtime_id",""),backend,
                o.optInt("width",1280),o.optInt("height",720),preset,environment);
        } catch (IllegalArgumentException invalid) {
            throw new JSONException("Invalid saved container settings: " + invalid.getMessage());
        }
    }
}
