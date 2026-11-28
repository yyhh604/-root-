// Modified by MultiSpace contributors (yyhh604); see MODIFIED_FILES.md.
package top.niunaijun.blackbox.fake.service;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.IInterface;
import android.os.RemoteException;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import black.android.location.BRILocationListener;
import black.android.location.BRILocationManagerStub;
import black.android.location.provider.BRProviderProperties;
import black.android.location.provider.ProviderProperties;
import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.entity.location.BLocation;
import top.niunaijun.blackbox.fake.frameworks.BLocationManager;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.MethodParameterUtils;
import top.niunaijun.blackbox.utils.Reflector;


public class ILocationManagerProxy extends BinderInvocationStub {
    public static final String TAG = "ILocationManagerProxy";

    public ILocationManagerProxy() {
        super(BRServiceManager.get().getService(Context.LOCATION_SERVICE));
    }

    @Override
    protected Object getWho() {
        try {
            android.os.IBinder binder = BRServiceManager.get().getService(Context.LOCATION_SERVICE);
            if (binder != null) {
                Object service = BRILocationManagerStub.get().asInterface(binder);
                if (service != null) return service;
            }
            Object locationManager = BlackBoxCore.getContext().getSystemService(Context.LOCATION_SERVICE);
            Object service = Reflector.with(locationManager).field("mService").get();
            if (service instanceof IInterface) {
                Log.d(TAG, "Using LocationManager.mService fallback for hook injection");
                return service;
            }
        } catch (Throwable error) {
            Log.e(TAG, "Unable to resolve ILocationManager for hook injection", error);
        }
        return null;
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService(Context.LOCATION_SERVICE);
        try {
            Object locationManager = BlackBoxCore.getContext().getSystemService(Context.LOCATION_SERVICE);
            Reflector.with(locationManager).field("mService").set(proxyInvocation);
            Log.d(TAG, "LocationManager.mService proxy injected");
        } catch (Throwable error) {
            Log.e(TAG, "Unable to inject LocationManager.mService proxy", error);
        }
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {

        MethodParameterUtils.replaceFirstAppPkg(args);
        
        
        String packageName = BActivityThread.getAppPackageName();
        boolean fakeLocationEnabled = BLocationManager.isFakeLocationEnable();
        if (!fakeLocationEnabled && packageName != null
                && packageName.equals("com.google.android.gms")) {
            if (method.getName().equals("getLastLocation")
                    || method.getName().equals("getLastKnownLocation")
                    || method.getName().equals("requestLocationUpdates")) {
                Log.w(TAG, "Blocking real location request from Google Play Services");
                return null;
            }
        }

        return super.invoke(proxy, method, args);
    }

    private static long sLastLocationLog;

    private static Location fakeLocation() {
        if (!BLocationManager.isFakeLocationEnable()) return null;
        String packageName = BActivityThread.getAppPackageName();
        int userId = BActivityThread.getUserId();
        BLocation location = BLocationManager.get().getLocation(userId, packageName);
        if (location == null) return null;
        long now = System.currentTimeMillis();
        if (now - sLastLocationLog > 5_000L) {
            sLastLocationLog = now;
            Log.d(TAG, "Using virtual location for " + packageName + " user=" + userId
                    + " location=" + location.getLatitude() + "," + location.getLongitude());
        }
        return location.convert2SystemLocation();
    }

    private static IInterface findLocationListener(Object[] args) {
        if (args == null) return null;
        IInterface fallback = null;
        for (Object arg : args) {
            if (!(arg instanceof IInterface)) continue;
            IInterface candidate = (IInterface) arg;
            if (fallback == null) fallback = candidate;
            try {
                String descriptor = candidate.asBinder().getInterfaceDescriptor();
                if (descriptor != null && descriptor.contains("ILocationListener")) return candidate;
            } catch (RemoteException ignored) {
                // Fall back to the first binder argument on older Android versions.
            }
            if (candidate.getClass().getName().contains("LocationListener")) return candidate;
        }
        return fallback;
    }

    @ProxyMethod("registerGnssStatusCallback")
    public static class RegisterGnssStatusCallback extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            
            return true;
        }
    }

    @ProxyMethod("getLastLocation")
    public static class GetLastLocation extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Location location = fakeLocation();
            if (location != null) return location;

            try {
                return method.invoke(who, args);
            } catch (Exception e) {
                if (e.getCause() instanceof SecurityException) {
                    Log.w(TAG, "Location permission denied, returning null for getLastLocation");
                    return null;
                }
                throw e;
            }
        }
    }

    @ProxyMethod("getLastKnownLocation")
    public static class GetLastKnownLocation extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Location location = fakeLocation();
            if (location != null) return location;

            try {
                return method.invoke(who, args);
            } catch (Exception e) {
                if (e.getCause() instanceof SecurityException) {
                    Log.w(TAG, "Location permission denied, returning null for getLastKnownLocation");
                    return null;
                }
                throw e;
            }
        }
    }

    @ProxyMethod("requestLocationUpdates")
    public static class RequestLocationUpdates extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Location location = fakeLocation();
            IInterface listener = findLocationListener(args);
            if (location != null && listener != null) {
                BLocationManager.get().requestLocationUpdates(listener.asBinder());
                return 0;
            }

            try {
                return method.invoke(who, args);
            } catch (Exception e) {
                if (e.getCause() instanceof SecurityException) {
                    Log.w(TAG, "Location permission denied for requestLocationUpdates, returning 0");
                    return 0;
                }
                throw e;
            }
        }
    }

    @ProxyMethod("getCurrentLocation")
    public static class GetCurrentLocation extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Location location = fakeLocation();
            if (location == null || args == null || args.length < 3) {
                return method.invoke(who, args);
            }
            for (Object arg : args) {
                if (arg instanceof CancellationSignal && ((CancellationSignal) arg).isCanceled()) {
                    return null;
                }
            }
            Object executorObject = args[args.length - 2];
            Object callbackObject = args[args.length - 1];
            if (executorObject instanceof Executor && callbackObject instanceof Consumer) {
                final Location delivered = location;
                ((Executor) executorObject).execute(() ->
                        ((Consumer<Object>) callbackObject).accept(delivered));
                return null;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("removeUpdates")
    public static class RemoveUpdates extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            IInterface listener = findLocationListener(args);
            if (listener != null && BLocationManager.isFakeLocationEnable()) {
                BLocationManager.get().removeUpdates(listener.asBinder());
                return 0;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("getProviderProperties")
    public static class GetProviderProperties extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Object providerProperties = method.invoke(who, args);
            if (BLocationManager.isFakeLocationEnable() && providerProperties != null) {
                BRProviderProperties.get(providerProperties)._set_mHasNetworkRequirement(false);
                if (BLocationManager.get().getCell(BActivityThread.getUserId(),
                        BActivityThread.getAppPackageName()) == null) {
                    BRProviderProperties.get(providerProperties)._set_mHasCellRequirement(false);
                }
            }
            return providerProperties;
        }
    }

    @ProxyMethod("removeGpsStatusListener")
    public static class RemoveGpsStatusListener extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            
            return 0;
        }
    }

    @ProxyMethod("getBestProvider")
    public static class GetBestProvider extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (BLocationManager.isFakeLocationEnable()) {
                return LocationManager.GPS_PROVIDER;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("getAllProviders")
    public static class GetAllProviders extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            return Arrays.asList(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER);
        }
    }

    @ProxyMethod("isProviderEnabledForUser")
    public static class IsProviderEnabledForUser extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!BLocationManager.isFakeLocationEnable()) return method.invoke(who, args);
            String provider = (String) args[0];
            return Objects.equals(provider, LocationManager.GPS_PROVIDER)
                    || Objects.equals(provider, LocationManager.NETWORK_PROVIDER);
        }
    }

    @ProxyMethod("isProviderEnabled")
    public static class IsProviderEnabled extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!BLocationManager.isFakeLocationEnable()) return method.invoke(who, args);
            String provider = (String) args[0];
            return Objects.equals(provider, LocationManager.GPS_PROVIDER)
                    || Objects.equals(provider, LocationManager.NETWORK_PROVIDER);
        }
    }

    @ProxyMethod("setExtraLocationControllerPackageEnabled")
    public static class setExtraLocationControllerPackageEnabled extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            return 0;
        }
    }
}
