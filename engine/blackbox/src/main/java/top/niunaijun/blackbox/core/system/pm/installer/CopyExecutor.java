// Modified by MultiSpace contributors (yyhh604); see MODIFIED_FILES.md.
package top.niunaijun.blackbox.core.system.pm.installer;


import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.core.system.pm.BPackageSettings;
import top.niunaijun.blackbox.entity.pm.InstallOption;
import top.niunaijun.blackbox.utils.FileUtils;
import top.niunaijun.blackbox.utils.NativeUtils;


public class CopyExecutor implements Executor {

    @Override
    public int exec(BPackageSettings ps, InstallOption option, int userId) {
        try {
            if (!option.isFlag(InstallOption.FLAG_SYSTEM)) {
                File libDir = BEnvironment.getAppLibDir(ps.pkg.packageName);
                for (File apk : codePaths(ps)) {
                    NativeUtils.copyNativeLib(apk, libDir);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
        if (option.isFlag(InstallOption.FLAG_STORAGE)) {
            File origFile = new File(ps.pkg.baseCodePath);
            File newFile = BEnvironment.getBaseApkDir(ps.pkg.packageName);
            try {
                copyApk(origFile, newFile, option.isFlag(InstallOption.FLAG_URI_FILE));
                newFile.setReadOnly();
                ps.pkg.baseCodePath = newFile.getAbsolutePath();

                String[] sourceSplits = ps.pkg.applicationInfo.splitSourceDirs;
                int splitCount = sourceSplits == null ? 0 : sourceSplits.length;
                String[] copiedSplits = new String[splitCount];
                File splitDir = BEnvironment.getSplitApkDir(ps.pkg.packageName);
                FileUtils.mkdirs(splitDir);
                for (int i = 0; i < splitCount; i++) {
                    File target = new File(splitDir, String.format(Locale.ROOT, "split_%03d.apk", i));
                    copyApk(new File(sourceSplits[i]), target, false);
                    target.setReadOnly();
                    copiedSplits[i] = target.getAbsolutePath();
                }
                ps.pkg.applicationInfo.splitSourceDirs = copiedSplits;
                ps.pkg.applicationInfo.splitPublicSourceDirs = copiedSplits.clone();
            } catch (IOException e) {
                e.printStackTrace();
                return -1;
            }
        } else if (option.isFlag(InstallOption.FLAG_SYSTEM)) {
            
        }
        return 0;
    }

    private static List<File> codePaths(BPackageSettings ps) {
        List<File> files = new ArrayList<>();
        files.add(new File(ps.pkg.baseCodePath));
        String[] splits = ps.pkg.applicationInfo.splitSourceDirs;
        if (splits != null) {
            for (String split : splits) {
                files.add(new File(split));
            }
        }
        return files;
    }

    private static void copyApk(File source, File target, boolean allowRename) throws IOException {
        if (allowRename && FileUtils.renameTo(source, target)) {
            return;
        }
        FileUtils.copyFile(source, target);
    }
}
