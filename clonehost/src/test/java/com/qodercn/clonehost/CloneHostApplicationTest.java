package com.qodercn.clonehost;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

public class CloneHostApplicationTest {
    @Test
    public void parsesShellMarker() throws Exception {
        assertEquals("com.example.messenger",
                CloneHostApplication.parseSourcePackage("2|com.example.messenger|7"));
    }

    @Test
    public void parsesLegacyMarker() throws Exception {
        assertEquals("com.example.messenger",
                CloneHostApplication.parseSourcePackage("1|com.example.messenger|7"));
        assertEquals("com.example.messenger",
                CloneHostApplication.parseSourcePackage("com.example.messenger|7"));
    }

    @Test
    public void rejectsInvalidMarker() throws Exception {
        for (String marker : new String[] { null, "", "2|", "2||7", "2|com.example|" }) {
            try {
                CloneHostApplication.parseSourcePackage(marker);
                fail("Expected invalid marker: " + marker);
            } catch (Exception expected) {
            }
        }
    }
}
