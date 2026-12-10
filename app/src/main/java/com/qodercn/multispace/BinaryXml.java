package com.qodercn.multispace;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small, dependency-free Android binary XML editor used by the clone pipeline.
 * It deliberately supports only the chunk types emitted by aapt2 for manifests.
 */
final class BinaryXml {
    static final String ANDROID_URI = "http://schemas.android.com/apk/res/android";
    static final int NO_INDEX = 0xffffffff;
    static final int TYPE_STRING = 0x03;
    private static final int TYPE_INT_BOOLEAN = 0x12;

    private static final int XML_TREE = 0x0003;
    private static final int STRING_POOL = 0x0001;
    private static final int START_ELEMENT = 0x0102;
    private static final int END_ELEMENT = 0x0103;

    private BinaryXml() { }

    static byte[] patch(byte[] xml, String expectedSourcePackage, String clonePackage,
                        String cloneLabel, String markerValue) throws IOException {
        return patchInternal(xml, expectedSourcePackage, clonePackage, cloneLabel,
                markerValue, true, false);
    }

    /**
     * Shell clones run the guest app inside the shell process, so the shell has to
     * ask for a large heap; without it a heavy guest is constantly collected.
     */
    static byte[] patchShell(byte[] xml, String expectedSourcePackage, String clonePackage,
                             String cloneLabel, String markerValue) throws IOException {
        return patchInternal(xml, expectedSourcePackage, clonePackage, cloneLabel,
                markerValue, true, true);
    }

    static byte[] patchSplit(byte[] xml, String expectedSourcePackage, String clonePackage) throws IOException {
        return patchInternal(xml, expectedSourcePackage, clonePackage, null, null, false, false);
    }

