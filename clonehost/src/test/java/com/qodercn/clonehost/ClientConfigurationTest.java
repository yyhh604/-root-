package com.qodercn.clonehost;

import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.File;

import top.niunaijun.blackbox.app.configuration.ClientConfiguration;

public class ClientConfigurationTest {
    @Test
    public void remoteLogUploadIsDisabledByDefault() {
        ClientConfiguration configuration = new ClientConfiguration() {
            @Override
            public String getHostPackageName() {
                return "com.example.host";
            }

            @Override
            public boolean requestInstallPackage(File file, int userId) {
                return false;
            }
        };
        assertNull(configuration.getLogSenderChatId());
    }
}
