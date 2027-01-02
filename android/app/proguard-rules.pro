# PixFold Release R8 / ProGuard 规则（P2 #9）
#
# 上游依赖（kotlinx-serialization-core / androidx.lifecycle / androidx.navigation3 /
# aboutlibraries-core / coil）已随 AAR 自带 consumer rules；此处只补充本应用显式依赖
# 反射或跨配置序列化恢复的最小 keep 集合，避免过度放宽削弱裁剪效果。

# 1. Navigation 3 @Serializable NavKey 路由（rememberNavBackStack 持久化与多态序列化）
-keep class com.cyanix.pixfold.nav.** implements androidx.navigation3.runtime.NavKey {
    *;
}
-keepclassmembers class com.cyanix.pixfold.nav.** {
    *** Companion;
}
-keep class com.cyanix.pixfold.nav.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.nav.**$$serializer {
    *;
}

# 2. SharedPreferences 工作区 JSON 持久化 DTO（SafTreeStore.kt）
-keep,includedescriptorclasses class com.cyanix.pixfold.data.saf.StoredEntry {
    *;
}
-keep class com.cyanix.pixfold.data.saf.StoredEntry$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.saf.StoredEntry$$serializer {
    *;
}

# S5 命名模板 JSON 持久化 DTO（SharedPrefsNamingTemplateStore.kt）
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore$StoredComponent {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore$StoredComponent$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore$StoredComponent$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore$StoredTemplate {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore$StoredTemplate$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore$StoredTemplate$$serializer {
    *;
}

# 常用标签库 JSON 持久化 DTO（SharedPrefsTagLibraryStore.kt）
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsTagLibraryStore$StoredSavedTag {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsTagLibraryStore$StoredSavedTag$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsTagLibraryStore$StoredSavedTag$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsTagLibraryStore$StoredTagLibrary {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsTagLibraryStore$StoredTagLibrary$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsTagLibraryStore$StoredTagLibrary$$serializer {
    *;
}

# S6 活动历史 JSON 持久化 DTO（SharedPrefsActivityHistoryStore.kt）
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredArg {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredArg$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredArg$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredEntry {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredEntry$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredEntry$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredRecord {
    *;
}
-keep class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredRecord$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore$StoredRecord$$serializer {
    *;
}

# 3. 经 ViewModelProvider 反射实例化的应用会话 ViewModel
-keepclassmembers class com.cyanix.pixfold.PixFoldSessionViewModel {
    public <init>(android.app.Application);
}

# 4. Rust JNI 桥接边界（rust/pixfold-core/src/android.rs）
#
# JNI 按硬编码类名、方法名与签名查找，R8 看不到这些跨语言引用。只保留实际跨边界的
# 入口、回调和异常，避免扩大成整包 keep。
-keep class com.cyanix.pixfold.nativebridge.PixFoldNative {
    *;
}
-keep interface com.cyanix.pixfold.nativebridge.PixFoldNative$PageSource {
    *;
}
-keep interface com.cyanix.pixfold.nativebridge.PixFoldNative$PageProgress {
    *;
}
-keep interface com.cyanix.pixfold.nativebridge.PixFoldNative$EntryProgress {
    *;
}
-keep interface com.cyanix.pixfold.nativebridge.PixFoldNative$StopSignal {
    *;
}

# SpillStore / SpillSlot 由 Rust 通过 call_method 调用；FileSpillSlot 是私有实现类，
# 其方法名与 SpillSlot 签名必须一起保留。
-keep interface com.cyanix.pixfold.domain.pack.SpillStore {
    *;
}
-keep interface com.cyanix.pixfold.domain.pack.SpillSlot {
    *;
}
-keep class com.cyanix.pixfold.nativebridge.FileSpillStore {
    *;
}
-keep class com.cyanix.pixfold.nativebridge.FileSpillSlot {
    *;
}

# Rust 侧通过 ThrowNew 按全限定名构造这些异常，Kotlin 调用方按原类名 catch。
-keep class com.cyanix.pixfold.domain.pack.NotAZipException {
    *;
}
-keep class com.cyanix.pixfold.domain.pack.CancelledSignal {
    *;
}

# 5. 配置备份 JSON 序列化 DTO（ConfigBackupCodec.kt）
-keep,includedescriptorclasses class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupEnvelope {
    *;
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupEnvelope$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupEnvelope$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupSettings {
    *;
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupSettings$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupSettings$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupTemplate {
    *;
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupTemplate$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupTemplate$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupComponent {
    *;
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupComponent$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupComponent$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupTagLibrary {
    *;
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupTagLibrary$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupTagLibrary$$serializer {
    *;
}
-keep,includedescriptorclasses class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupSavedTag {
    *;
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupSavedTag$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cyanix.pixfold.data.ConfigBackupCodec$StoredBackupSavedTag$$serializer {
    *;
}
