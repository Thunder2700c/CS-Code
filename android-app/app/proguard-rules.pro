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

# sora-editor (LGPL-2.1) & language-textmate (exact classes used for TextMate grammars/themes)
-keep class io.github.rosemoe.sora.widget.CodeEditor {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keep class io.github.rosemoe.sora.event.** { *; }
-keep class io.github.rosemoe.sora.lang.completion.** { *; }
-keep class io.github.rosemoe.sora.langs.textmate.** { *; }
-keep class dev.cscode.ui.editor.CSCodeTextMateLanguage { *; }
-keep class dev.cscode.ui.editor.CompletionRegistry { *; }
-keep class dev.cscode.ui.editor.CompletionSpec { *; }
-dontwarn io.github.rosemoe.sora.**
-dontwarn io.github.rosemoe.oniguruma.OnigNative

# TM4E grammar/theme parser & Joni/JCodings regex engine (used by language-textmate 0.24.4)
-keep class org.eclipse.tm4e.** { *; }
-keep class org.jcodings.** { *; }
-keep class org.joni.** { *; }
-dontwarn org.eclipse.tm4e.**
-dontwarn org.jcodings.**
-dontwarn org.joni.**

-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod

# Gson & SnakeYAML Engine reflection metadata (TMParserJSON / language configs)
-keep class com.google.gson.** { *; }
-keep class org.snakeyaml.engine.v2.** { *; }
-dontwarn org.snakeyaml.**

# Haze backdrop blur
-dontwarn dev.chrisbanes.haze.**
