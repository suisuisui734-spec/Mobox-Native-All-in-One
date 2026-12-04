package com.suisuisui.moboxnative;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/** Downloads, verifies and safely extracts catalogued runtime archives. */
public final class RuntimeManager {
    public interface DownloadProgressListener {
        void onProgress(long downloadedBytes, long totalBytes);
    }

    private static final int CONNECT_TIMEOUT_MS=15000, READ_TIMEOUT_MS=30000;
    private RuntimeManager() {}

    private static File versionDir(Context context, RuntimeCatalog.PackageEntry entry) {
        return new File(new File(new File(context.getFilesDir(),"runtimes"),entry.id),entry.version);
    }

    private static boolean isAllowedRedirect(URL from, URL to) {
        String source = from.getHost().toLowerCase(java.util.Locale.ROOT);
        String target = to.getHost().toLowerCase(java.util.Locale.ROOT);
        if (source.equals(target)) return true;
        if ("github.com".equals(source)) {
            return "release-assets.githubusercontent.com".equals(target)
                    || "objects.githubusercontent.com".equals(target);
        }
        return "release-assets.githubusercontent.com".equals(source)
                && "objects.githubusercontent.com".equals(target);
    }

    public static File downloadAndVerify(Context context, RuntimeCatalog.PackageEntry entry) throws Exception {
        return downloadAndVerify(context,entry,null);
    }

