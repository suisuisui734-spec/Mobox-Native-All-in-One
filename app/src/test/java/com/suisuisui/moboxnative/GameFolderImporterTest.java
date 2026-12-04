package com.suisuisui.moboxnative;

import org.junit.Test;

import static org.junit.Assert.*;

public class GameFolderImporterTest {
    @Test public void emptyNamesUseSafeFallback() {
        assertEquals("unnamed", GameFolderImporter.safeName(null));
        assertEquals("unnamed", GameFolderImporter.safeName("  "));
    }

    @Test public void separatorsAndDriveMarkersCannotBecomePaths() {
        assertEquals(".._.._evil", GameFolderImporter.safeName("../../evil"));
        assertEquals("C__Games", GameFolderImporter.safeName("C:/Games"));
        assertEquals("folder_name", GameFolderImporter.safeName("folder/name"));
    }

    @Test public void controlCharactersAreRemovedAndLongNamesAreBounded() {
        String unsafe = "a" + (char) 0 + "b" + (char) 1 + "c";
        assertEquals("abc", GameFolderImporter.safeName(unsafe));
        assertEquals(180, GameFolderImporter.safeName("x".repeat(250)).length());
    }

    @Test public void dotDirectoryNamesAreNotPreserved() {
        assertEquals("_..", GameFolderImporter.safeName(".."));
        assertEquals("_.", GameFolderImporter.safeName("."));
    }
}
