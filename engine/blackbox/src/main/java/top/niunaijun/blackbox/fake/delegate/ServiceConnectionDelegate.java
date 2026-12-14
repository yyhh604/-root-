package top.niunaijun.blackbox.fake.delegate;

import android.app.IServiceConnection;
import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import black.android.app.BRIServiceConnectionO;
import top.niunaijun.blackbox.utils.Slog;
import top.niunaijun.blackbox.utils.compat.BuildCompat;

/**
 * 转发 bindService 的连接回调。
 *
 * <p>{@code android.app.IServiceConnection} 是系统隐藏类，设备上真正加载的是 framework
 * 里的那份，其 {@code connected(...)} 参数随 Android 版本增加过两次：早期是
 * {@code (ComponentName, IBinder)}，Android 10 起多一个 {@code boolean dead}，
 * Android 14 起又多一个 {@code IBinderSession}。本项目 AIDL 只声明了两参数版本，
 * 如果直接依赖 {@code Stub.onTransact} 的默认实现，新系统会把四参数版本当作抽象方法调用，
 * 抛 {@link AbstractMethodError} 并直接打死空壳进程（TapTap 这类启动即绑定服务的应用必崩）。</p>
 *
 * <p>因此这里自行解析 binder 事务，再按运行时实际存在的方法签名分发，任何版本都不会抛错。</p>
 */
public class ServiceConnectionDelegate extends IServiceConnection.Stub {
    private static final String TAG = "ServiceConnectionDelegate";
    private static final String DESCRIPTOR = "android.app.IServiceConnection";
    /** AIDL 第一个方法固定为 FIRST_CALL_TRANSACTION。 */
    private static final int TRANSACTION_CONNECTED = IBinder.FIRST_CALL_TRANSACTION;
    private static final int TRANSACTION_DIED = IBinder.FIRST_CALL_TRANSACTION + 1;

    private static final Map<IBinder, ServiceConnectionDelegate> sServiceConnectDelegate = new HashMap<>();
    private final IServiceConnection mConn;
    private final ComponentName mComponentName;

    private ServiceConnectionDelegate(IServiceConnection mConn, ComponentName targetComponent) {
        this.mConn = mConn;
        this.mComponentName = targetComponent;
    }

    public static ServiceConnectionDelegate getDelegate(IBinder iBinder) {
        return sServiceConnectDelegate.get(iBinder);
    }

    public static IServiceConnection createProxy(IServiceConnection base, Intent intent) {
        final IBinder iBinder = base.asBinder();
        ServiceConnectionDelegate delegate = sServiceConnectDelegate.get(iBinder);
        if (delegate == null) {
            try {
                iBinder.linkToDeath(new IBinder.DeathRecipient() {
                    @Override
                    public void binderDied() {
                        sServiceConnectDelegate.remove(iBinder);
                        iBinder.unlinkToDeath(this, 0);
                    }
                }, 0);
            } catch (RemoteException e) {
                e.printStackTrace();
            }
            delegate = new ServiceConnectionDelegate(base, intent.getComponent());
            sServiceConnectDelegate.put(iBinder, delegate);
        }
        return delegate;
    }

    @Override
    public void connected(ComponentName name, IBinder service) throws RemoteException {
        connected(name, service, false);
    }

    public void connected(ComponentName name, IBinder service, boolean dead) {
        deliverConnected(name, service, dead, null);
    }

    /**
     * 运行时的 Stub 版本比项目 AIDL 新时，framework 的 Stub 会把 died 事务派发到这里。
     * 编译期接口没有声明该方法，这里按签名补上，避免再出现 AbstractMethodError。
     */
    public void died(ComponentName name) {
        deliverDied(name);
    }

