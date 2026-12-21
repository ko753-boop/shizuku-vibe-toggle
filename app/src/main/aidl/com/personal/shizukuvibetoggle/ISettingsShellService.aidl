package com.personal.shizukuvibetoggle;

interface ISettingsShellService {
    // Shizuku UserService reserved destroy transaction code
    void destroy() = 16777114;

    String listSettings(String namespaceName) = 1;
    String getSetting(String namespaceName, String key) = 2;
    String putSetting(String namespaceName, String key, String value) = 3;
    String deleteSetting(String namespaceName, String key) = 4;
    String grantPermission(String packageName, String permission) = 5;
}
