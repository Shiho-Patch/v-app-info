package dev.xw.androidtoolkit.util;

import android.content.Context;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 网络策略管理工具类 - 基于 Android cmd connectivity 命令
 *
 * 实现原理：
 * 通过 Shizuku 权限以 shell 身份执行 Android 内置的 connectivity 命令：
 * - cmd connectivity set-chain3-enabled true (开启 App 级防火墙过滤链)
 * - cmd connectivity set-package-networking-enabled false <pkg> (禁网)
 * - cmd connectivity set-package-networking-enabled true <pkg> (恢复网络)
 * - cmd connectivity get-package-networking-enabled <pkg> (状态查询)
 *
 * 状态查询策略：
 * 由于系统防卸载策略，应用卸载重装或应用自身被卸载时，Prefs 可能会丢失，
 * 但实际上通过 cmd 设置的 policy 可能仍然作用于系统。
 * 因此，依然采用【实时系统命令查询】方案：
 * - 单应用查询：执行单条 get 命令。
 * - 批量加载时：采用「命令拼接批处理」，每50条指令拼接为一次 sh 执行，
 * 一次性解析结果输出，极大减小启动 Shell 进程的额外性能开销。
 *
 * 要求：需要安装并启动 Shizuku 服务，Android 11 (API 30) 或更高版本
 */
public class NetworkPolicyUtils {
    private static final String TAG = "NetworkPolicyUtils";

    // 内存缓存：packageName -> isBlocked，仅供非常频繁的 UI 判断使用（有效期3秒）
    private static final long CACHE_VALIDITY_MS = 3000;

    private static class CacheEntry {
        final boolean isBlocked;
        final long timestamp;

        CacheEntry(boolean isBlocked) {
            this.isBlocked = isBlocked;
            this.timestamp = System.currentTimeMillis();
        }

        boolean isValid() {
            return System.currentTimeMillis() - timestamp < CACHE_VALIDITY_MS;
        }
    }

    private static final Map<String, CacheEntry> statusCache = new HashMap<>();

    // -------------------- 公开 API --------------------

    /**
     * 检查是否可以使用网络策略管理功能（Shizuku 已连接并授权）
     */
    public static boolean isAvailable() {
        return ShizukuShellUtils.isShizukuAvailable();
    }

    /**
     * 禁用指定应用的网络访问
     * 
     * @param context     上下文
     * @param packageName 应用包名
     * @return 是否成功
     */
    public static boolean blockAppNetwork(Context context, String packageName) {
        if (!isAvailable()) {
            Log.e(TAG, "Shizuku 不可用，无法禁用网络: " + packageName);
            return false;
        }

        // 确保全局防火墙过滤链已开启
        boolean chain3Ok = execShell(context, "cmd connectivity set-chain3-enabled true");
        if (!chain3Ok) {
            Log.e(TAG, "开启 chain3 失败");
            return false;
        }

        // 封锁该包名的网络
        boolean success = execShell(context,
                "cmd connectivity set-package-networking-enabled false " + packageName);

        if (success) {
            Log.i(TAG, "已禁用应用网络: " + packageName);
            updateCache(packageName, true);
        } else {
            Log.e(TAG, "禁用应用网络失败: " + packageName);
        }
        return success;
    }

    /**
     * 恢复指定应用的网络访问
     * 
     * @param context     上下文
     * @param packageName 应用包名
     * @return 是否成功
     */
    public static boolean unblockAppNetwork(Context context, String packageName) {
        if (!isAvailable()) {
            Log.e(TAG, "Shizuku 不可用，无法恢复网络: " + packageName);
            return false;
        }

        boolean success = execShell(context,
                "cmd connectivity set-package-networking-enabled true " + packageName);

        if (success) {
            Log.i(TAG, "已恢复应用网络: " + packageName);
            updateCache(packageName, false);
        } else {
            Log.e(TAG, "恢复应用网络失败: " + packageName);
        }
        return success;
    }

    /**
     * 实时查询应用是否被禁用网络
     * 
     * @param context     上下文
     * @param packageName 应用包名
     * @return 是否被禁用
     */
    public static boolean isNetworkBlocked(Context context, String packageName) {
        // 短期高频访问优化
        synchronized (statusCache) {
            CacheEntry cached = statusCache.get(packageName);
            if (cached != null && cached.isValid()) {
                return cached.isBlocked;
            }
        }

        if (!isAvailable()) {
            return false;
        }

        boolean isBlocked = queryNetworkBlockedSingle(context, packageName);

        synchronized (statusCache) {
            statusCache.put(packageName, new CacheEntry(isBlocked));
        }
        return isBlocked;
    }

    /**
     * 手动更新缓存（由 AppNetworkManager 调用）
     */
    public static void updateCache(String packageName, boolean isBlocked) {
        synchronized (statusCache) {
            statusCache.put(packageName, new CacheEntry(isBlocked));
        }
    }

    /**
     * 清空所有缓存
     */
    public static void clearCache() {
        synchronized (statusCache) {
            statusCache.clear();
        }
    }

    // -------------------- 私有方法 --------------------

    /**
     * 请求执行单个包的网络允许状态
     * 输出预期："com.package.name:allow" 或 "com.package.name:deny"
     */
    private static boolean queryNetworkBlockedSingle(Context context, String packageName) {
        ShizukuShellUtils.CommandResult result = ShizukuShellUtils.executeShellCommandWithOutput(
                context, "/system/bin/sh", "-c",
                "cmd connectivity get-package-networking-enabled " + packageName);

        if (!result.isSuccess() && result.getOutput().isEmpty()) {
            Log.w(TAG, "查询失败: " + packageName + " exit=" + result.getExitCode());
            return false;
        }

        String output = result.getOutput().trim();
        return output.endsWith(":deny");
    }

    /**
     * 执行 shell 命令（不关心输出，只关心是否非异常退出码 0）
     */
    private static boolean execShell(Context context, String cmd) {
        ShizukuShellUtils.CommandResult result = ShizukuShellUtils.executeShellCommandWithOutput(
                context, "/system/bin/sh", "-c", cmd);
        if (!result.isSuccess()) {
            Log.w(TAG, "命令执行失败: " + cmd + " | exit=" + result.getExitCode()
                    + " | output=" + result.getOutput());
        }
        return result.isSuccess();
    }
}
