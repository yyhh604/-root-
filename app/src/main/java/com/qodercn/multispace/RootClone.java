package com.qodercn.multispace;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Root 一键真实分身：用 su 建一个系统用户（或复用厂商已有的克隆用户），把应用原样装进去并切过去。
 * 全程不需要电脑；没有 Root 时本类不会被调用。
 */
final class RootClone {

    private RootClone() { }

    private static String su(String... commands) throws Exception {
        Process process = Runtime.getRuntime().exec("su");
        StringBuilder output = new StringBuilder();
        try (OutputStream stdin = process.getOutputStream()) {
            for (String command : commands) {
                stdin.write((command + "\n").getBytes("UTF-8"));
            }
            stdin.write("exit\n".getBytes("UTF-8"));
            stdin.flush();
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) output.append(line).append('\n');
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getErrorStream()))) {
            String line;
            while ((line = reader.readLine()) != null) output.append(line).append('\n');
        }
        process.waitFor();
        return output.toString();
    }

    /** 找一个能装应用的用户：优先厂商克隆/分身用户，其次普通第二用户，都没有就新建。 */
    private static int findOrCreateUser() throws Exception {
        String users = su("pm list users");
        // 先找 CLONE 类型的（厂商应用分身）。
        for (String line : users.split("\n")) {
            if (line.contains("profile.CLONE") || line.contains("usertype.profile.CLONE")) {
                Matcher id = Pattern.compile("UserInfo\\{(\\d+):").matcher(line);
                if (id.find()) return Integer.parseInt(id.group(1));
            }
        }
        // 再找已存在的普通第二用户（10 及以上，排除自己 0）。
        Matcher any = Pattern.compile("UserInfo\\{(\\d+):").matcher(users);
        while (any.find()) {
            int id = Integer.parseInt(any.group(1));
            if (id >= 10 && id != 999) return id;
        }
        String created = su("pm create-user MultiSpace");
        Matcher id = Pattern.compile("id\\s+(\\d+)").matcher(created);
        if (id.find()) return Integer.parseInt(id.group(1));
        throw new Exception("创建用户失败：" + created.trim());
    }

    /**
     * 一键：建/找用户 → 真实安装 → 切过去。返回给界面看的结论文本；抛异常表示失败。
     */
    static String run(String packageName) throws Exception {
        int user = findOrCreateUser();
        String install = su("pm install-existing --user " + user + " " + packageName);
        if (!install.contains("installed for user") && !install.contains("Success")
                && !install.contains("Package " + packageName)) {
            throw new Exception("安装失败：" + install.trim());
        }
        // 把管理器也带过去，方便在那个空间里继续管理。
        su("pm install-existing --user " + user + " com.qodercn.multispace");
        su("am switch-user " + user);
        return "已安装并切换到分身空间（用户 " + user + "）。回到主人空间：设置 → 用户，选回“机主”。";
    }
}
