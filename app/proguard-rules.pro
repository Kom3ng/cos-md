-dontwarn io.github.libxposed.annotation.**
-keepattributes RuntimeVisibleAnnotations
-adaptresourcefilenames META-INF/xposed/*
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
