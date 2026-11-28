// Modified by MultiSpace contributors (yyhh604); see MODIFIED_FILES.md.
package top.niunaijun.blackbox.app.configuration;

import java.io.File;


public abstract class ClientConfiguration {

    public boolean isHideRoot() {
        return false;
    }



    public abstract String getHostPackageName();

    public boolean isEnableDaemonService() {
        return true;
    }

    public boolean isEnableLauncherActivity() {
        return true;
    }

    
    public boolean isUseVpnNetwork() {
        return false;
    }

    public boolean isDisableFlagSecure() {
        return false;
    }

    
    public boolean requestInstallPackage(File file, int userId) {
        return false;
    }

    
    /**
     * Optional log destination. Returning null disables remote upload.
     *
     * <p>Remote log upload can contain logcat output and device information.
     * Integrators must obtain explicit user consent before enabling it.</p>
     */
    public String getLogSenderChatId() {
        return null;
    }
}
