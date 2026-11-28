package com.qodercn.multispace;

import java.util.Locale;
import java.util.zip.CRC32;

final class ClonePackageName {
    private static final int MAX_ID = 50;

    private ClonePackageName() { }

    static String create(String sourcePackage, int id) throws IllegalArgumentException {
        if (sourcePackage == null || id < 1 || id > MAX_ID) {
            throw new IllegalArgumentException("分身编号必须在 1–50 之间");
        }
        String[] segments = sourcePackage.split("\\.");
        CRC32 crc = new CRC32();
        crc.update(sourcePackage.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long hash = crc.getValue();
        for (int i = segments.length - 1; i >= 0; i--) {
            String segment = segments[i];
            if (segment.length() < 4) continue;
            int width = Math.min(10, segment.length());
            String hashText = Long.toString(hash, 36);
            if (hashText.length() > width - 3) hashText = hashText.substring(hashText.length() - (width - 3));
            String idText = Integer.toString(id, 36);
            if (idText.length() > 2) throw new IllegalArgumentException("分身编号无效");
            String token = "q" + leftPad(hashText, width - 3) + leftPad(idText, 2);
            StringBuilder result = new StringBuilder(sourcePackage);
            result.replace(sourcePackage.length() - segment.length(),
                    sourcePackage.length() - segment.length() + width, token);
            return result.toString().toLowerCase(Locale.ROOT);
        }
        throw new IllegalArgumentException("原包名过短，无法在不改变字符串长度的情况下生成分身包名");
    }

    static boolean looksLikeClone(String packageName) {
        if (packageName == null) return false;
        int separator = packageName.lastIndexOf('.');
        String token = packageName.substring(separator + 1);
        if (token.contains("clone")) return true;
        if (token.length() < 4 || token.length() > 10 || token.charAt(0) != 'q') return false;
        for (int i = 1; i < token.length(); i++) {
            char value = token.charAt(i);
            if (!((value >= 'a' && value <= 'z') || (value >= '0' && value <= '9'))) return false;
        }
        return true;
    }

    private static String leftPad(String value, int width) {
        StringBuilder out = new StringBuilder();
        for (int i = value.length(); i < width; i++) out.append('0');
        return out.append(value).toString();
    }
}
