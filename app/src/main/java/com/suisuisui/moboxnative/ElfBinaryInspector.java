package com.suisuisui.moboxnative;

import java.io.File;
import java.io.RandomAccessFile;

/** Minimal ELF header validation for runtime executables; does not execute or load binaries. */
public final class ElfBinaryInspector {
    public static final int EM_X86_64 = 62;
    public static final int EM_AARCH64 = 183;

    private ElfBinaryInspector() {}

    public static boolean isElf64(File file, int... allowedMachines) {
        if (file == null || !file.isFile() || !file.canRead()) return false;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            if (in.length() < 64) return false;
            if (in.readUnsignedByte() != 0x7f || in.readUnsignedByte() != 'E'
                    || in.readUnsignedByte() != 'L' || in.readUnsignedByte() != 'F') return false;
            int elfClass = in.readUnsignedByte();
            int data = in.readUnsignedByte();
            if (elfClass != 2 || data != 1) return false; // ELF64, little-endian
            in.seek(18);
            int machine = in.readUnsignedByte() | (in.readUnsignedByte() << 8);
            for (int allowed : allowedMachines) if (machine == allowed) return true;
            return false;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static boolean isAarch64Executable(File file) {
        return isElf64(file, EM_AARCH64);
    }

    /**
     * Validates the PE32+ x86_64 header used by the Wine 11 wineboot launcher.
     * This checks file format only; it does not prove that Wine can execute it.
     */
    public static boolean isPeX64Executable(File file) {
        if (file == null || !file.isFile() || !file.canRead()) return false;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            if (in.length() < 64) return false;
            if (in.readUnsignedByte() != 'M' || in.readUnsignedByte() != 'Z') return false;
            in.seek(0x3c);
            long peOffset = (in.readUnsignedByte())
                    | ((long) in.readUnsignedByte() << 8)
                    | ((long) in.readUnsignedByte() << 16)
                    | ((long) in.readUnsignedByte() << 24);
            if (peOffset < 64 || peOffset > in.length() - 26) return false;
            in.seek(peOffset);
            if (in.readUnsignedByte() != 'P' || in.readUnsignedByte() != 'E'
                    || in.readUnsignedByte() != 0 || in.readUnsignedByte() != 0) return false;
            int machine = in.readUnsignedByte() | (in.readUnsignedByte() << 8);
            if (machine != 0x8664) return false;
            in.seek(peOffset + 24);
            int optionalHeaderMagic = in.readUnsignedByte() | (in.readUnsignedByte() << 8);
            return optionalHeaderMagic == 0x20b;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Wine may be native AArch64 or x86_64 and run through Box64. */
    public static boolean isWineExecutable(File file) {
        return isElf64(file, EM_AARCH64, EM_X86_64);
    }
}
