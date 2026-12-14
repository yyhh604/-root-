package com.qodercn.multispace;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

/**
 * 工作资料（Work Profile）形式的“真实安装”克隆。
 *
 * <p>微信、QQ、支付宝这类带腾讯/第三方加固的应用在虚拟内核里跑不起来，因为它们会检测
 * 自身 APK 路径、进程名和系统指纹。唯一稳定的解法是让系统真实安装第二份 —— 官方提供的
 * 免 Root 手段就是工作资料：由系统新建一个受管理的资料分区，应用装在里面仍是原包名、
 * 原签名，应用自己看不出区别。
 *
 * <p>限制：一台设备只有一个工作资料，所以只能多一份实例；卸载工作资料会删除其中数据。
 */
final class WorkProfile {

    /** 值得优先适配的应用（包名 → 显示名）。 */
    static final String[][] TARGETS = {
            {"com.tencent.mm", "微信"},
            {"com.tencent.mobileqq", "QQ"},
    };

    private WorkProfile() { }

    /** 主用户 → 工作资料的单向通道：资料侧处理安装与启动，主用户只负责发一条消息。 */
    static final String ACTION_BRIDGE = "com.qodercn.multispace.action.PROFILE_BRIDGE";
    static final String EXTRA_OP = "op";
    static final String EXTRA_PACKAGE = "pkg";
    static final String OP_INSTALL = "install";
    static final String OP_LAUNCH = "launch";
    static final String OP_PREPARE = "prepare";

    static Intent bridgeIntent(String op, String packageName) {
        Intent intent = new Intent(ACTION_BRIDGE);
        intent.putExtra(EXTRA_OP, op);
        if (packageName != null) intent.putExtra(EXTRA_PACKAGE, packageName);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return intent;
    }

    /** 打开资料侧桥接组件（只在资料内执行，主用户那份同名组件是关闭的）。 */
    static void enableBridge(Context context) {
        try {
            context.getPackageManager().setComponentEnabledSetting(
                    new ComponentName(context, ProfileBridgeActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
        } catch (Throwable ignored) {
            // 部分 ROM 不允许改自身组件状态，桥接退化为不可用。
        }
    }

    /** 登记跨资料意图过滤器：让主用户的桥接消息能落到资料里。 */
    static void registerBridge(Context context) {
        DevicePolicyManager policy = dpm(context);
        if (policy == null || !profileOwner(context)) return;
        try {
            IntentFilter filter = new IntentFilter(ACTION_BRIDGE);
            filter.addCategory(Intent.CATEGORY_DEFAULT);
            policy.addCrossProfileIntentFilter(admin(context), filter,
                    DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED);
        } catch (Throwable ignored) {
            // 失败时主用户点击会得到“系统未转发”的提示，回退到手动界面。
        }
    }

    static DevicePolicyManager dpm(Context context) {
        return (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
    }

    static ComponentName admin(Context context) {
        return new ComponentName(context, MultiSpaceDeviceAdmin.class);
    }

    /** 当前进程是否就跑在工作资料里。 */
    static boolean insideProfile(Context context) {
        UserManager users = (UserManager) context.getSystemService(Context.USER_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return users != null && users.isManagedProfile();
            }
            // Android 8–10 没有公开的无参方法，退回隐藏方法（参数是 userId）。
            if (users != null) {
                java.lang.reflect.Method method =
                        UserManager.class.getMethod("isManagedProfile", int.class);
                Object result = method.invoke(users, Process.myUserHandle().hashCode());
                return Boolean.TRUE.equals(result);
            }
        } catch (Throwable ignored) {
            // 反射被限制时继续走下面的兜底判断。
        }
        // 兜底：能成为工作资料的管理者，说明本进程就在资料里。
        return profileOwner(context);
    }

    static boolean adminActive(Context context) {
        DevicePolicyManager policy = dpm(context);
        return policy != null && policy.isAdminActive(admin(context));
    }

    static boolean profileOwner(Context context) {
        DevicePolicyManager policy = dpm(context);
        return policy != null && policy.isProfileOwnerApp(context.getPackageName());
    }

    static boolean provisioningSupported(Context context) {
        // 三重判定，任一命中即认为可尝试；避免单一探测误报“不支持”。
        try {
            DevicePolicyManager policy = dpm(context);
            if (policy != null && policy.isProvisioningAllowed(
                    DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)) {
                return true;
            }
        } catch (Throwable ignored) { }
        if (context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_MANAGED_USERS)) {
            return true;
        }
        Intent intent = new Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE);
        PackageManager manager = context.getPackageManager();
        ResolveInfo resolved = manager.resolveActivity(intent, 0);
        return resolved != null;
    }

