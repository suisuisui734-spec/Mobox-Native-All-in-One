package com.suisuisui.moboxnative;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.Test;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.Assert.*;

public class RuntimeArchiveExtractorTest {
    private File zip(File dir,String name,String entry,String value) throws Exception {
        File f=new File(dir,name);
        try(java.util.zip.ZipOutputStream out=new java.util.zip.ZipOutputStream(new FileOutputStream(f))) {
            out.putNextEntry(new java.util.zip.ZipEntry(entry)); out.write(value.getBytes("UTF-8")); out.closeEntry();
        }
        return f;
    }
    private File tar(File dir,String name,String entry,String value) throws Exception {
        File f=new File(dir,name);
        try(TarArchiveOutputStream out=new TarArchiveOutputStream(new FileOutputStream(f))) {
            byte[] data=value.getBytes("UTF-8"); TarArchiveEntry e=new TarArchiveEntry(entry);
            e.setSize(data.length); e.setMode(0755); out.putArchiveEntry(e); out.write(data); out.closeArchiveEntry(); out.finish();
        }
        return f;
    }
    private File zipWithDirectory(File dir,String name) throws Exception {
        File f=new File(dir,name);
        try(java.util.zip.ZipOutputStream out=new java.util.zip.ZipOutputStream(new FileOutputStream(f))) {
            out.putNextEntry(new java.util.zip.ZipEntry("bin/")); out.closeEntry();
            out.putNextEntry(new java.util.zip.ZipEntry("bin/app"));
            out.write("hello".getBytes("UTF-8")); out.closeEntry();
        }
        return f;
    }
    private File tarWithDirectory(File dir,String name) throws Exception {
        File f=new File(dir,name);
        try(TarArchiveOutputStream out=new TarArchiveOutputStream(new FileOutputStream(f))) {
            TarArchiveEntry directory=new TarArchiveEntry("bin/");
            directory.setMode(0755); out.putArchiveEntry(directory); out.closeArchiveEntry();
            byte[] data="hello".getBytes("UTF-8");
            TarArchiveEntry file=new TarArchiveEntry("bin/app");
            file.setSize(data.length); file.setMode(0755);
            out.putArchiveEntry(file); out.write(data); out.closeArchiveEntry(); out.finish();
        }
        return f;
    }
    @Test public void extractsNormalZip() throws Exception {
        File temp=Files.createTempDirectory("mobox-zip").toFile();
        RuntimeArchiveExtractor.extractZip(zip(temp,"ok.zip","bin/app","hello"),new File(temp,"root"));
        assertEquals("hello",new String(Files.readAllBytes(new File(temp,"root/bin/app").toPath()),"UTF-8"));
    }
    @Test public void extractsZipDirectoryEntries() throws Exception {
        File temp=Files.createTempDirectory("mobox-zip-dir").toFile();
        RuntimeArchiveExtractor.extractZip(zipWithDirectory(temp,"dirs.zip"),new File(temp,"root"));
        assertTrue(new File(temp,"root/bin").isDirectory());
        assertEquals("hello",new String(Files.readAllBytes(new File(temp,"root/bin/app").toPath()),"UTF-8"));
    }
    @Test public void rejectsZipTraversal() throws Exception {
        File temp=Files.createTempDirectory("mobox-zip-bad").toFile();
        try { RuntimeArchiveExtractor.extractZip(zip(temp,"bad.zip","../escape","x"),new File(temp,"root")); fail(); }
        catch(IOException expected) { assertFalse(new File(temp,"escape").exists()); }
    }
    @Test public void extractsTarAndExecutableBit() throws Exception {
        File temp=Files.createTempDirectory("mobox-tar").toFile();
        RuntimeArchiveExtractor.extractTar(tar(temp,"runtime.tar","usr/bin/runner","hello"),new File(temp,"root"));
        File runner=new File(temp,"root/usr/bin/runner");
        assertEquals("hello",new String(Files.readAllBytes(runner.toPath()),"UTF-8"));
        assertTrue(runner.canExecute());
    }
    @Test public void extractsTarDirectoryEntries() throws Exception {
        File temp=Files.createTempDirectory("mobox-tar-dir").toFile();
        RuntimeArchiveExtractor.extractTar(tarWithDirectory(temp,"dirs.tar"),new File(temp,"root"));
        assertTrue(new File(temp,"root/bin").isDirectory());
        assertEquals("hello",new String(Files.readAllBytes(new File(temp,"root/bin/app").toPath()),"UTF-8"));
    }
    @Test public void rejectsTarTraversal() throws Exception {
        File temp=Files.createTempDirectory("mobox-tar-bad").toFile();
        try { RuntimeArchiveExtractor.extractTar(tar(temp,"bad.tar","../escape","x"),new File(temp,"root")); fail(); }
        catch(IOException expected) { assertFalse(new File(temp,"escape").exists()); }
    }