    private static byte[] patchInternal(byte[] xml, String expectedSourcePackage, String clonePackage,
                                        String cloneLabel, String markerValue,
                                        boolean baseApk, boolean largeHeap) throws IOException {
        if (xml == null || xml.length < 8) {
            throw new IOException("AndroidManifest.xml 为空或格式无效");
        }
        ByteBuffer root = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
        if (root.getShort(0) != XML_TREE || root.getInt(4) != xml.length) {
            throw new IOException("不是有效的 Android 二进制 Manifest");
        }

        List<Chunk> chunks = readChunks(xml);
        Chunk poolChunk = null;
        for (Chunk chunk : chunks) {
            if (chunk.type == STRING_POOL) {
                poolChunk = chunk;
                break;
            }
        }
        if (poolChunk == null) {
            throw new IOException("Manifest 缺少字符串池");
        }
        StringPool pool = StringPool.parse(poolChunk);
        List<Element> elements = readElements(chunks, pool);
        Element manifest = findElement(elements, "manifest");
        Element application = findElement(elements, "application");
        if (manifest == null || (baseApk && application == null)) {
            throw new IOException(baseApk ? "Manifest 缺少 manifest 或 application 节点" : "Manifest 缺少 manifest 节点");
        }
        Attr packageAttr = findAttribute(manifest, null, "package");
        if (packageAttr == null || packageAttr.typedType != TYPE_STRING) {
            throw new IOException("Manifest 缺少可读取的 package 属性");
        }
        String actualSource = pool.getString((int) packageAttr.typedData);
        if (!expectedSourcePackage.equals(actualSource)) {
            throw new IOException("APK 包名与所选应用不一致：" + actualSource);
        }

        Map<Integer, String> replacements = new HashMap<>();
        replacements.put((int) packageAttr.typedData, clonePackage);

        for (Element element : elements) {
            for (Attr attr : element.attributes) {
                if (attr.typedType != TYPE_STRING) continue;
                String oldValue = pool.getString((int) attr.typedData);
                if (oldValue == null) continue;
                String replacement = null;

                if ("sharedUserId".equals(attr.name)) {
                    replacement = clonePackage;
                } else if (isClassAttribute(element.name, attr.name)) {
                    // DEX class descriptors keep their original package. Qualify relative
                    // component names against that package instead of the clone package.
                    replacement = qualifyClassName(oldValue, expectedSourcePackage);
                } else if ("process".equals(attr.name)
                        && (oldValue.equals(expectedSourcePackage)
                        || oldValue.startsWith(expectedSourcePackage + ":"))) {
                    replacement = clonePackage + oldValue.substring(expectedSourcePackage.length());
                } else if ("taskAffinity".equals(attr.name)
                        && (oldValue.equals(expectedSourcePackage)
                        || oldValue.startsWith(expectedSourcePackage + "."))) {
                    replacement = clonePackage + oldValue.substring(expectedSourcePackage.length());
                } else if ("authorities".equals(attr.name)) {
                    replacement = replaceAuthorityList(oldValue, expectedSourcePackage, clonePackage);
                } else if ("targetPackage".equals(attr.name)
                        && oldValue.equals(expectedSourcePackage)) {
                    replacement = clonePackage;
                } else if ("action".equals(element.name)
                        && "name".equals(attr.name)
                        && oldValue.equals(expectedSourcePackage + ".stub_receiver")) {
                    replacement = clonePackage + ".stub_receiver";
                } else if (("uses-permission".equals(element.name)
                        || "uses-permission-sdk-23".equals(element.name)
                        || "permission".equals(element.name)
                        || "permission-group".equals(element.name)
                        || "permission-tree".equals(element.name))
                        && "name".equals(attr.name)
                        && oldValue.startsWith(expectedSourcePackage + ".")) {
                    replacement = clonePackage + oldValue.substring(expectedSourcePackage.length());
                } else if ("package".equals(element.name)
                        && "name".equals(attr.name)
                        && oldValue.equals(expectedSourcePackage)) {
                    replacement = clonePackage;
                } else if (("permission".equals(attr.name)
                        || "readPermission".equals(attr.name)
                        || "writePermission".equals(attr.name))
                        && oldValue.startsWith(expectedSourcePackage + ".")) {
                    replacement = clonePackage + oldValue.substring(expectedSourcePackage.length());
                }

                if (replacement != null && !replacement.equals(oldValue)) {
                    replacements.put((int) attr.typedData, replacement);
                }
            }
        }

        List<String> added = new ArrayList<>();
        int androidUriIndex = -1;
        int labelStringIndex = -1;
        int labelNameIndex = -1;
        int markerNameIndex = -1;
        int markerValueIndex = -1;
        int nameIndex = -1;
        int valueIndex = -1;
        int metaDataIndex = -1;
        int largeHeapIndex = -1;
        int applicationEndOffset = -1;
        if (baseApk) {
            added.add(cloneLabel);
            added.add("label");
            added.add("com.qodercn.multispace.source");
            added.add(markerValue);
            added.add("name");
            added.add("value");
            added.add("meta-data");
            if (largeHeap) added.add("largeHeap");
        }

        StringPool.Rebuilt rebuilt = pool.rebuild(replacements, added);
        if (baseApk) {
            androidUriIndex = rebuilt.index(BinaryXml.ANDROID_URI);
            if (androidUriIndex < 0) {
                throw new IOException("Manifest 未声明 android 命名空间，无法写入分身标记");
            }
            labelStringIndex = rebuilt.index(cloneLabel);
            labelNameIndex = rebuilt.index("label");
            markerNameIndex = rebuilt.index("com.qodercn.multispace.source");
            markerValueIndex = rebuilt.index(markerValue);
            nameIndex = rebuilt.index("name");
            valueIndex = rebuilt.index("value");
            metaDataIndex = rebuilt.index("meta-data");
            largeHeapIndex = largeHeap ? rebuilt.index("largeHeap") : -1;
            if (largeHeap && largeHeapIndex < 0) {
                throw new IOException("无法写入 largeHeap 属性");
            }
            applicationEndOffset = applicationEndOffset(chunks, elements, application);
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream(xml.length + 1024);
        output.write(xml, 0, 8);
        boolean markerInserted = false;
        for (Chunk chunk : chunks) {
            if (chunk.offset == applicationEndOffset && !markerInserted) {
                output.write(metaDataChunk(androidUriIndex, metaDataIndex,
                        markerNameIndex, markerValueIndex, nameIndex, valueIndex));
                markerInserted = true;
            }
            if (chunk.type == STRING_POOL) {
                output.write(rebuilt.bytes);
            } else if (chunk.type == START_ELEMENT) {
                Element element = elementAt(elements, chunk.offset);
                if (element == null) {
                    output.write(chunk.data);
                } else {
                    output.write(rewriteElement(element, rebuilt, replacements,
                            androidUriIndex, baseApk && element == application,
                            labelStringIndex, labelNameIndex,
                            largeHeap, largeHeapIndex));
                }
            } else {
                output.write(chunk.data);
            }
        }
        if (baseApk && !markerInserted) {
            throw new IOException("无法定位 application 结束节点");
        }
        byte[] patched = output.toByteArray();
        ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN).putInt(4, patched.length);
        return patched;
    }

