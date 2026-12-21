# Modified for MonetSU by MonetCarlos. See NOTICE.
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
	public static void check*(...);
	public static void throw*(...);
}

-assumenosideeffects class java.util.Objects{
    ** requireNonNull(...);
}

-keepnames class moe.shizuku.api.BinderContainer

# Missing class android.app.IProcessObserver$Stub
# Missing class android.app.IUidObserver$Stub
-keepclassmembers class rikka.hidden.compat.adapter.ProcessObserverAdapter {
    <methods>;
}

-keepclassmembers class rikka.hidden.compat.adapter.UidObserverAdapter {
    <methods>;
}

# Entrance of MonetSU service
-keep class com.monetcarlos.monetsu.server.MonetSUService {
    public static void main(java.lang.String[]);
}

-keep class com.monetcarlos.monetsu.server.OfflineStarter {
    public static void main(java.lang.String[]);
}

# Entrance of user service starter
-keep class com.monetcarlos.monetsu.starter.ServiceStarter {
    public static void main(java.lang.String[]);
}

# Entrance of shell
-keep class com.monetcarlos.monetsu.manager.shell.Shell {
    public static void main(java.lang.String[], java.lang.String, android.os.IBinder, android.os.Handler);
}

-assumenosideeffects class android.util.Log {
    public static *** d(...);
}

-assumenosideeffects class com.monetcarlos.monetsu.manager.utils.Logger {
    public *** d(...);
}

#noinspection ShrinkerUnresolvedReference
-assumenosideeffects class com.monetcarlos.monetsu.server.util.Logger {
    public *** d(...);
}

-allowaccessmodification
-repackageclasses com.monetcarlos.monetsu
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# JSON decisions must survive restarts and upgrades, including generic list types.
-keepattributes Signature,*Annotation*
-keep class com.monetcarlos.monetsu.server.MonetSUConfig { *; }
-keep class com.monetcarlos.monetsu.server.MonetSUConfig$PackageEntry { *; }

# Optional vendor WindowManager extensions, accessed by AndroidX reflection guards only.
-dontwarn androidx.window.extensions.area.ExtensionWindowAreaPresentation
-dontwarn androidx.window.extensions.core.util.function.Consumer
-dontwarn androidx.window.extensions.core.util.function.Function
-dontwarn androidx.window.extensions.core.util.function.Predicate
