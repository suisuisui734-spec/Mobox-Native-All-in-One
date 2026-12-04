package com.suisuisui.moboxnative;

import org.junit.Test;
import java.net.URL;
import static org.junit.Assert.*;

public class RuntimeCatalogTest {
    private static final String DIGEST =
        "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private RuntimeCatalog.PackageEntry entry(String format) throws Exception {
        return new RuntimeCatalog.PackageEntry("wine-arm64","11.0","Wine ARM64","arm64-v8a",
            new URL("https://downloads.example.org/wine." + format), DIGEST, 1024L, format);
    }

    private void assertRejected(String format) throws Exception {
        try {
            entry(format);
            fail("Expected unsupported archive format: " + format);
        } catch (IllegalArgumentException expected) {
            // Expected validation failure.
        }
    }

    @Test public void acceptsPinnedHttpsArm64Zip() throws Exception {
        assertEquals("zip", entry("zip").archiveFormat);
    }

    @Test public void acceptsTarZstdAliases() throws Exception {
        assertEquals("tar.zst", entry("tar.zst").archiveFormat);
        assertEquals("tzst", entry("tzst").archiveFormat);
    }

    @Test public void rejectsHttp() throws Exception {
        try {
            new RuntimeCatalog.PackageEntry("x","1","X","arm64-v8a",
                new URL("http://example.org/x.zip"), DIGEST, 1024, "zip");
            fail("HTTP must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsUnsupportedAbi() throws Exception {
        try {
            new RuntimeCatalog.PackageEntry("x","1","X","x86_64",
                new URL("https://example.org/x.zip"), DIGEST, 1024, "zip");
            fail("Unsupported ABI must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsPathLikeId() throws Exception {
        try {
            new RuntimeCatalog.PackageEntry("../escape","1","X","arm64-v8a",
                new URL("https://example.org/x.zip"), DIGEST, 1024, "zip");
            fail("Path-like ID must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsInvalidDigest() throws Exception {
        try {
            new RuntimeCatalog.PackageEntry("x","1","X","arm64-v8a",
                new URL("https://example.org/x.zip"), "bad", 1024, "zip");
            fail("Invalid digest must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void rejectsUnknownArchiveFormat() throws Exception {
        assertRejected("7z");
        assertRejected("tar.gz");
        assertRejected("rar");
    }
}