    static String readPackageName(byte[] xml) throws IOException {
        if (xml == null || xml.length < 8) throw new IOException("Manifest 为空");
        ByteBuffer root = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
        if (root.getShort(0) != XML_TREE || root.getInt(4) != xml.length) {
            throw new IOException("Manifest 格式无效");
        }
        StringPool pool = null;
        Attr packageAttr = null;
        for (Chunk chunk : readChunks(xml)) {
            if (chunk.type == STRING_POOL && pool == null) pool = StringPool.parse(chunk);
            if (chunk.type == START_ELEMENT && pool != null) {
                Element e = Element.parse(chunk, pool);
                if ("manifest".equals(e.name)) {
                    packageAttr = findAttribute(e, null, "package");
                    break;
                }
            }
        }
        if (pool == null || packageAttr == null || packageAttr.typedType != TYPE_STRING) {
            throw new IOException("无法读取 Manifest package 属性");
        }
        return pool.getString((int) packageAttr.typedData);
    }

    static ManifestInfo readManifestInfo(byte[] xml) throws IOException {
        if (xml == null || xml.length < 8) throw new IOException("Manifest 为空");
        StringPool pool = null;
        for (Chunk chunk : readChunks(xml)) {
            if (chunk.type == STRING_POOL) {
                pool = StringPool.parse(chunk);
                break;
            }
        }
        if (pool == null) throw new IOException("Manifest 缺少字符串池");

        String packageName = null;
        String label = null;
        int applicationDepth = -1;
        int depth = 0;
        Map<String, String> metadata = new LinkedHashMap<>();
        for (Chunk chunk : readChunks(xml)) {
            if (chunk.type == START_ELEMENT) {
                Element element = Element.parse(chunk, pool);
                depth++;
                if ("manifest".equals(element.name)) {
                    Attr packageAttr = findAttribute(element, null, "package");
                    if (packageAttr != null && packageAttr.typedType == TYPE_STRING) {
                        packageName = pool.getString((int) packageAttr.typedData);
                    }
                } else if ("application".equals(element.name)) {
                    applicationDepth = depth;
                    Attr labelAttr = findAttribute(element, ANDROID_URI, "label");
                    if (labelAttr != null && labelAttr.typedType == TYPE_STRING) {
                        label = pool.getString((int) labelAttr.typedData);
                    }
                } else if ("meta-data".equals(element.name)
                        && applicationDepth > 0 && depth == applicationDepth + 1) {
                    Attr nameAttr = findAttribute(element, ANDROID_URI, "name");
                    Attr valueAttr = findAttribute(element, ANDROID_URI, "value");
                    if (nameAttr != null && valueAttr != null
                            && nameAttr.typedType == TYPE_STRING
                            && valueAttr.typedType == TYPE_STRING) {
                        String name = pool.getString((int) nameAttr.typedData);
                        String value = pool.getString((int) valueAttr.typedData);
                        if (name != null && value != null) metadata.put(name, value);
                    }
                }
            } else if (chunk.type == END_ELEMENT) {
                if (depth == applicationDepth) applicationDepth = -1;
                if (depth > 0) depth--;
            }
        }
        if (packageName == null || packageName.isEmpty()) {
            throw new IOException("无法读取 Manifest package 属性");
        }
        if (applicationDepth >= 0) throw new IOException("application 节点未闭合");
        return new ManifestInfo(packageName, label, metadata);
    }

