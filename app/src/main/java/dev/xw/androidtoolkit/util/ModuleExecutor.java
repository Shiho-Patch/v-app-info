package dev.xw.androidtoolkit.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;

import dev.xw.androidtoolkit.model.ModuleInfo;
import rikka.shizuku.ShizukuRemoteProcess;

/**
 * 模块执行器
 * 负责执行模块脚本
 */
public class ModuleExecutor {
    private static final String TAG = "ModuleExecutor";

    private final Context context;
    private final Handler mainHandler;

    public ModuleExecutor(Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    /**
     * 执行回调接口
     */
    public interface ExecutionCallback {
        void onOutput(String output);

        void onError(String error);

        void onComplete(int exitCode, long executionTime);
    }

    /**
     * 执行模块
     */
    public void executeModule(ModuleInfo module, ExecutionCallback callback) {
        if (module == null || module.getMainScriptPath() == null) {
            if (callback != null) {
                mainHandler.post(() -> callback.onError("模块信息无效\n"));
                mainHandler.post(() -> callback.onComplete(-1, 0));
            }
            return;
        }

        // 在后台线程执行
        new Thread(() -> {
            long startTime = System.currentTimeMillis();

            try {
                // 读取脚本内容
                File scriptFile = new File(module.getMainScriptPath());
                if (!scriptFile.exists()) {
                    if (callback != null) {
                        mainHandler.post(() -> callback.onError("模块文件不存在: " + module.getMainScriptPath() + "\n"));
                        mainHandler.post(() -> callback.onComplete(-1, System.currentTimeMillis() - startTime));
                    }
                    return;
                }

                StringBuilder scriptContent = new StringBuilder();

                // 注入模块目录环境变量并切换工作目录
                if (module.getModuleDirPath() != null) {
                    scriptContent.append("export MODULE_DIR='").append(module.getModuleDirPath()).append("'\n");
                    scriptContent.append("cd '").append(module.getModuleDirPath()).append("'\n");
                    Log.d(TAG, "设置 MODULE_DIR 并切换到: " + module.getModuleDirPath());
                } else {
                    Log.w(TAG, "警告: MODULE_DIR 为空，模块可能无法访问其资源文件");
                }

                try (BufferedReader reader = new BufferedReader(new FileReader(scriptFile))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        scriptContent.append(line).append("\n");
                    }
                }

                // 创建Shell进程
                Process process = null;
                if (module.isNeedsShizuku()) {
                    process = ShizukuShellUtils.newShellProcess();
                } else {
                    try {
                        process = Runtime.getRuntime().exec("sh");
                    } catch (IOException e) {
                        Log.e(TAG, "创建普通Shell进程失败", e);
                    }
                }

                if (process == null) {
                    if (callback != null) {
                        mainHandler.post(() -> callback
                                .onError(module.isNeedsShizuku() ? "创建Shell进程失败\n提示：请确保 Shizuku 已启动并授予权限\n"
                                        : "创建普通Shell进程失败\n"));
                        mainHandler.post(() -> callback.onComplete(-1, System.currentTimeMillis() - startTime));
                    }
                    return;
                }

                final Process finalProcess = process;

                // 启动输出读取线程
                Thread outputThread = new Thread(() -> {
                    try {
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(finalProcess.getInputStream()));
                        String line;
                        while ((line = reader.readLine()) != null) {
                            String finalLine = line;
                            if (callback != null) {
                                mainHandler.post(() -> callback.onOutput(finalLine + "\n"));
                            }
                        }
                        reader.close();
                    } catch (IOException e) {
                        Log.e(TAG, "读取输出失败", e);
                    }
                });
                outputThread.start();

                // 启动错误输出读取线程
                Thread errorThread = new Thread(() -> {
                    try {
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(finalProcess.getErrorStream()));
                        String line;
                        while ((line = reader.readLine()) != null) {
                            String finalLine = line;
                            if (callback != null) {
                                mainHandler.post(() -> callback.onError(finalLine + "\n"));
                            }
                        }
                        reader.close();
                    } catch (IOException e) {
                        Log.e(TAG, "读取错误输出失败", e);
                    }
                });
                errorThread.start();

                // 写入脚本内容到Shell进程
                OutputStream out = process.getOutputStream();
                out.write((scriptContent.toString() + "\n").getBytes());
                out.flush();
                out.write("exit\n".getBytes());
                out.flush();
                out.close();

                // 等待进程结束
                int exitCode = process.waitFor();
                long executionTime = System.currentTimeMillis() - startTime;

                // 等待输出线程结束
                try {
                    outputThread.join(500);
                    errorThread.join(500);
                } catch (InterruptedException e) {
                    Log.e(TAG, "等待输出线程失败", e);
                }

                // 销毁进程
                process.destroy();

                // 回调完成
                if (callback != null) {
                    long finalExecutionTime = executionTime;
                    mainHandler.post(() -> callback.onComplete(exitCode, finalExecutionTime));
                }

            } catch (Exception e) {
                Log.e(TAG, "执行模块失败", e);
                if (callback != null) {
                    mainHandler.post(() -> callback.onError("执行异常: " + e.getMessage()));
                    mainHandler.post(() -> callback.onComplete(-1, System.currentTimeMillis() - startTime));
                }
            }
        }).start();
    }

    /**
     * 执行模块脚本文件
     * 直接执行指定的脚本文件路径
     */
    public void executeScriptFile(String scriptPath, ExecutionCallback callback) {
        executeScriptFile(scriptPath, true, callback); // 默认需要 Shizuku以兼容旧代码
    }

    public void executeScriptFile(String scriptPath, boolean needsShizuku, ExecutionCallback callback) {
        File scriptFile = new File(scriptPath);
        if (!scriptFile.exists()) {
            if (callback != null) {
                mainHandler.post(() -> callback.onError("模块文件不存在: " + scriptPath + "\n"));
                mainHandler.post(() -> callback.onComplete(-1, 0));
            }
            return;
        }

        ModuleInfo tempModule = new ModuleInfo();
        tempModule.setMainScriptPath(scriptPath);
        tempModule.setNeedsShizuku(needsShizuku);
        // 设置模块目录为脚本文件的父目录
        if (scriptFile.getParentFile() != null) {
            tempModule.setModuleDirPath(scriptFile.getParentFile().getAbsolutePath());
            Log.d(TAG, "executeScriptFile - 设置 MODULE_DIR: " + scriptFile.getParentFile().getAbsolutePath());
        }
        executeModule(tempModule, callback);
    }

    /**
     * 执行开关型模块的 main.sh
     * 脚本内部通过 get_status 自行判断当前状态并执行相反操作
     *
     * @param module   开关型模块
     * @param callback 执行回调
     */
    public void executeToggleScript(ModuleInfo module, ExecutionCallback callback) {
        if (module == null || module.getModuleDirPath() == null) {
            if (callback != null) {
                mainHandler.post(() -> callback.onError("模块信息无效\n"));
                mainHandler.post(() -> callback.onComplete(-1, 0));
            }
            return;
        }
        String scriptPath = module.getModuleDirPath() + "/main.sh";
        executeScriptFile(scriptPath, module.isNeedsShizuku(), callback);
    }

    /**
     * 查询开关型模块当前状态的回调接口
     */
    public interface QueryStatusCallback {
        /** @param enabled true=已开启，false=已关闭 */
        void onResult(boolean enabled);

        void onError(String error);
    }

    /**
     * 查询开关型模块的当前状态
     * 向 main.sh 注入 ACTION=status，由脚本内的 get_status 函数输出 "1"（已开启）或 "0"（已关闭）
     *
     * @param module   开关型模块
     * @param callback 查询结果回调
     */
    public void queryToggleStatus(ModuleInfo module, QueryStatusCallback callback) {
        if (module == null || module.getModuleDirPath() == null) {
            if (callback != null)
                mainHandler.post(() -> callback.onError("模块信息无效"));
            return;
        }

        String scriptPath = module.getModuleDirPath() + "/main.sh";
        File scriptFile = new File(scriptPath);
        if (!scriptFile.exists()) {
            if (callback != null)
                mainHandler.post(() -> callback.onError("main.sh 不存在"));
            return;
        }

        new Thread(() -> {
            try {
                StringBuilder scriptContent = new StringBuilder();
                scriptContent.append("export MODULE_DIR='").append(module.getModuleDirPath()).append("'\n");
                scriptContent.append("cd '").append(module.getModuleDirPath()).append("'\n");
                scriptContent.append("export ACTION='status'\n");
                try (BufferedReader reader = new BufferedReader(new FileReader(scriptFile))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        scriptContent.append(line).append("\n");
                    }
                }

                Process process = null;
                if (module.isNeedsShizuku()) {
                    process = ShizukuShellUtils.newShellProcess();
                } else {
                    try {
                        process = Runtime.getRuntime().exec("sh");
                    } catch (IOException e) {
                        Log.e(TAG, "创建普通Shell进程失败", e);
                    }
                }

                if (process == null) {
                    if (callback != null)
                        mainHandler.post(() -> callback.onError("创建Shell进程失败"));
                    return;
                }

                final Process finalProcess = process;

                // 捕获 stdout
                StringBuilder output = new StringBuilder();
                Thread outputThread = new Thread(() -> {
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(finalProcess.getInputStream()))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            output.append(line.trim());
                        }
                    } catch (IOException e) {
                        Log.e(TAG, "读取 main.sh 状态输出失败", e);
                    }
                });
                outputThread.start();

                // 忽略 stderr
                Thread errorThread = new Thread(() -> {
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(finalProcess.getErrorStream()))) {
                        while (reader.readLine() != null) {
                            /* 忽略 */ }
                    } catch (IOException ignored) {
                    }
                });
                errorThread.start();

                OutputStream out = process.getOutputStream();
                out.write((scriptContent.toString() + "\n").getBytes());
                out.flush();
                out.write("exit\n".getBytes());
                out.flush();
                out.close();
                process.waitFor();
                outputThread.join(500);
                errorThread.join(200);
                process.destroy();

                boolean enabled = "1".equals(output.toString().trim());
                if (callback != null)
                    mainHandler.post(() -> callback.onResult(enabled));

            } catch (Exception e) {
                Log.e(TAG, "查询模块状态失败", e);
                if (callback != null)
                    mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        }).start();
    }
}
