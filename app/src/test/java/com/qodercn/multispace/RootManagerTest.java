package com.qodercn.multispace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public final class RootManagerTest {
    @Test
    public void parsesBracketedInstallSession() {
        assertEquals("1234", RootManager.parseSessionId(
                "Creating install session\n[1234]\n"));
        assertEquals("987", RootManager.parseSessionId(
                "Success: created install session [987]"));
    }

    @Test
    public void parsesBareInstallSessionLine() {
        assertEquals("42", RootManager.parseSessionId("install-create\n42\n"));
        assertNull(RootManager.parseSessionId("Error: no session id"));
        assertNull(RootManager.parseSessionId(null));
    }

    @Test
    public void parsesCreatedUserId() {
        assertEquals(11, RootManager.parseCreatedUserId("Success: created user id 11"));
        assertEquals(12, RootManager.parseCreatedUserId("Success: create user id 12"));
        assertEquals(10, RootManager.parseCreatedUserId("UserInfo{10:Work:1030}"));
        assertEquals(-1, RootManager.parseCreatedUserId("Error: couldn't create User."));
        assertEquals(-1, RootManager.parseCreatedUserId(null));
    }

    @Test
    public void parsesSystemUsers() {
        List<RootManager.UserInfo> users = RootManager.parseUsers(
                "Users:\n\tUserInfo{0:Owner:c13} running\n\tUserInfo{11:Work:1030}\n");
        assertEquals(2, users.size());
        assertEquals(0, users.get(0).id);
        assertEquals("Owner", users.get(0).name);
        assertEquals(11, users.get(1).id);
        assertEquals("Work", users.get(1).name);
    }

    @Test
    public void parsesLauncherComponentForTargetUser() {
        assertEquals("com.example.app/com.example.app.MainActivity", RootManager.parseLauncherComponent(
                "priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true\n"
                        + "com.example.app/com.example.app.MainActivity\n", "com.example.app"));
        assertEquals("com.example.app/.MainActivity", RootManager.parseLauncherComponent(
                "com.example.app/.MainActivity\n", "com.example.app"));
        assertNull(RootManager.parseLauncherComponent(
                "com.other.app/.MainActivity\n", "com.example.app"));
        assertNull(RootManager.parseLauncherComponent(null, "com.example.app"));
    }

    @Test
    public void recognizesUnsupportedPackageCommands() {
        assertTrue(RootManager.isUnsupportedCommand("Unknown command: install-multiple"));
        assertTrue(RootManager.isUnsupportedCommand("Error: Unknown option: --user"));
        assertTrue(RootManager.isUnsupportedCommand("/system/bin/sh: pm: not found"));
        assertFalse(RootManager.isUnsupportedCommand(
                "Failure [INSTALL_FAILED_INVALID_APK: Failed to parse]"));
        assertFalse(RootManager.isUnsupportedCommand(null));
    }
}
