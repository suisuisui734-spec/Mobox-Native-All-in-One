package com.suisuisui.moboxnative;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Box64 runtime presets. Values follow the public Box64 preset mappings used by
 * the Winlator app; they are applied to the actual Box64 child process.
 */
public final class Box64PresetConfig {
    public static final String STABILITY = "STABILITY";
    public static final String CONSERVATIVE = "CONSERVATIVE";
    public static final String INTERMEDIATE = "INTERMEDIATE";
    public static final String PERFORMANCE = "PERFORMANCE";

    private Box64PresetConfig() {}

    public static boolean isSupported(String id) {
        return STABILITY.equals(id) || CONSERVATIVE.equals(id)
                || INTERMEDIATE.equals(id) || PERFORMANCE.equals(id);
    }

    public static String[] ids() {
        return new String[]{STABILITY, CONSERVATIVE, INTERMEDIATE, PERFORMANCE};
    }

    public static Map<String, String> environmentFor(String id) {
        if (!isSupported(id)) throw new IllegalArgumentException("Unsupported Box64 preset: " + id);
        Map<String, String> env = new LinkedHashMap<>();
        env.put("BOX64_DYNAREC", "1");
        env.put("BOX64_DYNAREC_SAFEFLAGS", "2");
        env.put("BOX64_DYNAREC_FASTNAN", "1");
        env.put("BOX64_DYNAREC_FASTROUND", "0");
        env.put("BOX64_DYNAREC_X87DOUBLE", "1");
        env.put("BOX64_DYNAREC_BIGBLOCK", "1");
        env.put("BOX64_DYNAREC_STRONGMEM", "1");
        env.put("BOX64_DYNAREC_FORWARD", "128");
        env.put("BOX64_DYNAREC_CALLRET", "0");
        env.put("BOX64_DYNAREC_WAIT", "1");
        env.put("BOX64_DYNAREC_NATIVEFLAGS", "0");
        env.put("BOX64_DYNAREC_WEAKBARRIER", "1");

        if (STABILITY.equals(id)) {
            env.put("BOX64_DYNAREC_FASTNAN", "0");
            env.put("BOX64_DYNAREC_BIGBLOCK", "0");
            env.put("BOX64_DYNAREC_STRONGMEM", "2");
            env.put("BOX64_DYNAREC_WAIT", "0");
            env.put("BOX64_DYNAREC_WEAKBARRIER", "0");
        } else if (CONSERVATIVE.equals(id)) {
            env.put("BOX64_DYNAREC_FASTNAN", "0");
        } else if (INTERMEDIATE.equals(id)) {
            env.put("BOX64_DYNAREC_BIGBLOCK", "2");
            env.put("BOX64_DYNAREC_STRONGMEM", "0");
            env.put("BOX64_DYNAREC_WEAKBARRIER", "2");
        } else if (PERFORMANCE.equals(id)) {
            env.put("BOX64_DYNAREC_SAFEFLAGS", "1");
            env.put("BOX64_DYNAREC_FASTROUND", "1");
            env.put("BOX64_DYNAREC_X87DOUBLE", "0");
            env.put("BOX64_DYNAREC_BIGBLOCK", "3");
            env.put("BOX64_DYNAREC_STRONGMEM", "0");
            env.put("BOX64_DYNAREC_FORWARD", "512");
            env.put("BOX64_DYNAREC_CALLRET", "1");
            env.put("BOX64_DYNAREC_NATIVEFLAGS", "1");
            env.put("BOX64_DYNAREC_WEAKBARRIER", "2");
        }
        return Collections.unmodifiableMap(env);
    }
}
