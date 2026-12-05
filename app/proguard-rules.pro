-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list

-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

-keep class io.yjrqz777.libxposed.browserpicker.xposed.BrowserPickerModule {
    public <init>();
    *;
}

-keep class io.yjrqz777.libxposed.browserpicker.xposed.SystemServerHook {
    *;
}

-keep class io.yjrqz777.libxposed.browserpicker.xposed.HookConfigCache {
    *;
}

-keep class io.yjrqz777.libxposed.browserpicker.xposed.HookConfigSnapshot {
    *;
}

-keep class io.yjrqz777.libxposed.browserpicker.data.** {
    *;
}
