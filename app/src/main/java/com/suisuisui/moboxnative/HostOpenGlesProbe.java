package com.suisuisui.moboxnative;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;

/** Probes the Android host EGL/OpenGL ES renderer using a private 1x1 pbuffer. */
final class HostOpenGlesProbe {
    static final class Result {
        final boolean available;
        final String vendor;
        final String renderer;
        final String version;
        final String detail;

        Result(boolean available, String vendor, String renderer, String version, String detail) {
            this.available = available;
            this.vendor = vendor;
            this.renderer = renderer;
            this.version = version;
            this.detail = detail;
        }
    }

    private HostOpenGlesProbe() {}

    static Result inspect() {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == null || display == EGL14.EGL_NO_DISPLAY) {
            return failed("EGL default display is unavailable", EGL14.eglGetError());
        }
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            return failed("EGL initialization failed", EGL14.eglGetError());
        }
        try {
            Result result = inspectVersion(display, 3);
            if (result.available) return result;
            Result es2 = inspectVersion(display, 2);
            return es2.available ? es2 : failed(
                    "OpenGL ES 3 and ES 2 context creation failed. ES3: "
                            + result.detail + "; ES2: " + es2.detail, EGL14.eglGetError());
        } finally {
            EGL14.eglTerminate(display);
            EGL14.eglReleaseThread();
        }
    }

    private static Result inspectVersion(EGLDisplay display, int clientVersion) {
        int renderable = clientVersion >= 3 ? 0x0040 : EGL14.EGL_OPENGL_ES2_BIT;
        int[] configAttributes = {
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, renderable,
                EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        if (!EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, 1, count, 0)
                || count[0] < 1 || configs[0] == null) {
            return failed("No EGL pbuffer config for OpenGL ES " + clientVersion,
                    EGL14.eglGetError());
        }

        int[] contextAttributes = {
                EGL14.EGL_CONTEXT_CLIENT_VERSION, clientVersion,
                EGL14.EGL_NONE
        };
        EGLContext context = EGL14.eglCreateContext(display, configs[0],
                EGL14.EGL_NO_CONTEXT, contextAttributes, 0);
        if (context == null || context == EGL14.EGL_NO_CONTEXT) {
            return failed("Could not create OpenGL ES " + clientVersion + " context",
                    EGL14.eglGetError());
        }

        int[] surfaceAttributes = {
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
        };
        EGLSurface surface = EGL14.eglCreatePbufferSurface(
                display, configs[0], surfaceAttributes, 0);
        if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroyContext(display, context);
            return failed("Could not create EGL pbuffer surface", EGL14.eglGetError());
        }

        try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return failed("Could not make OpenGL ES context current", EGL14.eglGetError());
            }
            String vendor = GLES20.glGetString(GLES20.GL_VENDOR);
            String renderer = GLES20.glGetString(GLES20.GL_RENDERER);
            String glVersion = GLES20.glGetString(GLES20.GL_VERSION);
            if (renderer == null || glVersion == null) {
                return failed("OpenGL ES context returned no renderer/version information",
                        EGL14.eglGetError());
            }
            return new Result(true, safe(vendor), safe(renderer), safe(glVersion),
                    "Android host OpenGL ES " + glVersion + "; renderer=" + renderer
                            + "; vendor=" + safe(vendor)
                            + ". This is host GLES capability only, not guest desktop OpenGL/GLX support.");
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, context);
        }
    }

    private static Result failed(String reason, int error) {
        String detail = reason + " (EGL error 0x" + Integer.toHexString(error) + ")";
        return new Result(false, "", "", "", detail);
    }

    private static String safe(String value) {
        return value == null || value.isEmpty() ? "unknown" : value;
    }
}