    @Override
    public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == TRANSACTION_CONNECTED) {
            ComponentName name = null;
            IBinder service = null;
            boolean dead = false;
            Object session = null;
            try {
                data.enforceInterface(DESCRIPTOR);
                if (data.readInt() != 0) {
                    name = ComponentName.CREATOR.createFromParcel(data);
                }
                service = data.readStrongBinder();
                int available = data.dataAvail();
                if (available == 4) {
                    // Android 10–13：service 之后只剩 dead。
                    dead = data.readInt() != 0;
                } else if (available >= 8) {
                    // Android 17 起多一个 IBinderSession，能读出来就原样转发；
                    // 读不出也不影响连接投递。
                    session = readBinderSession(data);
                    if (session != null && data.dataAvail() >= 4) {
                        dead = data.readInt() != 0;
                    }
                }
            } catch (Throwable error) {
                Slog.w(TAG, "无法解析 connected 事务", error);
            }
            deliverConnected(name, service, dead, session);
            writeNoExceptionQuietly(reply);
            return true;
        }
        if (code == TRANSACTION_DIED) {
            ComponentName name = null;
            try {
                data.enforceInterface(DESCRIPTOR);
                if (data.readInt() != 0) {
                    name = ComponentName.CREATOR.createFromParcel(data);
                }
            } catch (Throwable error) {
                Slog.w(TAG, "无法解析 died 事务", error);
            }
            deliverDied(name);
            writeNoExceptionQuietly(reply);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    private void deliverConnected(ComponentName name, IBinder service, boolean dead, Object session) {
        Object target = mConn;
        if (target == null) {
            return;
        }
        ComponentName component = mComponentName != null ? mComponentName : name;
        try {
            Method method = findMethod(target, "connected", ComponentName.class, IBinder.class);
            if (method == null) {
                // 理论上不会走到这里，保留旧实现作为兜底。
                if (BuildCompat.isOreo()) {
                    BRIServiceConnectionO.get(mConn).connected(mComponentName, service, dead);
                } else {
                    mConn.connected(name, service);
                }
                return;
            }
            Class<?>[] types = method.getParameterTypes();
            Object[] args = new Object[types.length];
            args[0] = component;
            args[1] = service;
            for (int i = 2; i < types.length; i++) {
                Class<?> type = types[i];
                if (type == boolean.class || type == Boolean.class) {
                    args[i] = Boolean.valueOf(dead);
                } else if (i == 2) {
                    // 新版签名里的 IBinderSession，读到就原样转发。
                    args[i] = session;
                } else {
                    args[i] = null;
                }
            }
            method.setAccessible(true);
            method.invoke(target, args);
            Slog.d(TAG, "connected 已分发，参数个数=" + types.length);
        } catch (Throwable error) {
            Slog.e(TAG, "分发 connected 回调失败", error);
        }
    }

    private void deliverDied(ComponentName name) {
        Object target = mConn;
        if (target == null) {
            return;
        }
        ComponentName component = mComponentName != null ? mComponentName : name;
        try {
            for (Method method : target.getClass().getMethods()) {
                if (!"died".equals(method.getName())) {
                    continue;
                }
                Class<?>[] types = method.getParameterTypes();
                if (types.length != 1 || !ComponentName.class.isAssignableFrom(types[0])) {
                    continue;
                }
                method.setAccessible(true);
                method.invoke(target, component);
                return;
            }
        } catch (Throwable error) {
            Slog.w(TAG, "分发 died 回调失败", error);
        }
    }

    /**
     * 读取新版签名中的 {@code IBinderSession}。它是系统隐藏类，只能反射取 CREATOR；
     * 结构不符时返回 null，调用方按无该参数处理。
     */
    private static Object readBinderSession(Parcel data) {
        try {
            Class<?> sessionClass = Class.forName("android.app.IBinderSession");
            Object creator = sessionClass.getField("CREATOR").get(null);
            if (!(creator instanceof android.os.Parcelable.Creator)) {
                return null;
            }
            if (data.readInt() == 0) {
                return null;
            }
            return ((android.os.Parcelable.Creator<?>) creator).createFromParcel(data);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(Object target, String name, Class<?> first, Class<?> second) {
        Method best = null;
        for (Method method : target.getClass().getMethods()) {
            if (!name.equals(method.getName())) {
                continue;
            }
            Class<?>[] types = method.getParameterTypes();
            if (types.length < 2) {
                continue;
            }
            if (!first.isAssignableFrom(types[0]) || !second.isAssignableFrom(types[1])) {
                continue;
            }
            // 参数更多的那个是新版本签名，优先使用。
            if (best == null || types.length > best.getParameterTypes().length) {
                best = method;
            }
        }
        return best;
    }

    private static void writeNoExceptionQuietly(Parcel reply) {
        if (reply == null) {
            return;
        }
        try {
            reply.writeNoException();
        } catch (Throwable ignored) {
            // oneway 事务没有 reply，忽略即可。
        }
    }
}