    /** 主用户视角下找到那个工作资料（找不到返回 null）。 */
    static UserHandle profile(Context context) {
        if (insideProfile(context)) return Process.myUserHandle();
        UserManager users = (UserManager) context.getSystemService(Context.USER_SERVICE);
        if (users == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null;
        try {
            for (UserHandle handle : users.getUserProfiles()) {
                if (!handle.equals(Process.myUserHandle())) return handle;
            }
        } catch (Throwable ignored) {
            // 部分 ROM 在权限不足时直接抛异常。
        }
        return null;
    }

    static Intent adminIntent(Context context) {
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(context));
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "创建工作资料需要先激活设备管理。木易多开只用它创建并管理这个独立的工作分区，"
                        + "不会锁屏、改密码或抹除你的任何数据。");
        return intent;
    }

    static Intent provisionIntent(Context context) {
        Intent intent = new Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE);
        intent.putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME,
                admin(context));
        // 名称在资料创建完成后由 MultiSpaceDeviceAdmin 用 setProfileName 设置。
        intent.putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_ENCRYPTION, true);
        return intent;
    }

    static String statusText(Context context) {
        if (insideProfile(context)) {
            return profileOwner(context)
                    ? "当前已在工作资料内，并且是它的管理者，可以直接把应用装到这里"
                    : "当前已在工作资料内，但还不是管理者，安装会被系统拒绝";
        }
        return parentStatus(context);
    }

    private static String parentStatus(Context context) {
        if (profile(context) != null) {
            return "已检测到工作资料。请到桌面「工作」分区的应用列表里打开木易多开";
        }
        if (!provisioningSupported(context)) {
            return "本机似乎没有工作资料功能（部分国产系统裁剪了该能力），仍可点按钮试一次";
        }
        return adminActive(context)
                ? "设备管理已激活，下一步会弹出系统的工作资料创建确认页"
                : "尚未激活设备管理，点按钮后先确认设备管理，再创建空的工作分区";
    }

    /** 给“装不进去”的时候看得懂的现场信息。 */
    static String diagnostics(Context context) {
        StringBuilder builder = new StringBuilder();
        builder.append("系统：Android ").append(Build.VERSION.RELEASE)
                .append("（API ").append(Build.VERSION.SDK_INT).append("）\n");
        builder.append("工作资料所有者：").append(profileOwner(context) ? "是" : "否").append('\n');
        builder.append("设备管理已激活：").append(adminActive(context) ? "是" : "否").append('\n');
        builder.append("系统带工作资料创建入口：").append(provisioningSupported(context) ? "是" : "否")
                .append('\n');
        builder.append("已存在工作资料：").append(profile(context) != null ? "是" : "否").append('\n');
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                DevicePolicyManager policy = dpm(context);
                builder.append("资料与设备已关联：")
                        .append(policy != null && policy.isAffiliatedUser() ? "是" : "否").append('\n');
            } catch (Throwable error) {
                builder.append("资料与设备已关联：无法判断\n");
            }
        } else {
            builder.append("资料与设备已关联：本机版本过低，无法判断\n");
        }
        builder.append("复制安装接口：")
                .append(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                        ? "可用" : "不可用（需要 Android 9 及以上）");
        return builder.toString();
    }

    static String buttonLabel(Context context) {
        if (insideProfile(context)) return "重新检测";
        if (profile(context) != null) return "打开系统的工作资料设置";
        if (!adminActive(context)) return "激活设备管理并创建工作资料";
        return "创建工作资料";
    }

    /**
     * 在工作资料内安装主用户已经装好的应用。只有资料的所有者（也就是本应用在资料里的实例）
     * 才能调用，系统会直接把 APK 复制进来，仍是原包名与原签名。
     */
    static String installIntoProfile(Context context, String packageName) {
        DevicePolicyManager policy = dpm(context);
        if (policy == null) return "系统没有提供设备策略服务";
        if (!profileOwner(context)) {
            return "本应用还不是工作资料的管理者，无法安装。请回到主用户的木易多开重新创建工作资料";
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return "系统版本过低：把已安装应用复制进工作资料需要 Android 9（API 28）及以上";
        }
        try {
            boolean installed = policy.installExistingPackage(admin(context), packageName);
            return installed
                    ? "已安装到工作资料。回到桌面「工作」分区就能看到它"
                    : "系统拒绝了安装：请确认主用户里已经装了这个应用；若仍失败，多半是这个工作资料"
                    + "还没有与设备关联，可在资料里登录一个账号后再试";
        } catch (Throwable error) {
            return "安装失败：" + (error.getMessage() == null ? error.toString() : error.getMessage());
        }
    }
}
