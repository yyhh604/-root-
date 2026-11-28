// Modified by MultiSpace contributors (yyhh604); see MODIFIED_FILES.md.
package black.android.content.pm;


import android.content.pm.PackageParser;

import top.niunaijun.blackreflection.annotation.BClassName;
import top.niunaijun.blackreflection.annotation.BStaticMethod;

@BClassName("android.content.pm.PackageParser")
public interface PackageParserPie {
    @BStaticMethod
    void collectCertificates(PackageParser.Package p, boolean skipVerify);

    @BStaticMethod
    PackageParser.ApkLite parseApkLite(java.io.File file, int flags);
}