    public static File downloadAndVerify(Context context, RuntimeCatalog.PackageEntry entry,
                                         DownloadProgressListener progress) throws Exception {
        File dir=versionDir(context,entry);
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create runtime directory");
        File part=new File(dir,"package.part"), ready=new File(dir,"package.verified");
        // Reuse a previously downloaded package after extraction failure, but only
        // after checking its exact catalogued length and SHA-256 again.
        if (ready.isFile() && ready.length()==entry.sizeBytes) {
            MessageDigest cachedDigest=MessageDigest.getInstance("SHA-256");
            try (InputStream cached=new FileInputStream(ready)) {
                byte[] buffer=new byte[65536]; int n;
                while ((n=cached.read(buffer))!=-1) cachedDigest.update(buffer,0,n);
            }
            if (toHex(cachedDigest.digest()).equals(entry.sha256)) {
                if (progress!=null) progress.onProgress(entry.sizeBytes,entry.sizeBytes);
                return ready;
            }
            if (!ready.delete()) throw new IllegalStateException("Cannot remove an invalid cached runtime archive");
        } else if (ready.exists() && !ready.delete()) {
            throw new IllegalStateException("Cannot remove an incomplete cached runtime archive");
        }
        URL current=entry.downloadUrl;
        HttpURLConnection c=null;
        try {
            int redirects=0;
            while (true) {
                c=(HttpURLConnection)current.openConnection();
                c.setConnectTimeout(CONNECT_TIMEOUT_MS);
                c.setReadTimeout(READ_TIMEOUT_MS);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent","MoboxNative/0.3");
                int status=c.getResponseCode();
                if (status==301 || status==302 || status==303 || status==307 || status==308) {
                    String location=c.getHeaderField("Location");
                    if (location==null || location.trim().isEmpty())
                        throw new IllegalStateException("Runtime download redirect has no Location header");
                    URL next=new URL(current,location);
                    if (!"https".equalsIgnoreCase(next.getProtocol()))
                        throw new SecurityException("Runtime download redirect must remain HTTPS");
                    if ((next.getPort() != -1 && next.getPort() != 443)
                            || !isAllowedRedirect(current, next)) {
                        throw new SecurityException("Runtime download redirect host is not trusted: " + next.getHost());
                    }
                    if (++redirects>5) throw new IllegalStateException("Too many runtime download redirects");
                    c.disconnect();
                    c=null;
                    current=next;
                    continue;
                }
                if (status!=HttpURLConnection.HTTP_OK)
                    throw new IllegalStateException("Download failed: HTTP "+status);
                long declared=c.getContentLengthLong();
                if (declared>=0 && declared!=entry.sizeBytes) throw new IllegalStateException("Content length mismatch");
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                long total=0;
                long lastReported=0;
                if(progress!=null) progress.onProgress(0,entry.sizeBytes);
                try (InputStream in=c.getInputStream(); FileOutputStream out=new FileOutputStream(part,false)) {
                    byte[] buf=new byte[65536]; int n;
                    while ((n=in.read(buf))!=-1) {
                        total+=n;
                        if (total>entry.sizeBytes) throw new IllegalStateException("Package exceeds declared size");
                        md.update(buf,0,n);
                        out.write(buf,0,n);
                        if(progress!=null && (total-lastReported>=1024*1024 || total==entry.sizeBytes)) {
                            progress.onProgress(total,entry.sizeBytes);
                            lastReported=total;
                        }
                    }
                    out.getFD().sync();
                }
                if (total!=entry.sizeBytes) throw new IllegalStateException("Downloaded size mismatch");
                if (!toHex(md.digest()).equals(entry.sha256)) throw new SecurityException("SHA-256 mismatch");
                if (ready.exists() && !ready.delete()) throw new IllegalStateException("Cannot replace verified package");
                if (!part.renameTo(ready)) throw new IllegalStateException("Cannot finalize package");
                return ready;
            }
        } catch(Exception ex) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw ex;
        } finally {
            if (c!=null) c.disconnect();
        }
    }

    public static File importBundledAndVerify(Context context, RuntimeCatalog.PackageEntry entry,
                                               InputStream bundled, DownloadProgressListener progress) throws Exception {
        if (bundled==null) throw new IllegalArgumentException("Bundled runtime asset is missing");
        File dir=versionDir(context,entry);
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create runtime directory");
        File part=new File(dir,"package.part"), ready=new File(dir,"package.verified");
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        long total=0,lastReported=0;
        if(progress!=null) progress.onProgress(0,entry.sizeBytes);
        try(InputStream in=bundled; FileOutputStream out=new FileOutputStream(part,false)) {
            byte[] buffer=new byte[65536]; int n;
            while((n=in.read(buffer))!=-1) {
                total+=n;
                if(total>entry.sizeBytes) throw new IllegalStateException("Bundled package exceeds catalog size");
                md.update(buffer,0,n);
                out.write(buffer,0,n);
                if(progress!=null && (total-lastReported>=1024*1024 || total==entry.sizeBytes)) {
                    progress.onProgress(total,entry.sizeBytes);
                    lastReported=total;
                }
            }
            out.getFD().sync();
        } catch(Exception ex) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw ex;
        }
        if(total!=entry.sizeBytes) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IllegalStateException("Bundled package size mismatch: "+total+" / "+entry.sizeBytes);
        }
        if(!toHex(md.digest()).equals(entry.sha256)) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new SecurityException("Bundled runtime SHA-256 mismatch");
        }
        if(ready.exists() && !ready.delete()) throw new IllegalStateException("Cannot replace verified package");
        if(!part.renameTo(ready)) throw new IllegalStateException("Cannot finalize bundled package");
        return ready;
    }

    public static File extractVerified(Context context, RuntimeCatalog.PackageEntry entry) throws Exception {
        if (!"zip".equals(entry.archiveFormat) && !"tar.zst".equals(entry.archiveFormat)
                && !"tzst".equals(entry.archiveFormat)) throw new IllegalArgumentException("Unsupported archive format");
        File archive=new File(versionDir(context,entry),"package.verified");
        if (!archive.isFile() || archive.length()!=entry.sizeBytes)
            throw new SecurityException("Verified package is not present");
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try (InputStream in=new FileInputStream(archive)) {
            byte[] b=new byte[65536]; int n;
            while ((n=in.read(b))!=-1) md.update(b,0,n);
        }
        if (!toHex(md.digest()).equals(entry.sha256)) throw new SecurityException("Stored package digest mismatch");
        File root=new File(versionDir(context,entry),"root");
        if ("zip".equals(entry.archiveFormat)) return RuntimeArchiveExtractor.extractZip(archive,root);
        return RuntimeArchiveExtractor.extractTarZstd(archive,root);
    }

    public static void deleteVerifiedArchive(Context context,RuntimeCatalog.PackageEntry entry) throws Exception {
        File archive=new File(versionDir(context,entry),"package.verified");
        if(archive.exists() && !archive.delete())
            throw new IllegalStateException("Runtime installed, but temporary bundled archive could not be deleted");
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out=new StringBuilder();
        for(byte b:bytes) out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        return out.toString();
    }

    public static boolean isInstalled(Context context, RuntimeCatalog.PackageEntry entry) {
        File f=new File(versionDir(context,entry),"package.verified");
        return f.isFile() && f.length()==entry.sizeBytes;
    }
}