    private File tarWithSymlink(File dir,String name,String linkPath,String linkTarget,
                                String filePath,String value) throws Exception {
        File f=new File(dir,name);
        try(TarArchiveOutputStream out=new TarArchiveOutputStream(new FileOutputStream(f))) {
            TarArchiveEntry link=new TarArchiveEntry(linkPath, org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK);
            link.setLinkName(linkTarget);
            out.putArchiveEntry(link);
            out.closeArchiveEntry();
            byte[] data=value.getBytes("UTF-8");
            TarArchiveEntry file=new TarArchiveEntry(filePath);
            file.setSize(data.length);
            file.setMode(0644);
            out.putArchiveEntry(file);
            out.write(data);
            out.closeArchiveEntry();
            out.finish();
        }
        return f;
    }

    private File tarWithNestedSymlinkThroughAlias(File dir, String name) throws Exception {
        File f = new File(dir, name);
        try (TarArchiveOutputStream out = new TarArchiveOutputStream(new FileOutputStream(f))) {
            TarArchiveEntry varLink = new TarArchiveEntry(
                    "var", org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK);
            varLink.setLinkName("/usr/var");
            out.putArchiveEntry(varLink);
            out.closeArchiveEntry();

            TarArchiveEntry aliasedDirectory = new TarArchiveEntry("var/lib/");
            aliasedDirectory.setMode(0755);
            out.putArchiveEntry(aliasedDirectory);
            out.closeArchiveEntry();

            TarArchiveEntry nestedLink = new TarArchiveEntry(
                    "var/lib/current", org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK);
            nestedLink.setLinkName("../../cache/current");
            out.putArchiveEntry(nestedLink);
            out.closeArchiveEntry();

            byte[] data = "resolved-through-real-parent".getBytes("UTF-8");
            TarArchiveEntry target = new TarArchiveEntry("usr/cache/current");
            target.setSize(data.length);
            target.setMode(0644);
            out.putArchiveEntry(target);
            out.write(data);
            out.closeArchiveEntry();
            out.finish();
        }
        return f;
    }

    @Test public void convertsAbsoluteGuestSymlinkToSafeRelativeLink() throws Exception {
        File temp=Files.createTempDirectory("mobox-tar-absolute-link").toFile();
        File archive=tarWithSymlink(temp,"absolute-link.tar","var","/usr/var",
                "var/cache/status","ready");
        File root=RuntimeArchiveExtractor.extractTar(archive,new File(temp,"root"));
        assertTrue(Files.isSymbolicLink(new File(root,"var").toPath()));
        assertEquals("ready",new String(Files.readAllBytes(
                new File(root,"var/cache/status").toPath()),"UTF-8"));
        Path stored=Files.readSymbolicLink(new File(root,"var").toPath());
        assertFalse("The stored link must not point at the Android host root",stored.isAbsolute());
    }

    @Test public void nestedSymlinkTargetUsesRealParentAfterAncestorAlias() throws Exception {
        File temp = Files.createTempDirectory("mobox-tar-nested-alias").toFile();
        File archive = tarWithNestedSymlinkThroughAlias(temp, "nested-alias.tar");
        File root = RuntimeArchiveExtractor.extractTar(archive, new File(temp, "root"));

        Path alias = new File(root, "var").toPath();
        Path nestedLink = new File(root, "usr/var/lib/current").toPath();
        assertTrue(Files.isSymbolicLink(alias));
        assertTrue(Files.isSymbolicLink(nestedLink));
        assertEquals("../../cache/current", Files.readSymbolicLink(nestedLink).toString());
        assertEquals("resolved-through-real-parent", new String(
                Files.readAllBytes(new File(root, "var/lib/current").toPath()), "UTF-8"));
    }

    @Test public void rejectsAbsoluteGuestSymlinkThatEscapesRootAndCleansStaging() throws Exception {
        File temp=Files.createTempDirectory("mobox-tar-bad-link").toFile();
        File archive=tarWithSymlink(temp,"escape-link.tar","var","../../../../outside",
                "var/cache/status","bad");
        File target=new File(temp,"root");
        try {
            RuntimeArchiveExtractor.extractTar(archive,target);
            fail("Expected an escaping symbolic link to be rejected");
        } catch(IOException expected) {
            assertTrue(expected.getMessage().contains("var"));
            assertFalse(target.exists());
            assertFalse(new File(temp,"root.staging").exists());
        }
    }