    static final class ManifestInfo {
        final String packageName;
        final String label;
        final Map<String, String> metadata;

        ManifestInfo(String packageName, String label, Map<String, String> metadata) {
            this.packageName = packageName;
            this.label = label;
            this.metadata = metadata;
        }
    }

    private static boolean isClassAttribute(String elementName, String attributeName) {
        if ("name".equals(attributeName)) {
            return "application".equals(elementName)
                    || "activity".equals(elementName)
                    || "activity-alias".equals(elementName)
                    || "service".equals(elementName)
                    || "receiver".equals(elementName)
                    || "provider".equals(elementName)
                    || "instrumentation".equals(elementName);
        }
        if ("application".equals(elementName)) {
            return "appComponentFactory".equals(attributeName)
                    || "backupAgent".equals(attributeName)
                    || "manageSpaceActivity".equals(attributeName);
        }
        if ("activity".equals(elementName) || "activity-alias".equals(elementName)) {
            return "parentActivityName".equals(attributeName);
        }
        return "activity-alias".equals(elementName)
                && "targetActivity".equals(attributeName);
    }

    private static String qualifyClassName(String value, String sourcePackage) {
        if (value == null || value.isEmpty()) return value;
        if (value.startsWith(".")) return sourcePackage + value;
        if (value.indexOf('.') < 0) return sourcePackage + "." + value;
        // Fully qualified classes, including androidx and other library classes,
        // already match the descriptors stored in the APK's DEX files.
        return value;
    }

