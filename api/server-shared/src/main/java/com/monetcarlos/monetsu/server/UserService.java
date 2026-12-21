// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.server;

import android.app.ActivityThread;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextHidden;
import android.ddm.DdmHandleAppName;
import android.os.Build;
import android.os.IBinder;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserHandleHidden;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.Nullable;

import java.io.FileInputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import dev.rikka.tools.refine.Refine;

public class UserService {

    private static String TAG;

    public static void setTag(String tag) {
        UserService.TAG = tag;
    }

    @Nullable
    public static Pair<IBinder, String> create(String[] args) {
        String name = null;
        String token = null;
        String pkg = null;
        String cls = null;
        int uid = -1;

        for (String arg : args) {
            if (arg.startsWith("--debug-name=")) {
                name = arg.substring(13);
            } else if (arg.startsWith("--token=")) {
                token = arg.substring(8);
            } else if (arg.startsWith("--package=")) {
                pkg = arg.substring(10);
            } else if (arg.startsWith("--class=")) {
                cls = arg.substring(8);
            } else if (arg.startsWith("--uid=")) {
                uid = Integer.parseInt(arg.substring(6));
            }
        }

        int userId = uid / 100000;

        Log.i(TAG, String.format("starting service %s/%s...", pkg, cls));

        IBinder service;

        try {
            ActivityThread activityThread = ActivityThread.systemMain();
            Context systemContext = activityThread.getSystemContext();

            DdmHandleAppName.setAppName(name != null ? name : pkg + ":user_service", userId);

            //noinspection InstantiationOfUtilityClass
            UserHandle userHandle = Refine.unsafeCast(
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                            ? UserHandleHidden.of(userId)
                            : new UserHandleHidden(userId));
            Context context = Refine.<ContextHidden>unsafeCast(systemContext).createPackageContextAsUser(pkg, Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY, userHandle);
            Field mPackageInfo = context.getClass().getDeclaredField("mPackageInfo");
            mPackageInfo.setAccessible(true);
            Object loadedApk = mPackageInfo.get(context);
            initializeProcessMetadata(activityThread, context, loadedApk, name);
            Method makeApplication = loadedApk.getClass().getDeclaredMethod("makeApplication", boolean.class, Instrumentation.class);
            Application application = (Application) makeApplication.invoke(loadedApk, true, null);
            Field mInitialApplication = activityThread.getClass().getDeclaredField("mInitialApplication");
            mInitialApplication.setAccessible(true);
            mInitialApplication.set(activityThread, application);

            ClassLoader classLoader = application.getClassLoader();
            Class<?> serviceClass = classLoader.loadClass(cls);
            Constructor<?> constructorWithContext = null;
            try {
                constructorWithContext = serviceClass.getConstructor(Context.class);
            } catch (NoSuchMethodException | SecurityException ignored) {
            }
            if (constructorWithContext != null) {
                service = (IBinder) constructorWithContext.newInstance(application);
            } else {
                service = (IBinder) serviceClass.newInstance();
            }
        } catch (Throwable tr) {
            Log.w(TAG, String.format("unable to start service %s/%s...", pkg, cls), tr);
            return null;
        }

        return new Pair<>(service, token);
    }

    private static void initializeProcessMetadata(
            ActivityThread thread, Context context, Object loadedApk, @Nullable String debugName) {
        try {
            Field boundApplication = ActivityThread.class.getDeclaredField("mBoundApplication");
            boundApplication.setAccessible(true);
            if (boundApplication.get(thread) != null) return;

            // app_process does not receive the normal ActivityThread application binding.
            // Some Android builds read this metadata during LoadedApk.makeApplication.
            Class<?> bindDataClass = boundApplication.getType();
            Constructor<?> constructor = bindDataClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object bindData = constructor.newInstance();
            setBindDataField(bindDataClass, bindData, "processName",
                    userServiceProcessName(context.getPackageName(), debugName));
            setBindDataField(bindDataClass, bindData, "appInfo", context.getApplicationInfo());
            setBindDataField(bindDataClass, bindData, "info", loadedApk);
            Object compatibilityInfo = loadedApk.getClass().getMethod("getCompatibilityInfo").invoke(loadedApk);
            setBindDataField(bindDataClass, bindData, "compatInfo", compatibilityInfo);
            boundApplication.set(thread, bindData);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Unable to initialize UserService process metadata", e);
        }
    }

    private static String userServiceProcessName(String packageName, @Nullable String debugName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            String processName = Process.myProcessName();
            if (processName != null && !processName.isEmpty()) return processName;
        }

        // app_process --nice-name can set argv[0] without populating Process.myProcessName().
        try (FileInputStream input = new FileInputStream("/proc/self/cmdline")) {
            byte[] bytes = new byte[256];
            int count = input.read(bytes);
            int end = 0;
            while (end < count && bytes[end] != 0) end++;
            if (end > 0 && end < count) return new String(bytes, 0, end, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }

        return debugName != null && !debugName.isEmpty() ? debugName : packageName + ":user_service";
    }

    private static void setBindDataField(Class<?> bindDataClass, Object bindData, String name, Object value)
            throws ReflectiveOperationException {
        Field field = bindDataClass.getDeclaredField(name);
        field.setAccessible(true);
        field.set(bindData, value);
    }
}
