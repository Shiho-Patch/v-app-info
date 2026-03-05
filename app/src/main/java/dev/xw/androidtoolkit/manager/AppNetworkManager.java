package dev.xw.androidtoolkit.manager;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.Log;
import android.util.TypedValue;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import dev.xw.androidtoolkit.model.AppInfo;
import dev.xw.androidtoolkit.util.NetworkPolicyUtils;
import dev.xw.androidtoolkit.util.ShizukuShellUtils;
import dev.xw.androidtoolkit.util.ToastUtils;

/**
 * 应用网络管理器
 * 负责处理应用的网络限制功能
 *
 * 实现原理：
 * 通过 Shizuku 执行 Android 原生 cmd connectivity 命令控制应用网络访问。
 * 要求：已安装并启动 Shizuku 服务，Android 11 (API 30)+ 设备。
 */
public class AppNetworkManager {
    private static final String TAG = "AppNetworkManager";

    private final Context context;
    private final Fragment fragment;

    // 限制最高3个并发，防止快速滑动时启动过多 shell 导致系统负载过高
    private final ExecutorService queryExecutor = Executors.newFixedThreadPool(3);

    /**
     * 网络状态改变监听接口
     */
    public interface OnNetworkStateChangeListener {
        /**
         * 网络状态改变成功
         * 
         * @param appInfo   应用信息
         * @param isBlocked 是否被禁用网络
         */
        void onNetworkStateChanged(AppInfo appInfo, boolean isBlocked);

        /**
         * 网络状态改变失败
         * 
         * @param appInfo 应用信息
         * @param error   错误信息
         */
        void onNetworkStateChangeFailed(AppInfo appInfo, String error);
    }

    public AppNetworkManager(Context context, Fragment fragment) {
        this.context = context;
        this.fragment = fragment;
    }

    /**
     * 检查网络管理功能是否可用（Shizuku 已连接并授权）
     */
    public boolean isAvailable() {
        return NetworkPolicyUtils.isAvailable();
    }

