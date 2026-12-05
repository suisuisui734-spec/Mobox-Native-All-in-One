package com.suisuisui.moboxnative;

import org.junit.Test;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class PRootLauncherTest {
    @Test public void buildsArgumentVectorWithoutShellInterpolation() throws Exception {
        File dir=java.nio.file.Files.createTempDirectory("proot-test").toFile();
        File binary=new File(dir,"proot");
        assertTrue(binary.createNewFile());
        assertTrue(binary.setExecutable(true));
        File root=new File(dir,"guest");
        assertTrue(root.mkdir());
        List<String> args=PRootLauncher.buildCommand(binary,root,"/home/user",
                Arrays.asList("/usr/bin/env","VALUE=a b","/bin/sh"));
        assertEquals(binary.getCanonicalPath(),args.get(0));
        assertTrue(args.contains("-0"));
        assertTrue(args.contains(root.getCanonicalPath()));
        assertTrue(args.contains("/home/user"));
        assertTrue(args.contains("VALUE=a b"));
        assertEquals("/usr/bin/env",args.get(args.indexOf("/proc")+1));
        assertFalse(args.contains("--"));
    }

    @Test public void addsExplicitBindMountsWithoutShellParsing() throws Exception {
        File dir=java.nio.file.Files.createTempDirectory("proot-bind-test").toFile();
        File binary=new File(dir,"proot");
        assertTrue(binary.createNewFile());
        assertTrue(binary.setExecutable(true));
        File root=new File(dir,"guest");
        File mounted=new File(dir,"wine rootfs");
        assertTrue(root.mkdir());
        assertTrue(mounted.mkdir());
        List<String> args=PRootLauncher.buildCommand(binary,root,"/container",
                Collections.singletonList(new PRootLauncher.BindMount(mounted,"/wine-rootfs")),
                Collections.singletonList("/usr/bin/true"));
        int proc=args.indexOf("/proc");
        int bind=-1;
        for(int i=proc+1;i<args.size();i++) {
            if("-b".equals(args.get(i))) {
                bind=i;
                break;
            }
        }
        assertTrue(bind>=0);
        assertEquals(mounted.getCanonicalPath()+":/wine-rootfs",args.get(bind+1));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsRelativeGuestWorkingDirectory() throws Exception {
        File dir=java.nio.file.Files.createTempDirectory("proot-test").toFile();
        File binary=new File(dir,"proot");
        assertTrue(binary.createNewFile());
        assertTrue(binary.setExecutable(true));
        File root=new File(dir,"guest");
        assertTrue(root.mkdir());
        PRootLauncher.buildCommand(binary,root,"relative",Arrays.asList("/bin/sh"));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsEmptyGuestCommand() throws Exception {
        File dir=java.nio.file.Files.createTempDirectory("proot-test").toFile();
        File binary=new File(dir,"proot");
        assertTrue(binary.createNewFile());
        assertTrue(binary.setExecutable(true));
        File root=new File(dir,"guest");
        assertTrue(root.mkdir());
        PRootLauncher.buildCommand(binary,root,"/",Collections.emptyList());
    }
    @Test public void doesNotOverlayAndroidHostSystemIntoLinuxGuest() throws Exception {
        File dir=java.nio.file.Files.createTempDirectory("proot-guest-isolation").toFile();
        File binary=new File(dir,"proot");
        assertTrue(binary.createNewFile());
        assertTrue(binary.setExecutable(true));
        File root=new File(dir,"guest");
        assertTrue(root.mkdir());

        List<String> args=PRootLauncher.buildCommand(binary,root,"/",
                Collections.singletonList("/usr/local/bin/box64"));

        for (int i = 0; i < args.size() - 1; i++) {
            if ("-b".equals(args.get(i))) {
                String mount = args.get(i + 1);
                assertFalse(mount.equals("/system") || mount.endsWith(":/system"));
                assertFalse(mount.equals("/apex") || mount.endsWith(":/apex"));
                assertFalse(mount.equals("/vendor") || mount.endsWith(":/vendor"));
                assertFalse(mount.endsWith(":/usr/local/bin/box64"));
            }
        }
        assertEquals("/usr/local/bin/box64", args.get(args.size()-1));
    }

    @Test public void configuresWritableHostTempDirectoryForProot() throws Exception {
        File root=java.nio.file.Files.createTempDirectory("proot-host-tmp").toFile();
        File temp=new File(root,"private-temp");
        ProcessBuilder builder=new ProcessBuilder("/bin/sh","-c","true");

        PRootLauncher.configureHostEnvironment(builder,temp);

        assertTrue(temp.isDirectory());
        assertEquals(temp.getCanonicalPath(),builder.environment().get("PROOT_TMP_DIR"));
    }

    @Test public void rejectsNonDirectoryHostTempPath() throws Exception {
        File file=File.createTempFile("proot-host-tmp","file");
        ProcessBuilder builder=new ProcessBuilder("/bin/sh","-c","true");
        try {
            PRootLauncher.configureHostEnvironment(builder,file);
            fail("Expected an IOException for a regular file");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("PRoot temporary directory"));
        }
    }

}
