package com.qodercn.multispace;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RootManager {
    static final class Result {
        final int exitCode;
        final String output;

        Result(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }

        boolean isSuccess() {
            return exitCode == 0;
        }
    }

    static final class UserInfo {
        final int id;
        final String name;

        UserInfo(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    static final class UnidentifiedCreatedUserException extends IOException {
        final String name;

        UnidentifiedCreatedUserException(String name, String output) {
            super("系统报告创建成功，但无法识别新用户编号：" + cleanError(output));
            this.name = name;
        }

        UnidentifiedCreatedUserException(String name, Exception cause) {
            super("系统报告创建成功，但无法识别新用户编号", cause);
            this.name = name;
        }
    }

    enum InstallationState {
        PRESENT, ABSENT, UNKNOWN
    }

    private RootManager() { }

    /** Cached result of a bounded Root probe; refreshed by invalidateRootCache(). */
    private static volatile Boolean rootAvailable;

    /**
     * Bounded Root probe used to choose between silent installation (Root) and the
     * system installer dialog (no Root). Never blocks longer than the timeout.
     */
    static boolean isRootAvailable() {
        Boolean cached = rootAvailable;
        if (cached != null) return cached;
        // Never block the UI thread on a Root prompt; the background refresh fills the cache.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return false;
        boolean detected = probeRoot(6_000L);
        rootAvailable = detected;
        return detected;
    }

    static void invalidateRootCache() {
        rootAvailable = null;
    }

    /** Outcome of an explicit, user initiated Root request. */
    static final class RootRequest {
        enum State { GRANTED, DENIED, NO_SUPERUSER }

        final State state;
        final String detail;

        RootRequest(State state, String detail) {
            this.state = state;
            this.detail = detail;
        }

        boolean isGranted() {
            return state == State.GRANTED;
        }
    }

    /**
     * Asks the superuser manager (Magisk, KernelSU, APatch) for permission. The first
     * call raises its prompt; a recorded grant answers immediately. Blocking, so call
     * it off the main thread with a timeout generous enough for a human to tap.
     */
    static RootRequest requestRoot(long timeoutMillis) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
            if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
                return new RootRequest(RootRequest.State.DENIED,
                        "等待授权超时。请解锁屏幕后重新点击“获取 Root 权限”，"
                                + "并在超级用户弹窗中点击“允许”。");
            }
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null && output.length() < 4096) {
                    output.append(line).append('\n');
                }
            }
            String text = output.toString();
            if (text.contains("uid=0")) {
                rootAvailable = Boolean.TRUE;
                return new RootRequest(RootRequest.State.GRANTED, text.trim());
            }
            String lower = text.toLowerCase(Locale.ROOT);
            if (lower.contains("not allowed") || lower.contains("denied")
                    || lower.contains("permission")) {
                rootAvailable = Boolean.FALSE;
                return new RootRequest(RootRequest.State.DENIED,
                        "超级用户管理器拒绝了本次请求：" + cleanError(text));
            }
            rootAvailable = Boolean.FALSE;
            return new RootRequest(RootRequest.State.DENIED,
                    "没有拿到 Root 身份：" + cleanError(text));
        } catch (Exception error) {
            rootAvailable = Boolean.FALSE;
            // No su binary at all: the device simply is not rooted, which is a normal state.
            boolean missing = error instanceof java.io.IOException;
            return new RootRequest(missing ? RootRequest.State.NO_SUPERUSER : RootRequest.State.DENIED,
                    missing ? "当前设备没有 su 命令，也没有安装面具一类的超级用户管理器。"
                            : "申请失败：" + error);
        } finally {
            if (process != null) process.destroy();
        }
    }

    private static boolean probeRoot(long timeoutMillis) {
        Process process = null;
        try {
            process = new ProcessBuilder("su").redirectErrorStream(true).start();
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    process.getOutputStream(), StandardCharsets.UTF_8)) {
                writer.write("id\nexit\n");
                writer.flush();
            }
            if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) return false;
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null && output.length() < 4096) {
                    output.append(line);
                }
            }
            return output.toString().contains("uid=0");
        } catch (Exception error) {
            return false;
        } finally {
            if (process != null) process.destroy();
        }
    }

    static Result run(String command) throws IOException, InterruptedException {
        return run(command, 32_768);
    }

    static Result run(String command, int maxOutput) throws IOException, InterruptedException {
        Process process = new ProcessBuilder("su").redirectErrorStream(true).start();
        try (OutputStreamWriter writer = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
             BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            writer.write(command);
            writer.write("\nexit\n");
            writer.flush();
            StringBuilder output = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                if (output.length() < maxOutput) {
                    output.append(line).append('\n');
                }
            }
            int exit = process.waitFor();
            return new Result(exit, output.toString().trim());
        }
    }

    static void requireRoot() throws Exception {
        Result result = run("id");
        if (!result.isSuccess() || !result.output.contains("uid=0")) {
            throw new Exception("未获得 Root 权限。请在超级用户管理器中允许“木易多开”");
        }
    }

    static boolean isInstalled(String packageName) {
        return isInstalled(packageName, 0);
    }

    static boolean isInstalled(String packageName, int userId) {
        try {
            return installationState(packageName, userId) == InstallationState.PRESENT;
        } catch (Exception ignored) {
            return true; // Fail closed when reserving a new APK clone package.
        }
    }

    static InstallationState installationState(String packageName, int userId)
            throws IOException, InterruptedException {
        if (userId < 0) return InstallationState.UNKNOWN;
        Result result = runPackage("path", "--user " + userId + " " + quote(packageName));
        String output = result.output == null ? "" : result.output.trim();
        if (output.contains("package:")) return InstallationState.PRESENT;
        if (output.isEmpty()) return InstallationState.ABSENT;
        String lower = output.toLowerCase(Locale.ROOT);
        if (lower.contains("does not exist") || lower.contains("not installed")
                || lower.contains("no package")) return InstallationState.ABSENT;
        return InstallationState.UNKNOWN;
    }

    static List<UserInfo> listUsers() throws IOException, InterruptedException {
        Result result = run("pm list users");
        if (!result.isSuccess()) {
            throw new IOException("无法读取系统用户：" + cleanError(result.output));
        }
        List<UserInfo> users = parseUsers(result.output);
        if (users.isEmpty()) {
            Result dump = run("dumpsys user");
            if (dump.isSuccess()) users = parseUsers(dump.output);
        }
        if (users.isEmpty()) {
            throw new IOException("系统用户列表为空，无法确认用户状态");
        }
        return users;
    }

    static int findUserIdByName(String name) throws IOException, InterruptedException {
        for (UserInfo user : listUsers()) if (user.name.equals(name)) return user.id;
        return -1;
    }

    static boolean userExists(int userId) throws IOException, InterruptedException {
        if (userId <= 0) return false;
        for (UserInfo user : listUsers()) if (user.id == userId) return true;
        return false;
    }

    static int createManagedProfile(String name) throws IOException, InterruptedException {
        return createUser(name, true);
    }

    static int createSecondaryUser(String name) throws IOException, InterruptedException {
        return createUser(name, false);
    }

    private static int createUser(String name, boolean managed) throws IOException, InterruptedException {
        List<UserInfo> before = listUsers();
        String arguments = managed
                ? "--profileOf 0 --managed " + quote(name)
                : quote(name);
        Result result = runPackage("create-user", arguments);
        if (!result.isSuccess()) {
            throw new IOException(cleanError(result.output));
        }
        int id = parseCreatedUserId(result.output);
        if (id >= 0) return id;
        try {
            List<UserInfo> after = listUsers();
            for (UserInfo user : after) {
                if (user.name.equals(name)) return user.id;
            }
            for (UserInfo user : after) {
                if (user.id == 0) continue;
                boolean existed = false;
                for (UserInfo previous : before) {
                    if (previous.id == user.id) {
                        existed = true;
                        break;
                    }
                }
                if (!existed) return user.id;
            }
        } catch (IOException lookupError) {
            throw new UnidentifiedCreatedUserException(name, lookupError);
        }
        throw new UnidentifiedCreatedUserException(name, result.output);
    }

    static Result startUser(int userId) throws IOException, InterruptedException {
        return run("am start-user " + userId);
    }

    static Result switchUser(int userId) throws IOException, InterruptedException {
        return run("am switch-user " + userId);
    }

    static Result installExisting(String packageName, int userId)
            throws IOException, InterruptedException {
        return runPackage("install-existing", "--user " + userId + " " + quote(packageName));
    }

    static Result removeUser(int userId) throws IOException, InterruptedException {
        if (userId <= 0) throw new IOException("不能删除主用户");
        return runPackage("remove-user", Integer.toString(userId));
    }

    static Result launchInUser(String componentName, int userId, boolean switchForeground)
            throws IOException, InterruptedException {
        Result started = startUser(userId);
        if (!started.isSuccess()) {
            throw new IOException("无法启动系统用户：" + cleanError(started.output));
        }
        if (switchForeground) {
            Result switched = switchUser(userId);
            if (!switched.isSuccess()) {
                throw new IOException("无法切换系统用户：" + cleanError(switched.output));
            }
        }
        Result result = run("am start --user " + userId + " -W -n " + quote(componentName));
        if (!result.isSuccess() || (result.output != null
                && result.output.toLowerCase(Locale.ROOT).contains("error:"))) {
            throw new IOException("无法启动用户 " + userId + " 中的应用：" + cleanError(result.output));
        }
        return result;
    }

    static String resolveLauncher(String packageName, int userId)
            throws IOException, InterruptedException {
        String arguments = "--brief --user " + userId
                + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p "
                + quote(packageName);
        Result result = runPackage("resolve-activity", arguments);
        if (!result.isSuccess()) {
            throw new IOException("无法读取用户 " + userId + " 的桌面组件："
                    + cleanError(result.output));
        }
        String component = parseLauncherComponent(result.output, packageName);
        if (component == null) {
            throw new IOException("用户 " + userId + " 中未找到可启动的桌面组件");
        }
        return component;
    }

    static String parseLauncherComponent(String output, String packageName) {
        if (output == null) return null;
        for (String line : output.split("\\r?\\n")) {
            String value = line.trim();
            if (value.startsWith(packageName + "/")) return value;
        }
        return null;
    }

    static List<UserInfo> parseUsers(String output) {
        List<UserInfo> users = new ArrayList<>();
        if (output == null) return users;
        Matcher matcher = Pattern.compile("UserInfo\\{(\\d+):([^:}]+)(?::[^}]*)?\\}").matcher(output);
        while (matcher.find()) users.add(new UserInfo(Integer.parseInt(matcher.group(1)), matcher.group(2)));
        return users;
    }

    static int parseCreatedUserId(String output) {
        if (output == null) return -1;
        Matcher created = Pattern.compile("(?i)created user id\\s+(\\d+)").matcher(output);
        if (created.find()) return Integer.parseInt(created.group(1));
        Matcher fallback = Pattern.compile("(?i)create user id\\s+(\\d+)").matcher(output);
        if (fallback.find()) return Integer.parseInt(fallback.group(1));
        Matcher userInfo = Pattern.compile("UserInfo\\{(\\d+):").matcher(output);
        return userInfo.find() ? Integer.parseInt(userInfo.group(1)) : -1;
    }

    static Result install(List<File> apks, boolean bypassLowTargetSdkBlock) throws IOException, InterruptedException {
        String remoteDirectory = "/data/local/tmp/multispace_" + UUID.randomUUID().toString().replace("-", "");
        try {
            List<String> commands = new ArrayList<>();
            commands.add("mkdir -p " + quote(remoteDirectory));
            List<String> remotePaths = new ArrayList<>();
            for (int i = 0; i < apks.size(); i++) {
                String name = i == 0 ? "base.apk" : "split_" + i + ".apk";
                String remote = remoteDirectory + "/" + name;
                commands.add("cp " + quote(apks.get(i).getAbsolutePath()) + " " + quote(remote));
                commands.add("chmod 644 " + quote(remote));
                remotePaths.add(remote);
            }
            Result copy = run(String.join(" && ", commands));
            if (!copy.isSuccess()) return copy;

            String options = "-r" + (bypassLowTargetSdkBlock ? " --bypass-low-target-sdk-block" : "");
            StringBuilder paths = new StringBuilder();
            for (String path : remotePaths) paths.append(' ').append(quote(path));
            Result result = apks.size() == 1
                    ? runPackageChecked("install", options + " --user 0" + paths)
                    : runPackageChecked("install-multiple", options + " --user 0" + paths);
            if (result.isSuccess() || !isUnsupportedCommand(result.output)) return result;
            return installWithSession(apks, remotePaths, bypassLowTargetSdkBlock);
        } finally {
            try {
                run("rm -rf " + quote(remoteDirectory));
            } catch (Exception ignored) {
                // Android may clean /data/local/tmp later; never mask the install result.
            }
        }
    }

    private static Result installWithSession(List<File> apks, List<String> remotePaths,
                                             boolean bypassLowTargetSdkBlock)
            throws IOException, InterruptedException {
        String options = "-r" + (bypassLowTargetSdkBlock ? " --bypass-low-target-sdk-block" : "");
        Result create = runPackage("install-create", options + " --user 0");
        if (!create.isSuccess() && bypassLowTargetSdkBlock && isUnsupportedCommand(create.output)) {
            create = runPackage("install-create", "-r --user 0");
        }
        if (!create.isSuccess()) return create;
        String sessionId = parseSessionId(create.output);
        if (sessionId == null) {
            return new Result(1, "安装会话创建成功，但无法读取会话编号：\n" + create.output);
        }

        boolean completed = false;
        try {
            for (int i = 0; i < apks.size(); i++) {
                Result write = runPackage("install-write", "-S " + apks.get(i).length()
                        + " " + sessionId + " " + quote(remotePaths.get(i)));
                if (!write.isSuccess()) return write;
            }
            Result commit = runPackageChecked("install-commit", sessionId);
            completed = commit.isSuccess();
            return commit;
        } finally {
            if (!completed) {
                try {
                    runPackage("install-abandon", sessionId);
                } catch (Exception ignored) {
                    // A failed or abandoned session is cleaned by the package manager later.
                }
            }
        }
    }

    private static Result runPackage(String subcommand, String arguments)
            throws IOException, InterruptedException {
        String suffix = arguments == null || arguments.isEmpty() ? "" : " " + arguments;
        Result result = run("pm " + subcommand + suffix);
        if (!isUnsupportedCommand(result.output)) return result;
        return run("cmd package " + subcommand + suffix);
    }

    private static Result runPackageChecked(String subcommand, String arguments)
            throws IOException, InterruptedException {
        Result result = runPackage(subcommand, arguments);
        if (result.isSuccess() && !result.output.toLowerCase(Locale.ROOT).contains("success")) {
            return new Result(result.exitCode, result.output + "\n安装器未返回成功状态");
        }
        return result;
    }

    static boolean isUnsupportedCommand(String output) {
        if (output == null) return false;
        String value = output.toLowerCase(Locale.ROOT);
        return value.contains("unknown command")
                || value.contains("unknown option")
                || value.contains("unrecognized option")
                || value.contains("not found");
    }

    static String parseSessionId(String output) {
        if (output == null) return null;
        Matcher bracketed = Pattern.compile("\\[(\\d+)\\]").matcher(output);
        if (bracketed.find()) return bracketed.group(1);
        Matcher bareLine = Pattern.compile("(?m)^\\s*(\\d+)\\s*$").matcher(output);
        if (bareLine.find()) return bareLine.group(1);
        return null;
    }

    static Result uninstall(String packageName) throws IOException, InterruptedException {
        return run("pm uninstall --user 0 " + quote(packageName));
    }

    static void grantShellStorageAccess(String packageName) {
        try {
            run("appops set " + quote(packageName) + " MANAGE_EXTERNAL_STORAGE allow");
        } catch (Exception ignored) {
            // The virtual app can still run with scoped storage on ROMs without this appop.
        }
    }

    static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    static String cleanError(String output) {
        if (output == null || output.trim().isEmpty()) return "Root 命令没有返回错误详情";
        String clean = output.trim();
        return clean.length() > 1200 ? clean.substring(clean.length() - 1200) : clean;
    }
}
