package com.qodercn.multispace;

import static org.junit.Assert.*;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class ClonePackageNameTest {
    @Test public void generatesEqualLengthValidNames() {
        String source = "com.example.messenger";
        String first = ClonePackageName.create(source, 1);
        String second = ClonePackageName.create(source, 2);
        assertEquals(source.length(), first.length());
        assertEquals(source.length(), second.length());
        assertNotEquals(first, second);
        assertTrue(first.matches("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+"));
    }

    @Test public void supportsFiftyDistinctIds() {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (int id = 1; id <= 50; id++) names.add(ClonePackageName.create("com.example.app", id));
        assertEquals(50, names.size());
    }

    @Test public void recognizesGeneratedAndLegacyCloneNames() {
        for (int id = 1; id <= 50; id++) {
            assertTrue(ClonePackageName.looksLikeClone(
                    ClonePackageName.create("com.example.messenger", id)));
        }
        assertTrue(ClonePackageName.looksLikeClone("com.example.legacyclone7"));
        assertFalse(ClonePackageName.looksLikeClone("com.android.systemui"));
        assertFalse(ClonePackageName.looksLikeClone(null));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsTooShortPackage() {
        ClonePackageName.create("a.b", 1);
    }
}
