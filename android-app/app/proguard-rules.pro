# Targeted JNI bridge keep rules
-keep class dev.cscode.core.NativeEditorCoreDriver {
    native <methods>;
}
-keep class dev.cscode.core.WamrRuntimeBridge {
    native <methods>;
}
-keepclasseswithmembernames class * {
    native <methods>;
}

# sora-editor (LGPL-2.1) & language-textmate (targeted reflection keeps only; no blanket keep-all)
-keep class io.github.rosemoe.sora.widget.CodeEditor {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keep class io.github.rosemoe.sora.event.** { *; }
-keep class io.github.rosemoe.sora.langs.textmate.registry.model.** { *; }
-dontwarn io.github.rosemoe.sora.**
-keepclassmembers class org.eclipse.tm4e.** { *; }
-keep class org.jcodings.specific.** { public static final *; }
-keep class org.joni.Syntax { public static final *; }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# Gson & SnakeYAML Engine reflection metadata (language-textmate grammars)
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keep class org.snakeyaml.engine.v2.** { *; }
-dontwarn org.snakeyaml.**

# Haze backdrop blur
-dontwarn dev.chrisbanes.haze.**
