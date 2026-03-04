package dev.xw.androidtoolkit.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.net.Uri;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import dev.xw.androidtoolkit.model.ModuleInfo;

/**
 * 模块管理工具类
 * 负责模块的导入、导出、删除、加载等操作
 *
 * <p>
 * 模块存储在应用外部私有目录（getExternalFilesDir("modules")），路径形如：
 * /sdcard/Android/data/<package>/files/modules/
 * 该目录应用进程可直接读写（无需 root/Shizuku），Shizuku shell 用户也可访问。
 */
public class ModuleManager {
    private static final String TAG = "ModuleManager";

    private static final String CONFIG_FILE = "config.json";
    private static final String MAIN_SCRIPT = "main.sh";
    private static final String BUILTIN_MODULES_DIR = "builtin_modules";

    // SharedPreferences key，用于记录内置模块是否已初始化（按资源名去重）
    private static final String PREFS_NAME = "module_manager_prefs";

    private final Context context;
    // 模块存储根目录：外部私有目录，应用可直接读写，Shizuku shell 也可访问
    private final File modulesDir;

    public ModuleManager(Context context) {
        this.context = context.getApplicationContext();

        // 优先使用外部私有目录；若外置存储不可用则回退到内部私有目录
        File externalFilesDir = this.context.getExternalFilesDir("modules");
        if (externalFilesDir != null) {
            this.modulesDir = externalFilesDir;
        } else {
            this.modulesDir = new File(this.context.getFilesDir(), "modules");
        }

        // 创建模块根目录（应用有权限，直接 mkdirs）
        if (!modulesDir.exists()) {
            boolean created = modulesDir.mkdirs();
            if (created) {
                Log.i(TAG, "模块目录已创建: " + modulesDir.getAbsolutePath());
            } else {
                Log.e(TAG, "模块目录创建失败: " + modulesDir.getAbsolutePath());
            }
        } else {
            Log.i(TAG, "模块目录已存在: " + modulesDir.getAbsolutePath());
        }

        // 初始化内置模块
        initializeBuiltInModules();
    }

    /**
     * 初始化内置模块
     * 从 assets 目录直接复制内置模块到模块目录（无需 Shizuku）
     *
     * <p>
     * 更新规则：比较 assets 中 config.json 的 version 字段与已安装版本，
     * 若版本不同则自动覆盖更新（删除旧目录，重新安装）。
     */
    private void initializeBuiltInModules() {
        try {
            AssetManager assetManager = context.getAssets();
            String[] builtinModules = assetManager.list(BUILTIN_MODULES_DIR);

            if (builtinModules == null || builtinModules.length == 0) {
                Log.w(TAG, "没有找到内置模块");
                return;
            }

            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

            Log.i(TAG, "开始初始化内置模块，找到 " + builtinModules.length + " 个模块");
            for (String moduleName : builtinModules) {
                Log.d(TAG, "处理内置模块: " + moduleName);
                try {
                    // 读取 assets 中该模块的 config.json，获取最新版本号
                    String assetConfigPath = BUILTIN_MODULES_DIR + "/" + moduleName + "/" + CONFIG_FILE;
                    String assetVersion = "1.0.0";
                    try (InputStream is = assetManager.open(assetConfigPath)) {
                        StringBuilder sb = new StringBuilder();
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = is.read(buf)) != -1)
                            sb.append(new String(buf, 0, n));
                        assetVersion = new JSONObject(sb.toString()).optString("version", "1.0.0");
                    } catch (Exception e) {
                        Log.w(TAG, "读取 assets 版本号失败，使用默认值: " + moduleName, e);
                    }

                    // 检查已安装的 UUID 和版本号
                    String existingUuid = prefs.getString("builtin_" + moduleName, null);
                    String installedVersion = prefs.getString("builtin_" + moduleName + "_version", null);

                    if (existingUuid != null) {
                        File existingDir = new File(modulesDir, existingUuid);
                        boolean dirExists = existingDir.exists();
                        boolean isSameVersion = assetVersion.equals(installedVersion);

                        if (isSameVersion) {
                            Log.i(TAG, "内置模块已安装过且版本未变（可能已被用户删除），跳过: " + moduleName + " v" + assetVersion);
                            continue;
                        }

                        if (dirExists) {
                            Log.i(TAG, "内置模块有新版本 [" + installedVersion + " -> " + assetVersion + "]，更新: " + moduleName);
                            // 删除旧版本目录
                            deleteDirectory(existingDir);
                        } else {
                            Log.i(TAG, "内置模块有新版本且旧目录已被删除，重新安装: " + moduleName);
                        }
                    }

                    // 安装（首次 或 版本更新 或 目录丢失）
                    String moduleId = UUID.randomUUID().toString();
                    File moduleDirDest = new File(modulesDir, moduleId);
                    if (!moduleDirDest.mkdirs()) {
                        Log.e(TAG, "创建模块目录失败: " + moduleDirDest.getAbsolutePath());
                        continue;
                    }

                    // 从 assets 直接复制文件到模块目录
                    String assetPath = BUILTIN_MODULES_DIR + "/" + moduleName;
                    copyAssetFolder(assetManager, assetPath, moduleDirDest);

                    // 在 config.json 中追加 assetSource 字段，用于标识内置模块来源
                    File configFile = new File(moduleDirDest, CONFIG_FILE);
                    if (configFile.exists()) {
                        try {
                            String configContent = readFileContent(configFile);
                            JSONObject config = new JSONObject(configContent);
                            config.put("assetSource", moduleName);
                            try (FileOutputStream fos = new FileOutputStream(configFile)) {
                                fos.write(config.toString(2).getBytes());
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "更新配置文件失败: " + moduleName, e);
                        }
                    }

                    // 记录 UUID 和已安装版本到 SharedPreferences
                    prefs.edit()
                            .putString("builtin_" + moduleName, moduleId)
                            .putString("builtin_" + moduleName + "_version", assetVersion)
                            .apply();
                    Log.i(TAG, "成功安装内置模块: " + moduleName + " v" + assetVersion + " -> " + moduleId);

                } catch (Exception e) {
                    Log.e(TAG, "初始化内置模块失败: " + moduleName, e);
                }
            }

