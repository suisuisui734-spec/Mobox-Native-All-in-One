package com.suisuisui.moboxnative;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Reads the versioned JSON catalog from the project's raw GitHub endpoint. */
public final class RuntimeRepository {
    public static final String CATALOG_URL =
        "https://raw.githubusercontent.com/suisuisui734-spec/Mobox-Native-All-in-One/main/runtime-catalog.json";
    public static final String WINE11_ASSET = "wine11-wow64-x86_64.tar.zst";
    public static final String WINE11_SHA256 =
        "ed22af40b1a393f12703bd0a26dafb8ac5d0f36124892f6daebdc0ad05931bd1";
    public static final long WINE11_SIZE_BYTES = 693214606L;
    private static final String WINE11_RELEASE_URL =
        "https://github.com/suisuisui734-spec/Mobox-Native/releases/download/wine11-v11.0-b4aceff/mobox-wine11-wow64-x86_64.tar.zst";
    private static final int MAX_CATALOG_BYTES = 1024 * 1024;
    private RuntimeRepository() {}

    /** Returns the pinned package metadata for the copy embedded inside this APK. */
    public static RuntimeCatalog.PackageEntry bundledWine11() throws Exception {
        return new RuntimeCatalog.PackageEntry(
            "wine11-wow64", "11.0", "Wine 11 WoW64", "arm64-v8a",
            new URL(WINE11_RELEASE_URL), WINE11_SHA256, WINE11_SIZE_BYTES, "tar.zst");
    }

    public static List<RuntimeCatalog.PackageEntry> fetch() throws Exception {
        URL url = new URL(CATALOG_URL);
        if (!"https".equalsIgnoreCase(url.getProtocol())) throw new SecurityException("HTTPS required");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(12000); c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", "application/json");
        try {
            int status = c.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK)
                throw new IllegalStateException("Catalog HTTP status " + status);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[8192]; int n;
                while ((n=in.read(b))!=-1) {
                    if (out.size()+n > MAX_CATALOG_BYTES) throw new IllegalStateException("Catalog too large");
                    out.write(b,0,n);
                }
            }
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            if (root.optInt("schema_version", -1) != 1)
                throw new IllegalArgumentException("Unsupported catalog schema");
            JSONArray entries = root.getJSONArray("runtimes");
            List<RuntimeCatalog.PackageEntry> result = new ArrayList<>();
            for (int i=0;i<entries.length();i++) {
                JSONObject e=entries.getJSONObject(i);
                result.add(new RuntimeCatalog.PackageEntry(
                    e.getString("id"), e.getString("version"), e.getString("name"),
                    e.getString("abi"), new URL(e.getString("url")),
                    e.getString("sha256"), e.getLong("size_bytes"), e.getString("archive_format")));
            }
            return result;
        } finally { c.disconnect(); }
    }
}
