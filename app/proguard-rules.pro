# Keep Shizuku UserService implementation and AIDL interface from R8 stripping
-keep class com.personal.shizukuvibetoggle.shizuku.SettingsShellService { *; }
-keep class com.personal.shizukuvibetoggle.ISettingsShellService { *; }
-keep class com.personal.shizukuvibetoggle.ISettingsShellService$** { *; }