            Log.i(TAG, "内置模块初始化完成");

        } catch (Exception e) {
            Log.e(TAG, "初始化内置模块失败", e);
        }
    }

    /**
     * 从 assets 复制文件夹到目标目录（应用私有目录，直接使用 Java File API）
     */
    private void copyAssetFolder(AssetManager assetManager, String assetPath, File targetDir) throws IOException {
        String[] files = assetManager.list(assetPath);

        if (files == null || files.length == 0) {
            return;
        }

        for (String filename : files) {
            String fullAssetPath = assetPath + "/" + filename;
            File targetFile = new File(targetDir, filename);

            try {
                // 尝试列出子文件，如果有内容则说明是目录
                String[] subFiles = assetManager.list(fullAssetPath);
                if (subFiles != null && subFiles.length > 0) {
                    // 是目录，递归复制
                    targetFile.mkdirs();
                    copyAssetFolder(assetManager, fullAssetPath, targetFile);
                } else {
                    // 是文件，直接复制
                    copyAssetFile(assetManager, fullAssetPath, targetFile);
                }
            } catch (IOException e) {
                // 如果 list 失败，当作文件处理
                copyAssetFile(assetManager, fullAssetPath, targetFile);
            }
        }
    }

    /**
     * 从 assets 复制单个文件（直接使用 Java File API）
     */
    private void copyAssetFile(AssetManager assetManager, String assetPath, File targetFile) throws IOException {
        try (InputStream in = assetManager.open(assetPath);
                FileOutputStream out = new FileOutputStream(targetFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
    }

    /**
     * 读取文件内容为字符串
     */
    private String readFileContent(File file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    /**
     * 获取所有已安装的模块
     */
    public List<ModuleInfo> getAllModules() {
        List<ModuleInfo> modules = new ArrayList<>();

        if (!modulesDir.exists() || !modulesDir.isDirectory()) {
            return modules;
        }

        File[] moduleDirs = modulesDir.listFiles(File::isDirectory);
        if (moduleDirs == null) {
            return modules;
        }

        for (File moduleDir : moduleDirs) {
            try {
                ModuleInfo module = loadModuleFromDirectory(moduleDir);
                if (module != null) {
                    modules.add(module);
                }
            } catch (Exception e) {
                Log.e(TAG, "加载模块失败: " + moduleDir.getName(), e);
            }
        }

        return modules;
    }

    /**
     * 根据ID获取模块
     */
    public ModuleInfo getModuleById(String moduleId) {
        File moduleDir = new File(modulesDir, moduleId);
        if (!moduleDir.exists()) {
            return null;
        }
        return loadModuleFromDirectory(moduleDir);
    }

    /**
     * 从目录加载模块信息
     */
    private ModuleInfo loadModuleFromDirectory(File moduleDir) {
        try {
            File configFile = new File(moduleDir, CONFIG_FILE);
            if (!configFile.exists()) {
                Log.w(TAG, "配置文件不存在: " + moduleDir.getName());
                return null;
            }

            String configContent = readFileContent(configFile);
            JSONObject config = new JSONObject(configContent);

            ModuleInfo module = new ModuleInfo();
            module.setId(moduleDir.getName());
            module.setName(config.optString("name", "未命名模块"));
            module.setAuthor(config.optString("author", "未知作者"));
            module.setScope(config.optString("scope", "通用"));
            module.setDescription(config.optString("description", "暂无描述"));
            module.setCreatedTime(config.optLong("createdTime", System.currentTimeMillis()));
            module.setVersion(config.optString("version", "1.0.0")); // 读取版本号

            // 检查是否为内置模块（有 assetSource 字段）
            String assetSource = config.optString("assetSource", "");
            module.setBuiltin(!assetSource.isEmpty());

            // 读取模块类型
            String moduleType = config.optString("moduleType", "shell");
            module.setModuleType(moduleType);

            // 读取是否需要在新界面打开
            module.setNeedsNewUI(config.optBoolean("needsNewUI", true));

            // 读取是否需要Shizuku权限
            module.setNeedsShizuku(config.optBoolean("needsShizuku", true));

            // 读取是否可以删除（非内置模块强制设为 true）
            boolean canDelete = config.optBoolean("canDelete", true);
            if (!module.isBuiltin()) {
                canDelete = true;
            }
            module.setCanDelete(canDelete);

            module.setModuleDirPath(moduleDir.getAbsolutePath());
            module.setConfigPath(configFile.getAbsolutePath());

            File mainScript = new File(moduleDir, MAIN_SCRIPT);
            if (mainScript.exists()) {
                module.setMainScriptPath(mainScript.getAbsolutePath());
            }

            // 计算模块大小
            long size = calculateDirectorySize(moduleDir);
            module.setSizeBytes(size);

            return module;
        } catch (Exception e) {
            Log.e(TAG, "解析模块配置失败: " + moduleDir.getName(), e);
            return null;
        }
    }

    /**
     * 从 ZIP 文件导入模块（直接使用 Java File API，无需 Shizuku）
     *
     * <p>
     * 导入流程：
     * 1. 先解压到应用缓存临时目录
     * 2. 验证模块结构
     * 3. 将临时目录移动（重命名）到模块目录
     */
    public boolean importModule(Uri zipFileUri) {
        String moduleId = UUID.randomUUID().toString();
        // 先解压到临时目录，验证通过后再移动到正式位置
        File tempDir = new File(context.getCacheDir(), "import_tmp_" + moduleId);
        File moduleDirDest = new File(modulesDir, moduleId);

        try {
            // 1. 创建临时目录
            if (!tempDir.mkdirs()) {
                Log.e(TAG, "创建临时目录失败: " + tempDir.getAbsolutePath());
                return false;
            }

            // 2. 解压 ZIP 文件到临时目录
            try (InputStream inputStream = context.getContentResolver().openInputStream(zipFileUri);
                    ZipInputStream zipInputStream = new ZipInputStream(new BufferedInputStream(inputStream))) {

                if (inputStream == null) {
                    Log.e(TAG, "无法打开 ZIP 文件流，URI: " + zipFileUri);
                    return false;
                }

                ZipEntry entry;
                byte[] buffer = new byte[8192];

                while ((entry = zipInputStream.getNextEntry()) != null) {
                    String entryName = entry.getName();

                    // 安全检查：防止路径穿越攻击（Zip Slip）
                    File destFile = new File(tempDir, entryName);
                    String destCanonicalPath = destFile.getCanonicalPath();
                    String tempDirCanonicalPath = tempDir.getCanonicalPath();
                    if (!destCanonicalPath.startsWith(tempDirCanonicalPath + File.separator)
                            && !destCanonicalPath.equals(tempDirCanonicalPath)) {
                        Log.e(TAG, "检测到 Zip Slip 攻击，跳过条目: " + entryName);
                        zipInputStream.closeEntry();
                        continue;
                    }

                    if (entry.isDirectory()) {
                        destFile.mkdirs();
                    } else {
                        // 确保父目录存在
                        File parentDir = destFile.getParentFile();
                        if (parentDir != null && !parentDir.exists()) {
                            parentDir.mkdirs();
                        }
                        try (FileOutputStream fos = new FileOutputStream(destFile)) {
                            int len;
                            while ((len = zipInputStream.read(buffer)) > 0) {
                                fos.write(buffer, 0, len);
                            }
                        }
                    }
                    zipInputStream.closeEntry();
                }
            }

            // 3. 验证模块结构（在临时目录验证）
            if (!validateModuleStructure(tempDir)) {
                Log.e(TAG, "模块结构验证失败");
                deleteDirectory(tempDir);
                return false;
            }

            // 4. 将临时目录重命名为正式模块目录
            boolean moved = tempDir.renameTo(moduleDirDest);
            if (!moved) {
                // renameTo 在跨文件系统时可能失败，回退到复制+删除
                Log.w(TAG, "renameTo 失败，尝试复制+删除方式");
                if (!copyDirectory(tempDir, moduleDirDest)) {
                    Log.e(TAG, "复制模块目录失败");
                    deleteDirectory(moduleDirDest);
                    return false;
                }
                deleteDirectory(tempDir);
            }

            // 5. 安全清理：确保导入的模块不包含 assetSource 字段（防止伪装内置模块）
            File configFile = new File(moduleDirDest, CONFIG_FILE);
            if (configFile.exists()) {
                try {
                    String configContent = readFileContent(configFile);
                    JSONObject config = new JSONObject(configContent);
                    if (config.has("assetSource")) {
                        config.remove("assetSource");
                        try (FileOutputStream fos = new FileOutputStream(configFile)) {
                            fos.write(config.toString(2).getBytes());
                        }
                        Log.i(TAG, "已从导入的模块中移除伪造的 assetSource 字段");
                    }
                } catch (Exception e) {
                    Log.w(TAG, "清理导入模块配置文件失败", e);
                }
            }

            Log.i(TAG, "模块导入成功: " + moduleId + "，路径: " + moduleDirDest.getAbsolutePath());
            return true;

        } catch (Exception e) {
            Log.e(TAG, "导入模块失败", e);
            // 清理
            deleteDirectory(tempDir);
            deleteDirectory(moduleDirDest);
            return false;
        }
    }

    /**
     * 验证模块结构：必须包含 config.json 和 main.sh，且 config.json 中有 name 字段
     */
    public boolean validateModuleStructure(File moduleDir) {
        File configFile = new File(moduleDir, CONFIG_FILE);

        if (!configFile.exists()) {
            Log.e(TAG, "缺少配置文件: " + CONFIG_FILE);
            return false;
        }

        // 验证配置文件格式
        try {
            String configContent = readFileContent(configFile);
            JSONObject config = new JSONObject(configContent);

            if (!config.has("name") || config.optString("name", "").trim().isEmpty()) {
                Log.e(TAG, "配置文件缺少 name 字段");
                return false;
            }

            // 根据模块类型验证脚本文件
            String moduleType = config.optString("moduleType", "shell");
            if ("toggle".equals(moduleType)) {
                // 开关型：统一使用 main.sh，通过 ACTION 环境变量区分 enable/disable
                File mainScript = new File(moduleDir, MAIN_SCRIPT);
                if (!mainScript.exists()) {
                    Log.e(TAG, "开关型模块缺少 main.sh");
                    return false;
                }
            } else {
                // 普通型：需要 main.sh
                File mainScript = new File(moduleDir, MAIN_SCRIPT);
                if (!mainScript.exists()) {
                    Log.e(TAG, "缺少主脚本: " + MAIN_SCRIPT);
                    return false;
                }
            }

            return true;
        } catch (JSONException | IOException e) {
            Log.e(TAG, "配置文件格式错误", e);
            return false;
        }
    }

    /**
     * 删除模块（直接使用 Java File API，无需 Shizuku）
     */
    public boolean deleteModule(String moduleId) {
        File moduleDir = new File(modulesDir, moduleId);
        if (!moduleDir.exists()) {
            Log.w(TAG, "模块不存在: " + moduleId);
            return false;
        }

        boolean deleted = deleteDirectory(moduleDir);
        if (deleted) {
            // 故意不清除 SharedPreferences 中的内置模块记录
            // 这样下次验证时如果版本没变，就不会再自动释放它了
            Log.i(TAG, "模块已删除: " + moduleId);
        } else {
            Log.e(TAG, "模块删除失败: " + moduleId);
        }
        return deleted;
    }

    /**
     * 导出模块为 ZIP 文件，文件名使用模块的 name 字段
     */
    public File exportModule(String moduleId) {
        File moduleDir = new File(modulesDir, moduleId);
        if (!moduleDir.exists()) {
            return null;
        }

        try {
            File exportDir = new File(context.getExternalCacheDir(), "exports");
            if (!exportDir.exists()) {
                exportDir.mkdirs();
            }

            // 读取模块名称作为文件名，去除文件系统非法字符，回退到 moduleId
            String moduleName = moduleId;
            File configFile = new File(moduleDir, CONFIG_FILE);
            if (configFile.exists()) {
                try {
                    String configContent = readFileContent(configFile);
                    String nameFromConfig = new org.json.JSONObject(configContent).optString("name", "").trim();
                    if (!nameFromConfig.isEmpty()) {
                        // 将文件系统非法字符（\ / : * ? " < > |）替换为下划线
                        moduleName = nameFromConfig.replaceAll("[\\\\/:*?\"<>|]", "_");
                    }
                } catch (Exception e) {
                    Log.w(TAG, "读取模块名称失败，将使用 ID 作为文件名", e);
                }
            }

            File zipFile = new File(exportDir, moduleName + ".zip");

            try (FileOutputStream fos = new FileOutputStream(zipFile);
                    ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(fos))) {
                zipDirectory(moduleDir, "", zos);
            }

            return zipFile;
        } catch (IOException e) {
            Log.e(TAG, "导出模块失败", e);
            return null;
        }
    }

    /**
     * 压缩目录到 ZIP
     */
    private void zipDirectory(File directory, String basePath, ZipOutputStream zos) throws IOException {
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }

        byte[] buffer = new byte[8192];

        for (File file : files) {
            String entryName = basePath.isEmpty() ? file.getName() : basePath + "/" + file.getName();

            if (file.isDirectory()) {
                String path = entryName + "/";
                zos.putNextEntry(new ZipEntry(path));
                zos.closeEntry();
                zipDirectory(file, entryName, zos);
            } else {
                try (FileInputStream fis = new FileInputStream(file)) {
                    zos.putNextEntry(new ZipEntry(entryName));
                    int len;
                    while ((len = fis.read(buffer)) > 0) {
                        zos.write(buffer, 0, len);
                    }
                    zos.closeEntry();
                }
            }
        }
    }

    /**
     * 递归复制目录（用于 renameTo 跨文件系统失败时的回退方案）
     */
    private boolean copyDirectory(File src, File dest) {
        if (src.isDirectory()) {
            if (!dest.exists() && !dest.mkdirs()) {
                return false;
            }
            String[] children = src.list();
            if (children != null) {
                for (String child : children) {
                    if (!copyDirectory(new File(src, child), new File(dest, child))) {
                        return false;
                    }
                }
            }
            return true;
        } else {
            try (FileInputStream fis = new FileInputStream(src);
                    FileOutputStream fos = new FileOutputStream(dest)) {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = fis.read(buffer)) > 0) {
                    fos.write(buffer, 0, len);
                }
                return true;
            } catch (IOException e) {
                Log.e(TAG, "复制文件失败: " + src.getAbsolutePath(), e);
                return false;
            }
        }
    }

    /**
     * 递归删除目录
     */
    private boolean deleteDirectory(File directory) {
        if (directory == null || !directory.exists()) {
            return true;
        }
        if (directory.isDirectory()) {
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    deleteDirectory(file);
                }
            }
        }
        return directory.delete();
    }

    /**
     * 计算目录大小
     */
    private long calculateDirectorySize(File directory) {
        long size = 0;
        if (directory.isDirectory()) {
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        size += calculateDirectorySize(file);
                    } else {
                        size += file.length();
                    }
                }
            }
        } else {
            size = directory.length();
        }
        return size;
    }

    /**
     * 获取模块目录（供外部使用，例如 ModuleExecutor 获取路径注入到 shell 环境变量）
     */
    public File getModulesDirectory() {
        return modulesDir;
    }
}
