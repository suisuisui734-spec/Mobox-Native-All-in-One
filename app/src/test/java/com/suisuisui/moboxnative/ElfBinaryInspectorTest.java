package com.suisuisui.moboxnative;

import org.junit.Test;
import java.io.File;
import java.io.RandomAccessFile;
import static org.junit.Assert.*;

public class ElfBinaryInspectorTest {
    private File fakeElf(int elfClass, int data, int machine) throws Exception {
        File file=File.createTempFile("mobox-elf-", ".bin");
        file.deleteOnExit();
        try(RandomAccessFile out=new RandomAccessFile(file,"rw")) {
            out.setLength(64);
            out.seek(0);
            out.write(new byte[]{0x7f,'E','L','F',(byte)elfClass,(byte)data,1,0,0});
            out.seek(18);
            out.write(machine & 255);
            out.write((machine >>> 8) & 255);
        }
        return file;
    }
    @Test public void acceptsAarch64Box64Elf() throws Exception {
        assertTrue(ElfBinaryInspector.isAarch64Executable(fakeElf(2,1,183)));
    }
    @Test public void acceptsX8664OrAarch64WineElf() throws Exception {
        assertTrue(ElfBinaryInspector.isWineExecutable(fakeElf(2,1,62)));
        assertTrue(ElfBinaryInspector.isWineExecutable(fakeElf(2,1,183)));
    }
    @Test public void rejectsWrongMachineForBox64() throws Exception {
        assertFalse(ElfBinaryInspector.isAarch64Executable(fakeElf(2,1,62)));
    }
    @Test public void rejects32BitOrBigEndianElf() throws Exception {
        assertFalse(ElfBinaryInspector.isWineExecutable(fakeElf(1,1,183)));
        assertFalse(ElfBinaryInspector.isWineExecutable(fakeElf(2,2,183)));
    }
    private File fakePeX64(int machine, int optionalHeaderMagic) throws Exception {
        File file=File.createTempFile("mobox-pe-", ".exe");
        file.deleteOnExit();
        try(RandomAccessFile out=new RandomAccessFile(file,"rw")) {
            out.setLength(256);
            out.seek(0);
            out.write('M'); out.write('Z');
            out.seek(0x3c);
            out.write(0x80); out.write(0); out.write(0); out.write(0);
            out.seek(0x80);
            out.write('P'); out.write('E'); out.write(0); out.write(0);
            out.write(machine & 255); out.write((machine >>> 8) & 255);
            out.seek(0x80 + 24);
            out.write(optionalHeaderMagic & 255); out.write((optionalHeaderMagic >>> 8) & 255);
        }
        return file;
    }

    @Test public void acceptsWinebootPe32PlusX64() throws Exception {
        assertTrue(ElfBinaryInspector.isPeX64Executable(fakePeX64(0x8664, 0x20b)));
    }

    @Test public void rejectsWrongPeMachineAndPe32Headers() throws Exception {
        assertFalse(ElfBinaryInspector.isPeX64Executable(fakePeX64(0x014c, 0x10b)));
        assertFalse(ElfBinaryInspector.isPeX64Executable(fakePeX64(0x8664, 0x10b)));
    }

    @Test public void rejectsMalformedPeOffsetsAndNonPeFiles() throws Exception {
        File file=File.createTempFile("mobox-bad-pe-", ".exe");
        file.deleteOnExit();
        try(RandomAccessFile out=new RandomAccessFile(file,"rw")) {
            out.setLength(128);
            out.seek(0);
            out.write('M'); out.write('Z');
            out.seek(0x3c);
            out.write(0xff); out.write(0xff); out.write(0xff); out.write(0x7f);
        }
        assertFalse(ElfBinaryInspector.isPeX64Executable(file));
        assertFalse(ElfBinaryInspector.isPeX64Executable(fakeElf(2,1,183)));
    }

    @Test public void rejectsNonElfAndShortFiles() throws Exception {
        File file=File.createTempFile("mobox-not-elf-", ".bin");
        file.deleteOnExit();
        assertFalse(ElfBinaryInspector.isWineExecutable(file));
    }
}
