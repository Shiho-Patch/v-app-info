package dev.xw.androidtoolkit;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.File;
import java.util.List;

import dev.xw.androidtoolkit.adapter.ModuleAdapter;
import dev.xw.androidtoolkit.model.ModuleInfo;
import dev.xw.androidtoolkit.util.ModuleExecutor;
import dev.xw.androidtoolkit.util.ModuleManager;
import dev.xw.androidtoolkit.util.ShizukuStatusHelper;
import dev.xw.androidtoolkit.util.WindowInsetsUtils;

/**
 * 模块管理Fragment
 */
public class ModuleManagementFragment extends Fragment {

    private static final String TAG = "ModuleManagementFragment";

    private RecyclerView rvModules;
    private LinearLayout emptyState;
    private FloatingActionButton fabImport;

    private ModuleAdapter moduleAdapter;
    private ModuleManager moduleManager;
    private ModuleExecutor moduleExecutor;

    // 文件选择器
    private ActivityResultLauncher<Intent> filePickerLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 初始化文件选择器
        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            importModule(uri);
                        }
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_module_management, container, false);

        // 应用WindowInsets处理
        WindowInsetsUtils.applyWindowInsets(
                view,
                R.id.app_bar_layout,
                R.id.rv_modules,
                "ModuleManagementFragment");

        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        initViews(view);
        initManagers();
        setupRecyclerView();
        loadModules();
    }

    private void initViews(View view) {
        MaterialToolbar toolbar = view.findViewById(R.id.toolbar);
        rvModules = view.findViewById(R.id.rv_modules);
        emptyState = view.findViewById(R.id.empty_state);
        fabImport = view.findViewById(R.id.fab_import);

        // FAB点击事件
        fabImport.setOnClickListener(v -> openFilePicker());
    }

    private void initManagers() {
        moduleManager = new ModuleManager(requireContext());
        moduleExecutor = new ModuleExecutor(requireContext());
    }

    private void setupRecyclerView() {
        moduleAdapter = new ModuleAdapter();
        rvModules.setLayoutManager(new LinearLayoutManager(getContext()));
        rvModules.setAdapter(moduleAdapter);

        // 设置操作监听器
        moduleAdapter.setOnModuleActionListener(new ModuleAdapter.OnModuleActionListener() {
            @Override
            public void onPlayClick(ModuleInfo module) {
                executeModule(module);
            }

            @Override
            public void onShareClick(ModuleInfo module) {
                shareModule(module);
            }

            @Override
            public void onDeleteClick(ModuleInfo module) {
                if (!module.isCanDelete()) {
                    com.google.android.material.snackbar.Snackbar snackbar = com.google.android.material.snackbar.Snackbar
                            .make(
                                    rvModules, "此模块不可删除",
                                    com.google.android.material.snackbar.Snackbar.LENGTH_SHORT);
                    android.view.View snackView = snackbar.getView();
                    snackView.setBackgroundTintList(
                            android.content.res.ColorStateList.valueOf(
                                    com.google.android.material.color.MaterialColors.getColor(
                                            rvModules,
                                            com.google.android.material.R.attr.colorPrimaryContainer, 0)));
                    snackbar.setTextColor(
                            com.google.android.material.color.MaterialColors.getColor(
                                    rvModules,
                                    com.google.android.material.R.attr.colorOnPrimaryContainer, 0));
                    snackbar.show();
                    return;
                }
                showDeleteConfirmDialog(module);
            }

            @Override
            public void onToggleChange(ModuleInfo module, boolean enabled) {
                executeToggleModule(module, enabled);
            }
        });
    }

    private void loadModules() {
        List<ModuleInfo> modules = moduleManager.getAllModules();
        moduleAdapter.setModules(modules);

        // 异步查询每个 toggle 模块的真实系统状态，初始化开关显示
        for (ModuleInfo module : modules) {
            if (module.isToggleType()) {
                moduleExecutor.queryToggleStatus(module, new ModuleExecutor.QueryStatusCallback() {
                    @Override
                    public void onResult(boolean enabled) {
                        if (isAdded() && getContext() != null) {
                            moduleAdapter.updateToggleState(getContext(), module.getId(), enabled);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        Log.w(TAG, "查询模块状态失败 [" + module.getName() + "]: " + error);
                    }
                });
            }
        }

        // 显示或隐藏空状态
        if (modules.isEmpty()) {
            rvModules.setVisibility(View.GONE);
            emptyState.setVisibility(View.VISIBLE);
        } else {
            rvModules.setVisibility(View.VISIBLE);
            emptyState.setVisibility(View.GONE);
        }
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("application/zip");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        filePickerLauncher.launch(Intent.createChooser(intent, "选择模块ZIP文件"));
    }

    private void importModule(Uri zipFileUri) {
        // 显示进度对话框
        AlertDialog progressDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("导入模块")
                .setMessage("正在导入模块，请稍候...")
                .setCancelable(false)
                .create();
        progressDialog.show();

        // 在后台线程导入
        new Thread(() -> {
            boolean success = moduleManager.importModule(zipFileUri);

            requireActivity().runOnUiThread(() -> {
                progressDialog.dismiss();

                if (success) {
                    Toast.makeText(getContext(), "模块导入成功", Toast.LENGTH_SHORT).show();
                    loadModules();
                } else {
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle("导入失败")
                            .setMessage("模块导入失败，请确保ZIP文件包含有效的模块配置(config.json)和主文件(main.sh)")
                            .setPositiveButton("确定", null)
                            .show();
                }
            });
        }).start();
    }

    /**
     * 检查 Shizuku 授权状态，通过则执行 action，否则弹出提示对话框
     * 
     * @param action          Shizuku 已授权时要执行的操作
     * @param onNotAuthorized Shizuku 未授权时额外要执行的 UI 回滚操作（可为 null）
     */
    private void checkShizukuAndRun(Runnable action, Runnable onNotAuthorized) {
        int status = ShizukuStatusHelper.getShizukuStatusCode();
        if (status == ShizukuStatusHelper.STATUS_WORKING) {
            action.run();
            return;
        }
        // 未授权：先回滚 UI
        if (onNotAuthorized != null) {
            onNotAuthorized.run();
        }
        // 构造提示信息
        String message;
        if (status == ShizukuStatusHelper.STATUS_NOT_RUNNING) {
            message = "Shizuku 服务未运行，请先启动 Shizuku 并授予权限后再试。";
        } else if (status == ShizukuStatusHelper.STATUS_NO_PERMISSION) {
            message = "尚未授权本应用使用 Shizuku，请在 Shizuku 应用中授予权限后再试。";
        } else {
            message = "Shizuku 状态异常，请确认 Shizuku 已正常运行并已授权。";
        }
        // 使用自定义布局，风格与设备改名弹窗一致
        android.view.View dialogView = android.view.LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_shizuku_auth_required, null);
        android.widget.TextView tvMessage = dialogView.findViewById(R.id.tv_shizuku_message);
        tvMessage.setText(message);

        new MaterialAlertDialogBuilder(requireContext())
                .setView(dialogView)
                .setPositiveButton("确定", null)
                .setNegativeButton("查看帮助", (dialog, which) -> ShizukuStatusHelper.openShizukuWebsite(requireContext()))
                .show();
    }

    private void executeModule(ModuleInfo module) {
        Runnable executeAction = () -> {
            if (!module.isNeedsNewUI()) {
                // 不需新UI，直接后台执行
                moduleExecutor.executeModule(module, new ModuleExecutor.ExecutionCallback() {
                    @Override
                    public void onOutput(String output) {
                        // 静默执行，忽略输出
                    }

                    @Override
                    public void onError(String error) {
                        Log.w(TAG, "后台脚本执行错误: " + error);
                    }

                    @Override
                    public void onComplete(int exitCode, long executionTime) {
                        if (!isAdded())
                            return;
                        if (exitCode != 0) {
                            showModuleErrorDialog(module.getName() + " 执行失败（exitCode=" + exitCode + "）");
                        }
                    }
                });
            } else {
                // 启动全屏执行Activity
                Intent intent = new Intent(getContext(), ModuleExecutionActivity.class);
                intent.putExtra(ModuleExecutionActivity.EXTRA_MODULE_ID, module.getId());
                intent.putExtra(ModuleExecutionActivity.EXTRA_MODULE_NAME, module.getName());
                intent.putExtra(ModuleExecutionActivity.EXTRA_MODULE_SCRIPT_PATH, module.getMainScriptPath());
                intent.putExtra(ModuleExecutionActivity.EXTRA_NEEDS_SHIZUKU, module.isNeedsShizuku());
                startActivity(intent);
            }
        };

        if (module.isNeedsShizuku()) {
            checkShizukuAndRun(executeAction, null);
        } else {
            executeAction.run();
        }
    }

    private void executeToggleModule(ModuleInfo module, boolean enable) {
        Runnable executeAction = () -> {
            moduleExecutor.executeToggleScript(module, new ModuleExecutor.ExecutionCallback() {
                @Override
                public void onOutput(String output) {
                    // ignore
                }

                @Override
                public void onError(String error) {
                    if (isAdded() && getContext() != null) {
                        showModuleErrorDialog("执行开关操作出错：" + error);
                        // 失败则恢复开关状态
                        moduleAdapter.updateToggleState(getContext(), module.getId(), !enable);
                    }
                    Log.e(TAG, "执行开关操作出错: " + error);
                }

                @Override
                public void onComplete(int exitCode, long executionTime) {
                    if (isAdded() && getContext() != null) {
                        if (exitCode != 0) {
                            showModuleErrorDialog("操作失败（exitCode=" + exitCode + "）");
                            // 失败则恢复开关状态
                            moduleAdapter.updateToggleState(getContext(), module.getId(), !enable);
                        } else {
                            // 成功，不需要做什么，UI开关状态已由于绑定更新而切换
                            Log.d(TAG, "模块开关执行成功: " + module.getName());
                            moduleAdapter.updateToggleState(getContext(), module.getId(), enable);
                        }
                    }
                }
            });
        };

        Runnable onNotAuthorized = () -> {
            if (isAdded() && getContext() != null) {
                moduleAdapter.updateToggleState(getContext(), module.getId(), !enable);
            }
        };

        if (module.isNeedsShizuku()) {
            checkShizukuAndRun(executeAction, onNotAuthorized);
        } else {
            executeAction.run();
        }
    }

    private void shareModule(ModuleInfo module) {
        // 显示进度对话框
        AlertDialog progressDialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("导出模块")
                .setMessage("正在导出模块，请稍候...")
                .setCancelable(false)
                .create();
        progressDialog.show();

        // 在后台线程导出
        new Thread(() -> {
            File exportedFile = moduleManager.exportModule(module.getId());

            requireActivity().runOnUiThread(() -> {
                progressDialog.dismiss();

                if (exportedFile != null && exportedFile.exists()) {
                    // 分享文件
                    Intent shareIntent = new Intent(Intent.ACTION_SEND);
                    shareIntent.setType("application/zip");
                    Uri fileUri = androidx.core.content.FileProvider.getUriForFile(
                            requireContext(),
                            requireContext().getPackageName() + ".provider",
                            exportedFile);
                    shareIntent.putExtra(Intent.EXTRA_STREAM, fileUri);
                    shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(shareIntent, "分享模块"));
                } else {
                    Toast.makeText(getContext(), "导出失败", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    /**
     * 显示模块执行错误弹窗
     */
    private void showModuleErrorDialog(String message) {
        if (!isAdded() || getContext() == null) return;
        android.view.View dialogView = android.view.LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_module_error, null);
        android.widget.TextView tvMessage = dialogView.findViewById(R.id.tv_module_error_message);
        tvMessage.setText(message);
        new MaterialAlertDialogBuilder(requireContext())
                .setView(dialogView)
                .setPositiveButton("确定", null)
                .show();
    }

    private void showDeleteConfirmDialog(ModuleInfo module) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("删除模块")
                .setMessage("确定要删除模块 \"" + module.getName() + "\" 吗？此操作无法撤销。")
                .setPositiveButton("删除", (dialog, which) -> {
                    boolean success = moduleManager.deleteModule(module.getId());
                    if (success) {
                        Toast.makeText(getContext(), "模块已删除", Toast.LENGTH_SHORT).show();
                        moduleAdapter.removeModule(module);
                        loadModules(); // 重新加载以更新空状态
                    } else {
                        Toast.makeText(getContext(), "删除失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
