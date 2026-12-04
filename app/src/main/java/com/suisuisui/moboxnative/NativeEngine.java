package com.suisuisui.moboxnative;

/** JNI Vulkan diagnostics and Unix-domain audio socket primitives; no Windows process launcher. */
public final class NativeEngine {
    private static final boolean LOADED;
    static {
        boolean loaded;
        try {
            System.loadLibrary("mobox_engine");
            loaded=true;
        } catch (UnsatisfiedLinkError | SecurityException error) {
            loaded=false;
        }
        LOADED=loaded;
    }

    private NativeEngine() {}

    private static native int nativeCreateUnixServerSocket(String path);
    private static native int nativeAcceptUnixSocket(int serverFd);
    private static native String nativeBuildId();
    private static native String nativeTargetAbi();
    private static native boolean nativeWindowsLaunchSupported();
    private static native String nativeVulkanSummary();

    public static int createUnixServerSocket(String path) {
        if (!LOADED || path == null) return -38; // -ENOSYS
        try {
            return nativeCreateUnixServerSocket(path);
        } catch (LinkageError | RuntimeException error) {
            return -38;
        }
    }

    public static int acceptUnixSocket(int serverFd) {
        if (!LOADED) return -38; // -ENOSYS
        try {
            return nativeAcceptUnixSocket(serverFd);
        } catch (LinkageError | RuntimeException error) {
            return -38;
        }
    }

    public static boolean isLoaded() { return LOADED; }
    public static String buildId() { return LOADED ? nativeBuildId() : ""; }
    public static String targetAbi() { return LOADED ? nativeTargetAbi() : ""; }
    public static boolean windowsLaunchSupported() {
        return LOADED && nativeWindowsLaunchSupported();
    }

    /** Returns Vulkan physical-device details from the Android loader, or a diagnostic string. */
    public static String vulkanSummary() {
        if (!LOADED) return "Native diagnostics bridge unavailable";
        try {
            return nativeVulkanSummary();
        } catch (LinkageError | RuntimeException error) {
            return "Native Vulkan probe failed: " + error.getClass().getSimpleName();
        }
    }
}