    /**
     * 切换应用的网络状态（允许/禁用）
     * 实时查询当前状态后执行反向操作，按钮禁用期间防止重复点击
     *
     * @param appInfo  要操作的应用信息
     * @param button   相关按钮控件，用于更新 UI 状态
     * @param listener 状态改变监听器
     */
    public void toggleNetworkState(AppInfo appInfo, MaterialButton button,
            OnNetworkStateChangeListener listener) {
        if (!ShizukuShellUtils.isShizukuAvailable()) {
            showShizukuNotAvailableDialog(appInfo);
            if (listener != null) {
                listener.onNetworkStateChangeFailed(appInfo, "Shizuku 不可用");
            }
            return;
        }

        // 禁用按钮防止重复点击
        button.setEnabled(false);

        new Thread(() -> {
            try {
                // 实时查询当前的网络状态
                boolean currentBlocked = NetworkPolicyUtils.isNetworkBlocked(context, appInfo.packageName);
                boolean newState = !currentBlocked; // 切换方向

                Log.i(TAG, "切换网络状态: " + appInfo.packageName
                        + " 当前=" + currentBlocked + " 目标=" + newState);

                boolean success = newState
                        ? NetworkPolicyUtils.blockAppNetwork(context, appInfo.packageName)
                        : NetworkPolicyUtils.unblockAppNetwork(context, appInfo.packageName);

                if (fragment.getActivity() == null)
                    return;

                fragment.requireActivity().runOnUiThread(() -> {
                    button.setEnabled(true);
                    if (success) {
                        appInfo.networkState = newState ? 3 : 2;
                        updateNetworkButton(button, appInfo);
                        ToastUtils.showShort(fragment.requireContext(),
                                appInfo.appName + (newState ? " 已禁用网络" : " 已恢复网络"));
                        if (listener != null) {
                            listener.onNetworkStateChanged(appInfo, newState);
                        }
                    } else {
                        showOperationFailedDialog(appInfo, newState);
                        if (listener != null) {
                            listener.onNetworkStateChangeFailed(appInfo, "操作失败");
                        }
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "切换网络状态异常", e);
                if (fragment.getActivity() != null) {
                    fragment.requireActivity().runOnUiThread(() -> {
                        button.setEnabled(true);
                        ToastUtils.showShort(fragment.requireContext(), "操作异常: " + e.getMessage());
                        if (listener != null) {
                            listener.onNetworkStateChangeFailed(appInfo, e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    /**
     * 更新网络按钮的外观
     * 四态渲染：未加载(0)/加载中(1)/未禁网(2)/已禁网(3)
     *
     * @param button  按钮控件
     * @param appInfo 应用信息
     */
    public void updateNetworkButton(MaterialButton button, AppInfo appInfo) {
        button.setEnabled(true);
        switch (appInfo.networkState) {
            case 0:
            case 1:
                // 获取中
                button.setText("获取中");
                button.setEnabled(false);
                button.setIcon(null);
                button.setBackgroundColor(getColorFromAttribute(android.R.attr.colorBackgroundFloating));
                button.setTextColor(getColorFromAttribute(android.R.attr.textColorHint));
                break;
            case 2:
                // 当前已联网 → 显示"禁网"（点击后禁用）
                button.setText("禁网");
                button.setIcon(null);
                button.setBackgroundColor(
                        getColorFromAttribute(com.google.android.material.R.attr.colorErrorContainer));
                button.setTextColor(getColorFromAttribute(com.google.android.material.R.attr.colorOnErrorContainer));
                break;
            case 3:
                // 当前已禁网 → 显示"联网"（点击后恢复）
                button.setText("联网");
                button.setIcon(null);
                button.setBackgroundColor(
                        getColorFromAttribute(com.google.android.material.R.attr.colorTertiaryContainer));
                button.setTextColor(getColorFromAttribute(com.google.android.material.R.attr.colorOnTertiaryContainer));
                break;
        }
    }

    /**
     * 触发异步查询单应用网络状态（懒加载专用）
     */
    public void loadNetworkStateAsync(AppInfo appInfo, int position, Runnable onComplete) {
        queryExecutor.execute(() -> {
            try {
                boolean isBlocked = NetworkPolicyUtils.isNetworkBlocked(context, appInfo.packageName);
                // 2 = 未禁网(允许), 3 = 禁网(限制)
                appInfo.networkState = isBlocked ? 3 : 2;

                if (fragment.getActivity() != null) {
                    fragment.requireActivity().runOnUiThread(onComplete);
                }
            } catch (Exception e) {
                Log.e(TAG, "异步查询状态失败: " + appInfo.packageName, e);
                // 失败时恢复为0，以便下次还能重试
                appInfo.networkState = 0;
                if (fragment.getActivity() != null) {
                    fragment.requireActivity().runOnUiThread(onComplete);
                }
            }
        });
    }

    /**
     * 从当前主题解析颜色属性
     */
    private int getColorFromAttribute(int attributeId) {
        TypedValue typedValue = new TypedValue();
        context.getTheme().resolveAttribute(attributeId, typedValue, true);
        return typedValue.data;
    }

    /**
     * 显示 Shizuku 不可用的提示对话框
     */
    private void showShizukuNotAvailableDialog(AppInfo appInfo) {
        String blockCmd = "cmd connectivity set-chain3-enabled true && "
                + "cmd connectivity set-package-networking-enabled false " + appInfo.packageName;
        String unblockCmd = "cmd connectivity set-package-networking-enabled true " + appInfo.packageName;
        String allCmds = "# 禁用网络\n" + blockCmd + "\n\n# 恢复网络\n" + unblockCmd;

        if (fragment.getActivity() == null)
            return;
        fragment.requireActivity().runOnUiThread(() -> new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle("需要 Shizuku 权限")
                .setMessage("网络限制功能需要 Shizuku 权限。\n\n"
                        + "请确保：\n"
                        + "1. 已安装 Shizuku 应用\n"
                        + "2. Shizuku 服务已启动\n"
                        + "3. 已授权本应用使用 Shizuku\n\n"
                        + "或手动执行以下 ADB 命令：\n\n"
                        + "禁网：\n" + blockCmd + "\n\n"
                        + "恢复：\n" + unblockCmd)
                .setPositiveButton("复制命令", (d, w) -> copyToClipboard("网络命令", allCmds))
                .setNegativeButton("关闭", null)
                .show());
    }

    /**
     * 显示操作失败的提示对话框
     */
    private void showOperationFailedDialog(AppInfo appInfo, boolean isBlocking) {
        String cmd;
        String operationName;
        if (isBlocking) {
            cmd = "cmd connectivity set-chain3-enabled true && "
                    + "cmd connectivity set-package-networking-enabled false " + appInfo.packageName;
            operationName = "禁用网络";
        } else {
            cmd = "cmd connectivity set-package-networking-enabled true " + appInfo.packageName;
            operationName = "恢复网络";
        }

        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(operationName + "失败")
                .setMessage("无法" + operationName + "：" + appInfo.appName + "\n\n"
                        + "应用包名：" + appInfo.packageName + "\n\n"
                        + "可能原因：\n"
                        + "1. Shizuku 服务异常，请重启 Shizuku\n"
                        + "2. 设备 Android 版本低于 11\n\n"
                        + "可手动执行以下命令：\n" + cmd)
                .setPositiveButton("复制命令", (d, w) -> copyToClipboard(operationName + "命令", cmd))
                .setNegativeButton("关闭", null)
                .show();
    }

    /**
     * 复制文本到剪贴板
     */
    private void copyToClipboard(String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText(label, text);
        clipboard.setPrimaryClip(clip);
        Toast.makeText(context, "已复制命令到剪贴板", Toast.LENGTH_SHORT).show();
    }
}
