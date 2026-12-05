-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list

-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

-keep class io.github.yjrqz777.browserpicker.xposed.BrowserPickerModule {
    public <init>();
    *;
}

-keep class io.github.yjrqz777.browserpicker.xposed.SystemServerHook {
    *;
}

-keep class io.github.yjrqz777.browserpicker.xposed.HookConfigCache {
    *;
}

-keep class io.github.yjrqz777.browserpicker.xposed.HookConfigSnapshot {
    *;
}

-keep class io.github.yjrqz777.browserpicker.xposed.PendingBypassStore {
    *;
}

-keep class io.github.yjrqz777.browserpicker.xposed.SystemServerHook$BypassRecord {
    *;
}

-keep class io.github.yjrqz777.browserpicker.data.** {
    *;
}