    private static String replaceAuthorityList(String value, String source, String clone) {
        String[] parts = value.split(";", -1);
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            if (parts[i].equals(source) || parts[i].startsWith(source + ".")) {
                parts[i] = clone + parts[i].substring(source.length());
            } else {
                // Authorities do not have to start with the app package. Rename those too
                // so installing a clone cannot collide with the original provider.
                parts[i] = clone + "." + parts[i];
            }
        }
        return String.join(";", parts);
    }

    private static byte[] rewriteElement(Element element, StringPool.Rebuilt rebuilt,
                                         Map<Integer, String> replacements, int androidUriIndex,
                                         boolean isApplication, int labelStringIndex,
                                         int labelNameIndex, boolean largeHeap,
                                         int largeHeapIndex) throws IOException {
        List<Attr> attrs = new ArrayList<>();
        Attr existingLabel = null;
        Attr existingLargeHeap = null;
        for (Attr old : element.attributes) {
            // A clone must never inherit the source app's shared UID.
            if ("sharedUserId".equals(old.name)) continue;
            Attr attr = new Attr(old);
            if (attr.typedType == TYPE_STRING) {
                int oldIndex = (int) attr.typedData;
                String replacement = replacements.get(oldIndex);
                if (replacement != null) {
                    int newIndex = rebuilt.index(replacement);
                    attr.rawValue = newIndex;
                    attr.typedData = newIndex;
                }
            }
            if (isApplication && "label".equals(attr.name)) existingLabel = attr;
            if (isApplication && "largeHeap".equals(attr.name)) existingLargeHeap = attr;
            attrs.add(attr);
        }
        if (isApplication) {
            if (existingLabel == null) {
                existingLabel = new Attr(androidUriIndex, labelNameIndex,
                        labelStringIndex, labelStringIndex);
                attrs.add(existingLabel);
            }
            existingLabel.rawValue = labelStringIndex;
            existingLabel.typedType = TYPE_STRING;
            existingLabel.typedData = labelStringIndex;
        }
        if (isApplication && largeHeap) {
            if (existingLargeHeap == null) {
                existingLargeHeap = new Attr(androidUriIndex, largeHeapIndex,
                        NO_INDEX, 0xffffffff);
                existingLargeHeap.typedType = TYPE_INT_BOOLEAN;
                attrs.add(existingLargeHeap);
            }
            existingLargeHeap.rawValue = NO_INDEX;
            existingLargeHeap.typedType = TYPE_INT_BOOLEAN;
            existingLargeHeap.typedData = 0xffffffff;
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // Re-create the header because the attribute count changes the chunk size.
        writeShort(out, START_ELEMENT);
        writeShort(out, 16);
        writeInt(out, 36 + attrs.size() * 20);
        out.write(element.chunk.data, 8, 8);
        writeInt(out, NO_INDEX);
        int nameIndex = rebuilt.index(element.name);
        if (nameIndex < 0) throw new IOException("无法重建节点：" + element.name);
        writeInt(out, nameIndex);
        writeShort(out, 20);
        writeShort(out, 20);
        writeShort(out, attrs.size());
        out.write(element.chunk.data, 16 + 14, 6);
        for (Attr attr : attrs) {
            writeInt(out, attr.nsIndex);
            writeInt(out, attr.nameIndex);
            writeInt(out, attr.rawValue);
            writeShort(out, 8);
            out.write(0);
            out.write((byte) attr.typedType);
            writeInt(out, attr.typedData);
        }
        return out.toByteArray();
    }

    private static byte[] metaDataChunk(int androidUriIndex, int metaDataIndex,
                                        int markerNameIndex, int markerValueIndex,
                                        int nameIndex, int valueIndex) throws IOException {
        ByteArrayOutputStream start = new ByteArrayOutputStream();
        writeShort(start, START_ELEMENT);
        writeShort(start, 16);
        writeInt(start, 76);
        writeInt(start, 1);
        writeInt(start, NO_INDEX);
        writeInt(start, NO_INDEX);
        writeInt(start, metaDataIndex);
        writeShort(start, 20);
        writeShort(start, 20);
        writeShort(start, 2);
        writeShort(start, 0);
        writeShort(start, 0);
        writeShort(start, 0);
        writeInt(start, androidUriIndex);
        writeInt(start, nameIndex);
        writeInt(start, markerNameIndex);
        writeShort(start, 8);
        start.write(0);
        start.write(TYPE_STRING);
        writeInt(start, markerNameIndex);
        writeInt(start, androidUriIndex);
        writeInt(start, valueIndex);
        writeInt(start, markerValueIndex);
        writeShort(start, 8);
        start.write(0);
        start.write(TYPE_STRING);
        writeInt(start, markerValueIndex);

        ByteArrayOutputStream end = new ByteArrayOutputStream();
        writeShort(end, END_ELEMENT);
        writeShort(end, 16);
        writeInt(end, 24);
        writeInt(end, 1);
        writeInt(end, NO_INDEX);
        writeInt(end, NO_INDEX);
        writeInt(end, metaDataIndex);

        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(start.toByteArray());
        all.write(end.toByteArray());
        return all.toByteArray();
    }

    private static List<Chunk> readChunks(byte[] xml) throws IOException {
        List<Chunk> result = new ArrayList<>();
        int offset = 8;
        while (offset < xml.length) {
            if (offset + 8 > xml.length) throw new IOException("Manifest 块头被截断");
            ByteBuffer b = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
            int type = b.getShort(offset) & 0xffff;
            int headerSize = b.getShort(offset + 2) & 0xffff;
            int size = b.getInt(offset + 4);
            if (size < headerSize || headerSize < 8 || offset + size > xml.length) {
                throw new IOException("Manifest 块长度无效，偏移 " + offset);
            }
            byte[] data = new byte[size];
            System.arraycopy(xml, offset, data, 0, size);
            result.add(new Chunk(type, headerSize, offset, data));
            offset += size;
        }
        return result;
    }

    private static List<Element> readElements(List<Chunk> chunks, StringPool pool) throws IOException {
        List<Element> result = new ArrayList<>();
        for (Chunk chunk : chunks) {
            if (chunk.type == START_ELEMENT) result.add(Element.parse(chunk, pool));
        }
        return result;
    }

    private static Element findElement(List<Element> elements, String name) {
        for (Element e : elements) if (name.equals(e.name)) return e;
        return null;
    }

    private static Element elementAt(List<Element> elements, int offset) {
        for (Element e : elements) if (e.chunk.offset == offset) return e;
        return null;
    }

    private static Attr findAttribute(Element element, String namespace, String name) {
        for (Attr attr : element.attributes) {
            if (name.equals(attr.name) && (namespace == null || namespace.equals(attr.namespace))) return attr;
        }
        return null;
    }

    private static int applicationEndOffset(List<Chunk> chunks, List<Element> elements, Element application) {
        int passDepth = 0;
        boolean passInside = false;
        int endOffset = -1;
        // The caller has already parsed start nodes. End offsets are recovered from
        // the enclosing chunk stream stored on the application element.
        Element current = null;
        for (Chunk chunk : chunks) {
            if (chunk.type == START_ELEMENT) {
                current = elementAt(elements, chunk.offset);
                if (current == application) {
                    passInside = true;
                    passDepth = 1;
                } else if (passInside) {
                    passDepth++;
                }
            } else if (chunk.type == END_ELEMENT && passInside) {
                passDepth--;
                if (passDepth == 0) {
                    endOffset = chunk.offset;
                    break;
                }
            }
        }
        if (endOffset < 0) throw new IllegalStateException("application 节点未闭合");
        return endOffset;
    }

    private static void writeShort(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >>> 8) & 0xff);
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >>> 8) & 0xff);
        out.write((value >>> 16) & 0xff);
        out.write((value >>> 24) & 0xff);
    }

    private static void writeLong(ByteArrayOutputStream out, long value) {
        writeInt(out, (int) value);
        writeInt(out, (int) (value >>> 32));
    }

    private static final class Chunk {
        final int type;
        final int headerSize;
        final int offset;
        final byte[] data;

        Chunk(int type, int headerSize, int offset, byte[] data) {
            this.type = type;
            this.headerSize = headerSize;
            this.offset = offset;
            this.data = data;
        }
    }

    private static final class Element {
        final Chunk chunk;
        final String name;
        final List<Attr> attributes;

        Element(Chunk chunk, String name, List<Attr> attributes) {
            this.chunk = chunk;
            this.name = name;
            this.attributes = attributes;
        }

        static Element parse(Chunk chunk, StringPool pool) throws IOException {
            if (chunk.headerSize < 16 || chunk.data.length < 36) {
                throw new IOException("Manifest 元素块头无效");
            }
            ByteBuffer b = ByteBuffer.wrap(chunk.data).order(ByteOrder.LITTLE_ENDIAN);
            int ext = chunk.headerSize;
            int nameIndex = b.getInt(ext + 4);
            int attributeStart = b.getShort(ext + 8) & 0xffff;
            int attributeSize = b.getShort(ext + 10) & 0xffff;
            int attributeCount = b.getShort(ext + 12) & 0xffff;
            if (attributeSize < 20 || ext + attributeStart + attributeSize * attributeCount > chunk.data.length) {
                throw new IOException("Manifest 属性表长度无效：" + pool.getString(nameIndex));
            }
            String name = pool.getString(nameIndex);
            List<Attr> attributes = new ArrayList<>();
            for (int i = 0; i < attributeCount; i++) {
                int p = ext + attributeStart + i * attributeSize;
                int nsIndex = b.getInt(p);
                int attrNameIndex = b.getInt(p + 4);
                int rawValue = b.getInt(p + 8);
                int typedSize = b.getShort(p + 12) & 0xffff;
                int typedData = b.getInt(p + 16);
                if (typedSize < 8) throw new IOException("Manifest 属性值长度无效");
                String namespace = nsIndex == NO_INDEX ? "" : pool.getString(nsIndex);
                String attrName = pool.getString(attrNameIndex);
                Attr attr = new Attr(nsIndex, attrNameIndex, rawValue, typedData,
                        namespace == null ? "" : namespace, attrName);
                attr.typedType = chunk.data[p + 15] & 0xff;
                attributes.add(attr);
            }
            return new Element(chunk, name, attributes);
        }
    }

    private static final class Attr {
        final int nsIndex;
        final int nameIndex;
        final String namespace;
        final String name;
        int rawValue;
        int typedType;
        int typedData;

        Attr(int nsIndex, int nameIndex, int rawValue, int typedData) {
            this.nsIndex = nsIndex;
            this.nameIndex = nameIndex;
            this.rawValue = rawValue;
            this.typedData = typedData;
            this.namespace = "";
            this.name = "";
            this.typedType = TYPE_STRING;
        }

        Attr(int nsIndex, int nameIndex, int rawValue, int typedData,
             String namespace, String name) {
            this.nsIndex = nsIndex;
            this.nameIndex = nameIndex;
            this.rawValue = rawValue;
            this.typedData = typedData;
            this.namespace = namespace;
            this.name = name;
        }

        Attr(Attr old) {
            this.nsIndex = old.nsIndex;
            this.nameIndex = old.nameIndex;
            this.rawValue = old.rawValue;
            this.typedData = old.typedData;
            this.typedType = old.typedType;
            this.namespace = old.namespace;
            this.name = old.name;
        }
    }

    private static final class StringPool {
        final List<String> strings;
        final byte[] styles;
        final boolean utf8;

        private StringPool(List<String> strings, byte[] styles, boolean utf8) {
            this.strings = strings;
            this.styles = styles;
            this.utf8 = utf8;
        }

        static StringPool parse(Chunk chunk) throws IOException {
            ByteBuffer b = ByteBuffer.wrap(chunk.data).order(ByteOrder.LITTLE_ENDIAN);
            if (chunk.headerSize < 28 || chunk.data.length < 28) {
                throw new IOException("字符串池块头无效");
            }
            int stringCount = b.getInt(8);
            int styleCount = b.getInt(12);
            int flags = b.getInt(16);
            int stringsStart = b.getInt(20);
            int stylesStart = b.getInt(24);
            if (stringCount < 0 || stringCount > 1_000_000 || stringsStart < 0
                    || stringsStart > chunk.data.length) {
                throw new IOException("字符串池长度无效");
            }
            boolean isUtf8 = (flags & 0x100) != 0;
            List<String> strings = new ArrayList<>(stringCount);
            for (int i = 0; i < stringCount; i++) {
                int offset = b.getInt(chunk.headerSize + i * 4);
                int p = stringsStart + offset;
                if (p < 0 || p >= chunk.data.length) throw new IOException("字符串偏移越界");
                strings.add(isUtf8 ? readUtf8(chunk.data, p) : readUtf16(chunk.data, p));
            }
            byte[] styles = new byte[0];
            if (styleCount > 0) {
                if (stylesStart <= 0 || stylesStart >= chunk.data.length) {
                    throw new IOException("字符串样式偏移无效");
                }
                styles = new byte[chunk.data.length - stylesStart];
                System.arraycopy(chunk.data, stylesStart, styles, 0, styles.length);
            }
            return new StringPool(strings, styles, isUtf8);
        }

        String getString(int index) {
            return index >= 0 && index < strings.size() ? strings.get(index) : null;
        }

        Rebuilt rebuild(Map<Integer, String> replacements, List<String> added) {
            List<String> output = new ArrayList<>(strings.size() + added.size());
            for (int i = 0; i < strings.size(); i++) {
                output.add(replacements.containsKey(i) ? replacements.get(i) : strings.get(i));
            }
            for (String value : added) {
                if (!output.contains(value)) output.add(value);
            }
            return new Rebuilt(output, styles);
        }

        private static String readUtf8(byte[] data, int offset) throws IOException {
            int[] lengths = readUtf8Length(data, offset);
            int chars = lengths[0];
            int bytes = lengths[1];
            int start = offset + lengths[2];
            if (start + bytes > data.length) throw new IOException("UTF-8 字符串被截断");
            String value = new String(data, start, bytes, StandardCharsets.UTF_8);
            if (value.length() != chars) throw new IOException("UTF-8 字符串长度不匹配");
            return value;
        }

        private static int[] readUtf8Length(byte[] data, int p) throws IOException {
            int first = data[p] & 0xff;
            int used = 1;
            if (first >= 0x80) {
                if (p + 1 >= data.length) throw new IOException("扩展 UTF-8 长度被截断");
                first = ((first & 0x7f) << 8) | (data[p + 1] & 0xff);
                used = 2;
            }
            if (p + used >= data.length) throw new IOException("UTF-8 字节长度缺失");
            int second = data[p + used] & 0xff;
            int used2 = 1;
            if (second >= 0x80) {
                if (p + used + 1 >= data.length) throw new IOException("扩展 UTF-8 字节长度被截断");
                second = ((second & 0x7f) << 8) | (data[p + used + 1] & 0xff);
                used2 = 2;
            }
            return new int[] { first, second, used + used2 };
        }

        private static String readUtf16(byte[] data, int offset) throws IOException {
            int[] result = readUtf16Length(data, offset);
            int units = result[0];
            int p = offset + result[1];
            if (p + units * 2 > data.length) throw new IOException("UTF-16 字符串被截断");
            char[] chars = new char[units];
            for (int i = 0; i < units; i++) {
                chars[i] = (char) ((data[p + i * 2] & 0xff) | ((data[p + i * 2 + 1] & 0xff) << 8));
            }
            if (p + units * 2 + 2 > data.length) throw new IOException("UTF-16 结束符缺失");
            return new String(chars);
        }

        private static int[] readUtf16Length(byte[] data, int p) throws IOException {
            if (p + 2 > data.length) throw new IOException("UTF-16 字符串长度缺失");
            // UTF-16 string lengths occupy a little-endian u16, even for short strings.
            int first = (data[p] & 0xff) | ((data[p + 1] & 0xff) << 8);
            int used = 2;
            if ((first & 0x8000) != 0) {
                if (p + 4 > data.length) throw new IOException("扩展 UTF-16 长度被截断");
                first = ((first & 0x7fff) << 16)
                        | ((data[p + 2] & 0xff) << 8) | (data[p + 3] & 0xff);
                used = 4;
            }
            return new int[] { first, used };
        }

        private static final class Rebuilt {
            final byte[] bytes;
            private final List<String> strings;

            Rebuilt(List<String> strings, byte[] styles) {
                this.strings = strings;
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                for (String value : strings) {
                    byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
                    writeUtf8Length(data, value.length());
                    writeUtf8Length(data, encoded.length);
                    data.write(encoded, 0, encoded.length);
                    data.write(0);
                }
                while (data.size() % 4 != 0) data.write(0);
                byte[] stringData = data.toByteArray();

                int headerSize = 28;
                int offsetArraySize = align4(strings.size() * 4);
                int stringsStart = headerSize + offsetArraySize;
                int stylesStart = styles.length == 0 ? 0 : align4(stringsStart + stringData.length);
                int size = styles.length == 0
                        ? stringsStart + stringData.length
                        : stylesStart + styles.length;
                ByteArrayOutputStream out = new ByteArrayOutputStream(size);
                writeShort(out, STRING_POOL);
                writeShort(out, headerSize);
                writeInt(out, size);
                writeInt(out, strings.size());
                writeInt(out, styles.length == 0 ? 0 : styles.length / 4);
                writeInt(out, 0x100);
                writeInt(out, stringsStart);
                writeInt(out, stylesStart);
                int[] offsets = new int[strings.size()];
                int cursor = 0;
                for (int i = 0; i < strings.size(); i++) {
                    offsets[i] = cursor;
                    byte[] encoded = strings.get(i).getBytes(StandardCharsets.UTF_8);
                    cursor += utf8LengthSize(strings.get(i).length());
                    cursor += utf8LengthSize(encoded.length);
                    cursor += encoded.length + 1;
                }
                for (int offset : offsets) writeInt(out, offset);
                while (out.size() < stringsStart) out.write(0);
                out.write(stringData, 0, stringData.length);
                while (out.size() < stylesStart) out.write(0);
                out.write(styles, 0, styles.length);
                bytes = out.toByteArray();
            }

            int index(String value) {
                return strings.indexOf(value);
            }

            private static void writeUtf8Length(ByteArrayOutputStream out, int length) {
                if (length <= 0x7f) {
                    out.write(length);
                } else if (length <= 0x7fff) {
                    out.write((length >>> 8) | 0x80);
                    out.write(length & 0xff);
                } else {
                    throw new IllegalArgumentException("Manifest 字符串超过 UTF-8 长度编码上限");
                }
            }

            private static int utf8LengthSize(int length) {
                return length <= 0x7f ? 1 : 2;
            }
        }
    }

    private static int align4(int value) {
        return (value + 3) & ~3;
    }
}
