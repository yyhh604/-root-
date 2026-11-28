package com.qodercn.multispace;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class BinaryXmlTest {
    private static final String SOURCE = "com.example.messenger";
    private static final String CLONE = ClonePackageName.create(SOURCE, 7);

    @Test
    public void patchesPackagePermissionsAuthoritiesLabelAndMarker() throws Exception {
        byte[] original = manifest();
        assertEquals(SOURCE, BinaryXml.readPackageName(original));
        String marker = "1|" + SOURCE + "|7";
        byte[] patched = BinaryXml.patch(original, SOURCE, CLONE, "Messenger · 分身 7",
                marker);
        assertEquals(CLONE, BinaryXml.readPackageName(patched));
        BinaryXml.ManifestInfo info = BinaryXml.readManifestInfo(patched);
        assertEquals(CLONE, info.packageName);
        assertEquals("Messenger · 分身 7", info.label);
        assertEquals(marker, info.metadata.get(CloneInventory.MARKER_KEY));
        String raw = new String(patched, StandardCharsets.UTF_8);
        assertTrue(raw.contains(CLONE));
        assertTrue(raw.contains(CLONE + ".permission"));
        assertTrue(raw.contains(CLONE + ".provider;" + CLONE + ".provider2;"
                + CLONE + ".com.external.third"));
        assertTrue(raw.contains(SOURCE + ".MainProvider"));
        assertTrue(raw.contains(SOURCE + ".MainActivity"));
        assertTrue(raw.contains(SOURCE + ".Launcher"));
        assertTrue(raw.contains(SOURCE + ".AppFactory"));
        assertTrue(raw.contains(SOURCE + ".BackupAgent"));
        assertTrue(raw.contains(SOURCE + ".ManageSpace"));
        assertTrue(raw.contains(CLONE + ".task_affinity"));
        assertTrue(raw.contains(CLONE + ":worker"));
        assertTrue(raw.contains(CLONE + ".stub_receiver"));
        assertFalse(raw.contains(CLONE + ".MainActivity"));
        assertFalse(raw.contains(CLONE + ".MainProvider"));
        assertFalse(raw.contains(CLONE + ".AppFactory"));
        assertTrue(raw.contains("Messenger · 分身 7"));
        assertTrue(raw.contains("com.qodercn.multispace.source"));
        assertTrue(raw.contains(marker));
    }

    @Test
    public void patchesSplitManifestWithoutApplicationNode() throws Exception {
        List<String> strings = new ArrayList<>();
        int manifest = add(strings, "manifest");
        int packageName = add(strings, "package");
        int source = add(strings, SOURCE);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0003); leShort(out, 8); leInt(out, 0);
        out.write(stringPool(strings));
        out.write(startElement(-1, manifest, new Attr[] {
                new Attr(-1, packageName, source, 0x03, source)
        }));
        out.write(endElement(-1, manifest));
        byte[] bytes = out.toByteArray();
        java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(4, bytes.length);
        byte[] patched = BinaryXml.patchSplit(bytes, SOURCE, CLONE);
        assertEquals(CLONE, BinaryXml.readPackageName(patched));

        List<String> splitStrings = new ArrayList<>();
        int splitAndroid = add(splitStrings, "android");
        int splitUri = add(splitStrings, BinaryXml.ANDROID_URI);
        int splitManifest = add(splitStrings, "manifest");
        int splitPackageName = add(splitStrings, "package");
        int splitSource = add(splitStrings, SOURCE);
        int splitApplication = add(splitStrings, "application");
        int splitLabel = add(splitStrings, "label");
        ByteArrayOutputStream splitOut = new ByteArrayOutputStream();
        leShort(splitOut, 0x0003); leShort(splitOut, 8); leInt(splitOut, 0);
        splitOut.write(stringPool(splitStrings));
        splitOut.write(startNamespace(splitAndroid, splitUri));
        splitOut.write(startElement(-1, splitManifest, new Attr[] {
                new Attr(-1, splitPackageName, splitSource, 0x03, splitSource)
        }));
        splitOut.write(startElement(-1, splitApplication, new Attr[] {
                new Attr(splitUri, splitLabel, -1, 0x01, 0x7f010000)
        }));
        splitOut.write(endElement(-1, splitApplication));
        splitOut.write(endElement(-1, splitManifest));
        splitOut.write(endNamespace(splitAndroid, splitUri));
        byte[] splitBytes = splitOut.toByteArray();
        java.nio.ByteBuffer.wrap(splitBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(4, splitBytes.length);
        byte[] patchedWithApplication = BinaryXml.patchSplit(splitBytes, SOURCE, CLONE);
        assertEquals(CLONE, BinaryXml.readPackageName(patchedWithApplication));
    }

    @Test
    public void parsesRealAaptManifest() throws Exception {
        byte[] realManifest;
        try (java.io.InputStream input = getClass().getResourceAsStream("/manager_manifest.xml")) {
            assertNotNull(input);
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            realManifest = output.toByteArray();
        }
        assertEquals("com.qodercn.multispace", BinaryXml.readPackageName(realManifest));
        String clone = ClonePackageName.create("com.qodercn.multispace", 9);
        byte[] patched = BinaryXml.patch(realManifest, "com.qodercn.multispace", clone,
                "分身工坊 · 分身 9", "1|com.qodercn.multispace|9");
        assertEquals(clone, BinaryXml.readPackageName(patched));
        assertTrue(new String(patched, StandardCharsets.UTF_8).contains("com.qodercn.multispace.source"));
    }

    @Test
    public void outputCanBeWrittenAndReadAgain() throws Exception {
        byte[] patched = BinaryXml.patch(manifest(), SOURCE, CLONE, "Clone", "1|" + SOURCE + "|7");
        Path path = Files.createTempFile("patched_manifest", ".xml");
        Files.write(path, patched);
        assertEquals(CLONE, BinaryXml.readPackageName(Files.readAllBytes(path)));
        Files.delete(path);
    }

    static byte[] manifest() throws Exception {
        List<String> strings = new ArrayList<>();
        int android = add(strings, "android");
        int uri = add(strings, BinaryXml.ANDROID_URI);
        int manifest = add(strings, "manifest");
        int packageName = add(strings, "package");
        int source = add(strings, SOURCE);
        int sharedUserId = add(strings, "sharedUserId");
        int application = add(strings, "application");
        int label = add(strings, "label");
        int taskAffinity = add(strings, "taskAffinity");
        int affinityValue = add(strings, SOURCE + ".task_affinity");
        int process = add(strings, "process");
        int processValue = add(strings, SOURCE + ":worker");
        int appComponentFactory = add(strings, "appComponentFactory");
        int factoryClass = add(strings, ".AppFactory");
        int backupAgent = add(strings, "backupAgent");
        int backupClass = add(strings, SOURCE + ".BackupAgent");
        int manageSpaceActivity = add(strings, "manageSpaceActivity");
        int manageSpaceClass = add(strings, "ManageSpace");
        int activity = add(strings, "activity");
        int mainActivity = add(strings, SOURCE + ".MainActivity");
        int activityAlias = add(strings, "activity-alias");
        int action = add(strings, "action");
        int stubReceiver = add(strings, SOURCE + ".stub_receiver");
        int aliasClass = add(strings, ".Launcher");
        int targetActivity = add(strings, "targetActivity");
        int parentActivityName = add(strings, "parentActivityName");
        int usesPermission = add(strings, "uses-permission");
        int name = add(strings, "name");
        int permission = add(strings, SOURCE + ".permission");
        int provider = add(strings, "provider");
        int authorities = add(strings, "authorities");
        int authorityValue = add(strings, SOURCE + ".provider;" + SOURCE + ".provider2;com.external.third");
        int providerClass = add(strings, ".MainProvider");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0003);
        leShort(out, 8);
        leInt(out, 0);
        out.write(stringPool(strings));
        out.write(startNamespace(android, uri));
        out.write(startElement(-1, manifest, new Attr[] {
                new Attr(-1, packageName, source, 0x03, source),
                new Attr(-1, sharedUserId, source, 0x03, source)
        }));
        out.write(startElement(-1, application, new Attr[] {
                new Attr(uri, label, -1, 0x01, 0x7f010000),
                new Attr(uri, taskAffinity, affinityValue, 0x03, affinityValue),
                new Attr(uri, appComponentFactory, factoryClass, 0x03, factoryClass),
                new Attr(uri, backupAgent, backupClass, 0x03, backupClass),
                new Attr(uri, manageSpaceActivity, manageSpaceClass, 0x03, manageSpaceClass)
        }));
        out.write(startElement(-1, activity, new Attr[] {
                new Attr(uri, name, mainActivity, 0x03, mainActivity),
                new Attr(uri, process, processValue, 0x03, processValue),
                new Attr(uri, parentActivityName, mainActivity, 0x03, mainActivity)
        }));
        out.write(endElement(-1, activity));
        out.write(startElement(-1, activityAlias, new Attr[] {
                new Attr(uri, name, aliasClass, 0x03, aliasClass),
                new Attr(uri, targetActivity, mainActivity, 0x03, mainActivity),
                new Attr(uri, parentActivityName, mainActivity, 0x03, mainActivity)
        }));
        out.write(endElement(-1, activityAlias));
        out.write(startElement(-1, usesPermission, new Attr[] {
                new Attr(uri, name, permission, 0x03, permission)
        }));
        out.write(endElement(-1, usesPermission));
        out.write(startElement(-1, action, new Attr[] {
                new Attr(uri, name, stubReceiver, 0x03, stubReceiver)
        }));
        out.write(endElement(-1, action));
        out.write(startElement(-1, provider, new Attr[] {
                new Attr(uri, name, providerClass, 0x03, providerClass),
                new Attr(uri, authorities, authorityValue, 0x03, authorityValue)
        }));
        out.write(endElement(-1, provider));
        out.write(endElement(-1, application));
        out.write(endElement(-1, manifest));
        out.write(endNamespace(android, uri));
        byte[] bytes = out.toByteArray();
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(4, bytes.length);
        return bytes;
    }

    private static int add(List<String> strings, String value) {
        int index = strings.indexOf(value);
        if (index < 0) {
            strings.add(value);
            return strings.size() - 1;
        }
        return index;
    }

    private static byte[] stringPool(List<String> strings) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (String value : strings) {
            byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
            data.write(value.length());
            data.write(encoded.length);
            data.write(encoded);
            data.write(0);
        }
        while (data.size() % 4 != 0) data.write(0);
        int start = 28 + ((strings.size() * 4 + 3) & ~3);
        int size = start + data.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0001);
        leShort(out, 28);
        leInt(out, size);
        leInt(out, strings.size());
        leInt(out, 0);
        leInt(out, 0x100);
        leInt(out, start);
        leInt(out, 0);
        int offset = 0;
        for (String value : strings) {
            leInt(out, offset);
            byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
            offset += 2 + encoded.length + 1;
        }
        while (out.size() < start) out.write(0);
        out.write(data.toByteArray());
        return out.toByteArray();
    }

    private static byte[] startNamespace(int prefix, int uri) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0100); leShort(out, 16); leInt(out, 24); leInt(out, 1); leInt(out, -1);
        leInt(out, prefix); leInt(out, uri);
        return out.toByteArray();
    }

    private static byte[] endNamespace(int prefix, int uri) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0101); leShort(out, 16); leInt(out, 24); leInt(out, 1); leInt(out, -1);
        leInt(out, prefix); leInt(out, uri);
        return out.toByteArray();
    }

    private static byte[] startElement(int ns, int name, Attr[] attrs) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0102); leShort(out, 16); leInt(out, 36 + attrs.length * 20);
        leInt(out, 1); leInt(out, -1); leInt(out, ns); leInt(out, name);
        leShort(out, 20); leShort(out, 20); leShort(out, attrs.length);
        leShort(out, 0); leShort(out, 0); leShort(out, 0);
        for (Attr attr : attrs) {
            leInt(out, attr.ns); leInt(out, attr.name); leInt(out, attr.raw);
            leShort(out, 8); out.write(0); out.write(attr.type); leInt(out, attr.value);
        }
        return out.toByteArray();
    }

    private static byte[] endElement(int ns, int name) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        leShort(out, 0x0103); leShort(out, 16); leInt(out, 24);
        leInt(out, 1); leInt(out, -1); leInt(out, ns); leInt(out, name);
        return out.toByteArray();
    }

    private static void leShort(ByteArrayOutputStream out, int value) {
        out.write(value); out.write(value >>> 8);
    }

    private static void leInt(ByteArrayOutputStream out, int value) {
        out.write(value); out.write(value >>> 8); out.write(value >>> 16); out.write(value >>> 24);
    }

    private static final class Attr {
        final int ns, name, raw, type, value;
        Attr(int ns, int name, int raw, int type, int value) {
            this.ns = ns; this.name = name; this.raw = raw; this.type = type; this.value = value;
        }
    }
}