    @Test public void removesStaleStagingBeforeRetryWithoutFollowingLinks() throws Exception {
        File temp=Files.createTempDirectory("mobox-tar-stale-stage").toFile();
        Path keep=new File(temp,"keep.txt").toPath();
        Files.write(keep,"do not delete".getBytes("UTF-8"));
        Path stale=new File(temp,"root.staging").toPath();
        Files.createDirectories(stale);
        Files.createSymbolicLink(stale.resolve("outside"),keep);
        File target=RuntimeArchiveExtractor.extractTar(
                tar(temp,"retry.tar","bin/runner","works"),new File(temp,"root"));
        assertEquals("works",new String(Files.readAllBytes(
                new File(target,"bin/runner").toPath()),"UTF-8"));
        assertEquals("do not delete",new String(Files.readAllBytes(keep),"UTF-8"));
        assertFalse(Files.exists(stale));
    }
    private File tarWithRepeatedDirectoryAndFiles(File dir, String name) throws Exception {
        File f = new File(dir, name);
        try (TarArchiveOutputStream out = new TarArchiveOutputStream(new FileOutputStream(f))) {
            for (int i = 0; i < 2; i++) {
                TarArchiveEntry directory = new TarArchiveEntry("var/lock/");
                directory.setMode(0755);
                out.putArchiveEntry(directory);
                out.closeArchiveEntry();
            }
            byte[][] versions = {
                    "first-version".getBytes("UTF-8"),
                    "second-version".getBytes("UTF-8")
            };
            for (byte[] data : versions) {
                TarArchiveEntry file = new TarArchiveEntry("var/lock/status");
                file.setSize(data.length);
                file.setMode(0644);
                out.putArchiveEntry(file);
                out.write(data);
                out.closeArchiveEntry();
            }
            out.finish();
        }
        return f;
    }

    @Test public void acceptsRepeatedTarDirectoryAndUsesLastRegularFileEntry() throws Exception {
        File temp = Files.createTempDirectory("mobox-tar-duplicates").toFile();
        File root = RuntimeArchiveExtractor.extractTar(
                tarWithRepeatedDirectoryAndFiles(temp, "duplicates.tar"), new File(temp, "root"));

        assertTrue(new File(root, "var/lock").isDirectory());
        assertEquals("second-version", new String(
                Files.readAllBytes(new File(root, "var/lock/status").toPath()), "UTF-8"));
    }

    private File tarWithSelfHardLinkAfterSymlink(File dir, String name) throws Exception {
        File f = new File(dir, name);
        try (TarArchiveOutputStream out = new TarArchiveOutputStream(new FileOutputStream(f))) {
            TarArchiveEntry lockDir = new TarArchiveEntry("run/lock/");
            lockDir.setMode(0755);
            out.putArchiveEntry(lockDir);
            out.closeArchiveEntry();

            TarArchiveEntry symlink = new TarArchiveEntry(
                    "var/lock", org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK);
            symlink.setLinkName("../run/lock");
            out.putArchiveEntry(symlink);
            out.closeArchiveEntry();

            TarArchiveEntry selfHardLink = new TarArchiveEntry(
                    "var/lock", org.apache.commons.compress.archivers.tar.TarConstants.LF_LINK);
            selfHardLink.setLinkName("var/lock");
            out.putArchiveEntry(selfHardLink);
            out.closeArchiveEntry();
            out.finish();
        }
        return f;
    }

    private File tarWithSelfHardLinkWithoutPriorEntry(File dir, String name) throws Exception {
        File f = new File(dir, name);
        try (TarArchiveOutputStream out = new TarArchiveOutputStream(new FileOutputStream(f))) {
            TarArchiveEntry selfHardLink = new TarArchiveEntry(
                    "var/lock", org.apache.commons.compress.archivers.tar.TarConstants.LF_LINK);
            selfHardLink.setLinkName("var/lock");
            out.putArchiveEntry(selfHardLink);
            out.closeArchiveEntry();
            out.finish();
        }
        return f;
    }

    @Test public void ignoresOnlyRedundantSelfHardLinkAfterSafeSymlink() throws Exception {
        File temp = Files.createTempDirectory("mobox-tar-self-hardlink").toFile();
        File root = RuntimeArchiveExtractor.extractTar(
                tarWithSelfHardLinkAfterSymlink(temp, "self-hardlink.tar"), new File(temp, "root"));

        Path lock = new File(root, "var/lock").toPath();
        assertTrue(Files.isSymbolicLink(lock));
        assertEquals("../run/lock", Files.readSymbolicLink(lock).toString());
        assertTrue(new File(root, "var/lock").isDirectory());
    }

    @Test public void rejectsSelfHardLinkWithoutExistingSafeEntry() throws Exception {
        File temp = Files.createTempDirectory("mobox-tar-self-hardlink-bad").toFile();
        File target = new File(temp, "root");
        try {
            RuntimeArchiveExtractor.extractTar(
                    tarWithSelfHardLinkWithoutPriorEntry(temp, "self-hardlink-bad.tar"), target);
            fail("A self-hard-link must not create a path from nothing");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Unsupported TAR hard-link entry"));
            assertFalse(target.exists());
            assertFalse(new File(temp, "root.staging").exists());
        }
    }

}
