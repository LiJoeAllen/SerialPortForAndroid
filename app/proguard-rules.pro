# ── MCU 通信框架 ─────────────────────────────────────────────
# 注解协议引擎依赖反射读取 @McuProtocol/@Request/@Response/@Field 注解、
# 嵌套类与属性，必须整体保留类名与注解信息，否则 R8 混淆后协议无法工作。
-keep class mcu.annotation.** { *; }
-keep class mcu.core.** { *; }
-keep class mcu.protocol.** { *; }
-keep class mcu.transport.** { *; }
-keep class mcu.device.** { *; }
-keep class mcu.runtime.** { *; }
-keep class mcu.server.** { *; }
-keep class serialport.android.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlin-reflect 反射支持
-keep class kotlin.Metadata { *; }
-keep class kotlin.reflect.** { *; }

# 保留行号信息便于崩溃栈定位
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
