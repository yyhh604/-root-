package com.qodercn.multispace;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class CloneRegistryTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void enforcesFiftySlotsAndReclaimsUninstalledSlot() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        for (int i = 1; i <= 50; i++) {
            registry.reserve("com.example.app", "App", packageName -> false);
        }
        assertEquals(50, registry.occupiedCount());
        try {
            registry.reserve("com.example.app", "App", packageName -> false);
            fail("The 51st clone must be rejected");
        } catch (CloneRegistry.LimitReachedException expected) {
            assertTrue(expected.getMessage().contains("50"));
        }
        registry.markUninstalled(registry.snapshot().get(0).clonePackage);
        assertEquals(49, registry.occupiedCount());
        CloneRegistry.Record replacement = registry.reserve("com.example.other", "Other", packageName -> false);
        assertEquals(1, replacement.id);
        assertEquals(50, registry.occupiedCount());
    }

    @Test
    public void persistsShellModeAndUninstallsByHostPackage() throws Exception {
        File file = new File(temporary.getRoot(), "clones.json");
        CloneRegistry first = new CloneRegistry(file);
        CloneRegistry.Record record = first.reserveShell("com.example.app", "App", packageName -> false);
        assertEquals(CloneRegistry.MODE_SHELL, record.mode);
        assertFalse(record.isSystem());
        first.markActive(record.id);

        CloneRegistry second = new CloneRegistry(file);
        assertEquals(CloneRegistry.MODE_SHELL, second.snapshot().get(0).mode);
        second.markUninstalled(record.clonePackage);
        assertEquals(CloneRegistry.UNINSTALLED, second.snapshot().get(0).status);
        assertEquals(0, second.occupiedCount());
    }

    @Test
    public void importsDiscoveredShellWithShellMode() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        String source = "com.example.app";
        String clone = ClonePackageName.create(source, 7);
        registry.importDiscovered(java.util.Collections.singletonList(
                new CloneInventory.Discovered(source, clone, 7, "App", CloneRegistry.MODE_SHELL)));
        assertEquals(1, registry.snapshot().size());
        assertEquals(CloneRegistry.MODE_SHELL, registry.snapshot().get(0).mode);
        assertEquals(CloneRegistry.MODE_SHELL, new CloneRegistry(
                new File(temporary.getRoot(), "clones.json")).snapshot().get(0).mode);
    }

    @Test
    public void discoveredShellRepairsModeAndStatus() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        String source = "com.example.app";
        CloneRegistry.Record original = registry.reserve(source, "App", packageName -> false);
        String clone = ClonePackageName.create(source, original.id);
        registry.markFailed(original.id, "stale registry state");

        registry.importDiscovered(java.util.Collections.singletonList(
                new CloneInventory.Discovered(source, clone, original.id,
                        "App · 分身 " + original.id, CloneRegistry.MODE_SHELL)));

        CloneRegistry.Record restored = registry.snapshot().get(0);
        assertEquals(CloneRegistry.ACTIVE, restored.status);
        assertEquals(CloneRegistry.MODE_SHELL, restored.mode);
        assertNull(restored.error);
    }

    @Test
    public void importsInstalledCloneWithLegacyPackageName() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        String source = "com.example.app";
        String legacyClone = "com.example.legacyclone7";
        registry.importDiscovered(java.util.Collections.singletonList(
                new CloneInventory.Discovered(source, legacyClone, 7, "App",
                        CloneRegistry.MODE_SHELL)));

        CloneRegistry.Record restored = registry.snapshot().get(0);
        assertEquals(legacyClone, restored.clonePackage);
        assertEquals(CloneRegistry.MODE_SHELL, restored.mode);
        assertEquals(CloneRegistry.ACTIVE, restored.status);
    }

    @Test
    public void reloadsDurableRegistry() throws Exception {
        File file = new File(temporary.getRoot(), "clones.json");
        CloneRegistry first = new CloneRegistry(file);
        first.reserve("com.example.app", "App", packageName -> false);
        CloneRegistry second = new CloneRegistry(file);
        assertEquals(1, second.occupiedCount());
        assertEquals("com.example.app", second.snapshot().get(0).sourcePackage);
        assertEquals(CloneRegistry.MODE_APK, second.snapshot().get(0).mode);
        assertEquals(0, second.snapshot().get(0).userId);
    }

    @Test
    public void persistsSystemCloneAndReconcilesByUser() throws Exception {
        File file = new File(temporary.getRoot(), "clones.json");
        CloneRegistry first = new CloneRegistry(file);
        CloneRegistry.Record record = first.reserveSystem("com.example.app", "App 系统分身");
        first.setSystemUser(record.id, 10, CloneRegistry.MODE_PROFILE);
        first.setSystemUserName(record.id, "clone-10");
        first.markActive(record.id);

        CloneRegistry second = new CloneRegistry(file);
        CloneRegistry.Record restored = second.snapshot().get(0);
        assertTrue(restored.isSystem());
        assertEquals(CloneRegistry.MODE_PROFILE, restored.mode);
        assertEquals(10, restored.userId);
        assertEquals("clone-10", restored.systemUser);
        assertEquals("com.example.app", restored.clonePackage);

        second.reconcile(item -> item.isSystem()
                && item.userId == 10
                && "com.example.app".equals(item.sourcePackage));
        assertEquals(CloneRegistry.ACTIVE, second.snapshot().get(0).status);
        second.markUninstalled(restored.id);
        assertEquals(0, second.occupiedCount());
    }

    @Test
    public void manualRemovalMarksRecordUninstalledAndFreesSlot() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        CloneRegistry.Record record = registry.reserveShell("com.example.app", "App",
                packageName -> false);
        registry.markActive(record.id);
        registry.reconcile(item -> false);

        assertEquals(CloneRegistry.UNINSTALLED, registry.snapshot().get(0).status);
        assertEquals(0, registry.occupiedCount());
        CloneRegistry.Record replacement = registry.reserveShell("com.example.other", "Other",
                packageName -> false);
        assertEquals(record.id, replacement.id);
    }

    @Test
    public void allowsSameOriginalPackageInMultipleSystemUsers() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        CloneRegistry.Record first = registry.reserveSystem("com.example.app", "First");
        CloneRegistry.Record second = registry.reserveSystem("com.example.app", "Second");
        registry.setSystemUser(first.id, 10, CloneRegistry.MODE_PROFILE);
        registry.setSystemUser(second.id, 11, CloneRegistry.MODE_USER);
        registry.markActive(first.id);
        registry.markActive(second.id);

        assertEquals(2, registry.occupiedCount());
        registry.markUninstalled("com.example.app");
        assertEquals(2, registry.occupiedCount());
        registry.markUninstalled(first.id);
        assertEquals(1, registry.occupiedCount());
    }

    @Test
    public void keepsOrphanedUserUntilItIsActuallyGone() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        CloneRegistry.Record record = registry.reserveSystem("com.example.app", "App");
        registry.setSystemUser(record.id, 10, CloneRegistry.MODE_PROFILE);
        registry.markOrphaned(record.id, 10, CloneRegistry.MODE_PROFILE, "cleanup failed");

        assertEquals(1, registry.occupiedCount());
        registry.reconcile(item -> true);
        assertEquals(CloneRegistry.ORPHANED, registry.snapshot().get(0).status);
        registry.reconcile(item -> false);
        assertEquals(CloneRegistry.UNINSTALLED, registry.snapshot().get(0).status);
        assertEquals(0, registry.occupiedCount());
    }

    @Test
    public void persistsOrphanedUserNameWhenUserIdIsUnknown() throws Exception {
        File file = new File(temporary.getRoot(), "clones.json");
        CloneRegistry first = new CloneRegistry(file);
        CloneRegistry.Record record = first.reserveSystem("com.example.app", "App");
        first.setSystemUserName(record.id, "clone-unknown");
        first.markOrphaned(record.id, -1, CloneRegistry.MODE_PROFILE, "id unavailable");

        CloneRegistry second = new CloneRegistry(file);
        CloneRegistry.Record restored = second.snapshot().get(0);
        assertEquals(CloneRegistry.ORPHANED, restored.status);
        assertEquals(-1, restored.userId);
        assertEquals("clone-unknown", restored.systemUser);
        assertEquals(1, second.occupiedCount());
    }

    @Test
    public void uncertainRootCheckDoesNotPromotePreparingRecord() throws Exception {
        CloneRegistry registry = new CloneRegistry(new File(temporary.getRoot(), "clones.json"));
        registry.reserveSystem("com.example.app", "App");
        registry.reconcile(item -> { throw new IOException("root unavailable"); });
        assertEquals(CloneRegistry.PREPARING, registry.snapshot().get(0).status);
    }

    @Test
    public void preservesValidRecordsWhenOneRegistryEntryIsMalformed() throws Exception {
        File file = new File(temporary.getRoot(), "clones.json");
        String json = "[{\"id\":1,\"sourcePackage\":\"com.example.app\","
                + "\"clonePackage\":\"com.example.clone\",\"label\":\"App\",\"status\":\"ACTIVE\"},"
                + "{\"invalid\":true}]";
        Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));

        CloneRegistry registry = new CloneRegistry(file);
        assertEquals(1, registry.snapshot().size());
        assertEquals("com.example.app", registry.snapshot().get(0).sourcePackage);
        assertTrue(new File(temporary.getRoot(), "clones.json.partial").exists());
    }
}
