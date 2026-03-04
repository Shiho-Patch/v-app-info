package dev.xw.androidtoolkit.model;

import androidx.annotation.NonNull;

/**
 * 模块信息数据模型
 */
public class ModuleInfo {
    private String id; // 唯一模块ID
    private String name; // 模块名称
    private String author; // 作者名称
    private String scope; // 适用范围 (e.g., "通用", "VIVO", "小米")
    private String description; // 模块描述
    private long sizeBytes; // 模块大小(字节)
    private String mainScriptPath; // 主脚本路径 (main.sh)
    private String configPath; // 配置文件路径 (config.json)
    private String moduleDirPath; // 模块目录路径
    private long createdTime; // 创建时间戳
    private boolean builtin; // 是否为系统内置模块
    private String moduleType = "shell"; // 模块类型："shell"(普通脚本) 或 "toggle"(开关型)
    private boolean needsNewUI = true; // 是否需要在新界面打开，默认为true
    private boolean needsShizuku = true; // 是否需要Shizuku权限，默认为true
    private boolean canDelete = true; // 是否可以删除，默认为true
    private String version = "1.0.0"; // 模块版本号

    public ModuleInfo() {
    }

    public ModuleInfo(String id, String name, String author, String scope, String description,
            long sizeBytes, String mainScriptPath, String configPath,
            String moduleDirPath, long createdTime) {
        this.id = id;
        this.name = name;
        this.author = author;
        this.scope = scope;
        this.description = description;
        this.sizeBytes = sizeBytes;
        this.mainScriptPath = mainScriptPath;
        this.configPath = configPath;
        this.moduleDirPath = moduleDirPath;
        this.createdTime = createdTime;
    }

    // Getters
    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getAuthor() {
        return author;
    }

    public String getScope() {
        return scope;
    }

    public String getDescription() {
        return description;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getMainScriptPath() {
        return mainScriptPath;
    }

    public String getConfigPath() {
        return configPath;
    }

    public String getModuleDirPath() {
        return moduleDirPath;
    }

    public long getCreatedTime() {
        return createdTime;
    }

    public boolean isBuiltin() {
        return builtin;
    }

    public String getModuleType() {
        return moduleType;
    }

    /**
     * 是否为开关型模块
     */
    public boolean isToggleType() {
        return "toggle".equals(moduleType);
    }

    public boolean isNeedsNewUI() {
        return needsNewUI;
    }

    public boolean isNeedsShizuku() {
        return needsShizuku;
    }

    public boolean isCanDelete() {
        return canDelete;
    }

    public String getVersion() {
        return version;
    }

    // Setters
    public void setId(String id) {
        this.id = id;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public void setMainScriptPath(String mainScriptPath) {
        this.mainScriptPath = mainScriptPath;
    }

    public void setConfigPath(String configPath) {
        this.configPath = configPath;
    }

    public void setModuleDirPath(String moduleDirPath) {
        this.moduleDirPath = moduleDirPath;
    }

    public void setCreatedTime(long createdTime) {
        this.createdTime = createdTime;
    }

    public void setBuiltin(boolean builtin) {
        this.builtin = builtin;
    }

    public void setModuleType(String moduleType) {
        this.moduleType = moduleType != null ? moduleType : "shell";
    }

    public void setNeedsNewUI(boolean needsNewUI) {
        this.needsNewUI = needsNewUI;
    }

    public void setNeedsShizuku(boolean needsShizuku) {
        this.needsShizuku = needsShizuku;
    }

    public void setCanDelete(boolean canDelete) {
        this.canDelete = canDelete;
    }

    public void setVersion(String version) {
        this.version = version != null ? version : "1.0.0";
    }

    /**
     * 获取格式化的文件大小字符串
     */
    public String getFormattedSize() {
        if (sizeBytes < 1024) {
            return sizeBytes + " B";
        } else if (sizeBytes < 1024 * 1024) {
            return String.format("%.1f KB", sizeBytes / 1024.0);
        } else {
            return String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0));
        }
    }

    @NonNull
    @Override
    public String toString() {
        return "ModuleInfo{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", author='" + author + '\'' +
                ", scope='" + scope + '\'' +
                ", description='" + description + '\'' +
                ", sizeBytes=" + sizeBytes +
                ", mainScriptPath='" + mainScriptPath + '\'' +
                ", configPath='" + configPath + '\'' +
                ", moduleDirPath='" + moduleDirPath + '\'' +
                ", createdTime=" + createdTime +
                ", builtin=" + builtin +
                ", version='" + version + '\'' +
                ", needsNewUI=" + needsNewUI +
                ", needsShizuku=" + needsShizuku +
                ", canDelete=" + canDelete +
                '}';
    }
}
