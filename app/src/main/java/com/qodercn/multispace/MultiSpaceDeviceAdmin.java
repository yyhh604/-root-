package com.qodercn.multispace;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;

/**
 * 设备管理接收器：只为创建并管理“工作资料”服务，不申请任何限制性策略
 * （见 res/xml/device_admin.xml，策略列表为空）。
 */
public final class MultiSpaceDeviceAdmin extends DeviceAdminReceiver {

    @Override
    public void onProfileProvisioningComplete(Context context, Intent intent) {
        // 这段运行在新建的工作资料进程里：把资料名改成用户能认出来的名字。
        DevicePolicyManager policy = WorkProfile.dpm(context);
        if (policy == null) return;
        try {
            policy.setProfileName(WorkProfile.admin(context), "木易多开 · 工作资料");
        } catch (Throwable ignored) {
            // 改名字失败不影响使用。
        }
        // 打开主用户 → 资料的单向通道，之后主用户点一下就能让资料自己完成安装/启动。
        WorkProfile.enableBridge(context);
        WorkProfile.registerBridge(context);
    }

    @Override
    public CharSequence onDisableRequested(Context context, Intent intent) {
        return "关闭设备管理后，工作资料里的应用将不再由木易多开管理，"
                + "但里面已安装的应用和数据仍会保留。";
    }

    @Override
    public void onDisabled(Context context, Intent intent) {
        super.onDisabled(context, intent);
    }
}
