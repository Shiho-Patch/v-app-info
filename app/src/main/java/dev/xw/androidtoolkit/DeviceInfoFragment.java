package dev.xw.androidtoolkit;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import dev.xw.androidtoolkit.util.ShizukuShellUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import rikka.shizuku.Shizuku;
import android.util.Log;

public class DeviceInfoFragment extends Fragment implements Shizuku.OnRequestPermissionResultListener {
    private List<Map.Entry<String, String>> allProps = new ArrayList<>();
    private List<Map.Entry<String, String>> filteredProps = new ArrayList<>();
    private DeviceInfoAdapter adapter;
    private long loadTimeMs = 0;
    private int currentFilter = R.id.filter_global;  // 修改默认选中项
    private RecyclerView recyclerView; // 添加RecyclerView成员变量

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 注册Shizuku权限监听器
        Shizuku.addRequestPermissionResultListener(this);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        // 取消注册Shizuku权限监听器
        Shizuku.removeRequestPermissionResultListener(this);
    }

    @Override
    public void onRequestPermissionResult(int requestCode, int grantResult) {
        // 当Shizuku权限状态改变时重新加载
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            loadAllProperties();
            filterProps("", getView() != null ? getView().findViewById(R.id.tv_stat) : null);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_device_info, container, false);
        
        // 隐藏底部导航栏
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).hideBottomNavigation();
        }

        // 设置工具栏
        MaterialToolbar toolbar = view.findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showBottomNavigation();
            }
            Navigation.findNavController(v).navigateUp();
        });

        // 设置菜单
        Menu menu = toolbar.getMenu();

        // 设置菜单点击事件
        toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_add) {
                showAddPropertyDialog();
                return true;
            } else if (id == R.id.filter_getprop || id == R.id.filter_system || 
                id == R.id.filter_global || id == R.id.filter_secure) {
                if (currentFilter != id) {
                    currentFilter = id;
                    item.setChecked(true);
                    loadAllProperties();
                    filterProps("", view.findViewById(R.id.tv_stat));
                    recyclerView.scrollToPosition(0); // 滚动到顶部
                }
                return true;
            }
            return false;
        });

        // 确保默认选中全局设置
        MenuItem globalItem = toolbar.getMenu().findItem(R.id.filter_global);
        if (globalItem != null) {
            globalItem.setChecked(true);
        }
        
        EditText etSearch = view.findViewById(R.id.et_search);
        FloatingActionButton btnReset = view.findViewById(R.id.btn_reset);
        TextView tvStat = view.findViewById(R.id.tv_stat);
        recyclerView = view.findViewById(R.id.rv_device_info); // 保存RecyclerView引用
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new DeviceInfoAdapter();
        recyclerView.setAdapter(adapter);

        // 加载所有系统属性
        loadAllProperties();
        filteredProps.addAll(allProps);
        adapter.setData(filteredProps);
        updateStat(tvStat);

        // 搜索监听
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                filterProps(s.toString(), tvStat);
                recyclerView.scrollToPosition(0); // 滚动到顶部
            }
        });
        // 重置按钮
        btnReset.setOnClickListener(v -> {
            etSearch.setText("");
            filterProps("", tvStat);
            recyclerView.scrollToPosition(0); // 滚动到顶部
        });
        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // 恢复底部导航栏
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showBottomNavigation();
        }
    }

    // 检查系统权限（系统属性页面已要求 Shizuku 可用，直接执行回调）
    private void checkSystemPermissions(Context context, Runnable onPermissionGranted) {
        onPermissionGranted.run();
    }

    /**
     * 显示新增属性对话框
     */
    private void showAddPropertyDialog() {
        Context context = getContext();
        if (context == null) return;

        // 先检查系统权限
        checkSystemPermissions(context, () -> {
            View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_add_prop, null);
            
            // 获取视图组件
            com.google.android.material.textfield.TextInputLayout tilPropType = dialogView.findViewById(R.id.til_prop_type);
            com.google.android.material.textfield.MaterialAutoCompleteTextView etPropType = dialogView.findViewById(R.id.et_prop_type);
            com.google.android.material.textfield.TextInputEditText etPropKey = dialogView.findViewById(R.id.et_prop_key);
            com.google.android.material.textfield.TextInputEditText etPropValue = dialogView.findViewById(R.id.et_prop_value);

            // 设置类型选择器
            String[] propertyTypes = new String[]{"系统属性", "系统设置", "全局设置", "安全设置"};
            android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                context,
                android.R.layout.simple_dropdown_item_1line,
                propertyTypes
            );
            etPropType.setAdapter(adapter);
            
            // 根据当前筛选设置默认选中的类型
            if (currentFilter == R.id.filter_getprop) {
                etPropType.setText(propertyTypes[0], false);
            } else if (currentFilter == R.id.filter_system) {
                etPropType.setText(propertyTypes[1], false);
            } else if (currentFilter == R.id.filter_global) {
                etPropType.setText(propertyTypes[2], false);
            } else if (currentFilter == R.id.filter_secure) {
                etPropType.setText(propertyTypes[3], false);
            }

            // 创建并显示对话框
            new MaterialAlertDialogBuilder(context)
                .setView(dialogView)
                .setPositiveButton("确定", (dialog, which) -> {
                    String selectedType = etPropType.getText().toString().trim();
                    String key = etPropKey.getText().toString().trim();
                    String value = etPropValue.getText().toString().trim();

                    // 验证输入
                    if (selectedType.isEmpty()) {
                        Toast.makeText(context, "请选择属性类型", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (key.isEmpty()) {
                        Toast.makeText(context, "属性键名不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (value.isEmpty()) {
                        Toast.makeText(context, "属性值不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    // 根据类型添加属性
                    addProperty(selectedType, key, value);
                })
                .setNegativeButton("取消", null)
                .show();
        });
    }

    /**
     * 添加属性
     */
    private void addProperty(String propertyType, String key, String value) {
        Context context = getContext();
        if (context == null) return;

        boolean success = false;
        int targetFilter = -1;

        // 确定属性类型
        if (propertyType.equals("系统属性")) {
            targetFilter = R.id.filter_getprop;
        } else if (propertyType.equals("系统设置")) {
            targetFilter = R.id.filter_system;
        } else if (propertyType.equals("全局设置")) {
            targetFilter = R.id.filter_global;
        } else if (propertyType.equals("安全设置")) {
            targetFilter = R.id.filter_secure;
        }

        try {
            if (ShizukuShellUtils.isShizukuAvailable()) {
                if (targetFilter == R.id.filter_getprop) {
                    success = ShizukuShellUtils.executeShellCommand(context, "setprop", key, value);
                } else {
                    String settingsType;
                    if (targetFilter == R.id.filter_system) {
                        settingsType = "system";
                    } else if (targetFilter == R.id.filter_global) {
                        settingsType = "global";
                    } else {
                        settingsType = "secure";
                    }
                    success = ShizukuShellUtils.executeShellCommand(context, "settings", "put", settingsType, key, value);
                }
            } else {
                Toast.makeText(context, "Shizuku不可用，无法添加属性", Toast.LENGTH_SHORT).show();
                return;
            }

            if (success) {
                Toast.makeText(context, "添加成功", Toast.LENGTH_SHORT).show();
                
                // 刷新属性列表
                loadAllProperties();
                
                // 重新应用过滤器以更新显示的列表
                EditText etSearch = getView() != null ? getView().findViewById(R.id.et_search) : null;
                String currentSearchFilter = etSearch != null ? etSearch.getText().toString() : "";
                TextView tvStat = getView() != null ? getView().findViewById(R.id.tv_stat) : null;
                filterProps(currentSearchFilter, tvStat);
            } else {
                Toast.makeText(context, "添加失败，可能没有足够的权限", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(context, "添加失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void loadAllProperties() {
        allProps.clear();
        long start = System.currentTimeMillis();
        boolean loaded = false;
        boolean isShizukuAvailable = ShizukuShellUtils.isShizukuAvailable();

        if (isShizukuAvailable) {
            
            try {
                String[] command;
                if (currentFilter == R.id.filter_getprop) {
                    // 使用Shizuku执行getprop命令
                    command = new String[]{"getprop"};
                } else {
                    // 对于settings，使用Shizuku执行settings list命令
                    String settingsType;
                    if (currentFilter == R.id.filter_system) {
                        settingsType = "system";
                    } else if (currentFilter == R.id.filter_global) {
                        settingsType = "global";
                    } else {
                        settingsType = "secure";
                    }
                    command = new String[]{"settings", "list", settingsType};
                }

                ShizukuShellUtils.CommandResult result = ShizukuShellUtils.executeShellCommandWithOutput(getContext(), command);
                
                if (result.isSuccess() && result.getOutput() != null) {
                    String[] lines = result.getOutput().split("\n");
                    for (String line : lines) {
                        if (currentFilter == R.id.filter_getprop) {
                            int split = line.indexOf("]: [");
                            if (split > 0) {
                                String key = line.substring(1, split);
                                String value = line.substring(split + 4, line.length() - 1);
                                allProps.add(new HashMap.SimpleEntry<>(key, value));
                            }
                        } else {
                            // settings list 命令的输出格式为 key=value
                            int split = line.indexOf("=");
                            if (split > 0) {
                                String key = line.substring(0, split);
                                String value = line.substring(split + 1);
                                allProps.add(new HashMap.SimpleEntry<>(key, value));
                            }
                        }
                    }
                    loaded = true;
                }
            } catch (Exception e) {
                e.printStackTrace();
                Toast.makeText(getContext(), "加载失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }

        // 排序
        Collections.sort(allProps, Comparator.comparing(Map.Entry::getKey));
        loadTimeMs = System.currentTimeMillis() - start;
    }

    private void filterProps(String keyword, TextView tvStat) {
        filteredProps.clear();
        if (keyword == null || keyword.trim().isEmpty()) {
            filteredProps.addAll(allProps);
        } else {
            String kw = keyword.trim().toLowerCase();
            for (Map.Entry<String, String> entry : allProps) {
                if (entry.getKey().toLowerCase().contains(kw) || entry.getValue().toLowerCase().contains(kw)) {
                    filteredProps.add(entry);
                }
            }
        }
        adapter.setData(filteredProps);
        updateStat(tvStat);
    }

    private void updateStat(TextView tvStat) {
        double seconds = loadTimeMs / 1000.0;
        String source;
        if (currentFilter == R.id.filter_system) {
            source = "系统设置";
        } else if (currentFilter == R.id.filter_global) {
            source = "全局设置";
        } else if (currentFilter == R.id.filter_secure) {
            source = "安全设置";
        } else {
            source = "系统属性";
        }
        tvStat.setText(source + "共" + filteredProps.size() + "个，用时" + String.format("%.2f", seconds) + "秒");
    }

    // RecyclerView Adapter
    private class DeviceInfoAdapter extends RecyclerView.Adapter<DeviceInfoAdapter.VH> {
        private List<Map.Entry<String, String>> data = new ArrayList<>();
        private boolean canEdit = true;  // 修改为默认可编辑
        
        public void setCanEdit(boolean canEdit) {
            this.canEdit = canEdit;
            notifyDataSetChanged();
        }
        
        private void showEditDialog(Context context, String key, String currentValue) {
            // 先检查系统权限
            checkSystemPermissions(context, () -> {
                View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_edit_prop, null);
                TextInputEditText etValue = dialogView.findViewById(R.id.et_prop_value);
                etValue.setText(currentValue);

                MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
                    .setView(dialogView)
                    .setNeutralButton("删除", null)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认", null);
                
                androidx.appcompat.app.AlertDialog editDialog = builder.create();
                
                // 在对话框显示后，设置按钮的点击监听器
                editDialog.setOnShowListener(d -> {
                    // 设置确认按钮的点击事件
                    editDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String newValue = etValue.getText().toString().trim();
                    if (newValue.isEmpty()) {
                        Toast.makeText(context, "属性值不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    
                    boolean success = false;
                    if (ShizukuShellUtils.isShizukuAvailable()) {
                        if (currentFilter == R.id.filter_getprop) {
                            success = ShizukuShellUtils.executeShellCommand(context, "setprop", key, newValue);
                        } else {
                            String settingsType;
                            if (currentFilter == R.id.filter_system) {
                                settingsType = "system";
                            } else if (currentFilter == R.id.filter_global) {
                                settingsType = "global";
                            } else {
                                settingsType = "secure";
                            }
                            success = ShizukuShellUtils.executeShellCommand(context, "settings", "put", settingsType, key, newValue);
                        }
                    } else {
                        Toast.makeText(context, "Shizuku不可用，无法修改属性", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    if (success) {
                        Toast.makeText(context, "修改成功", Toast.LENGTH_SHORT).show();
                        // 刷新属性列表
                        loadAllProperties();
                        // 重新应用过滤器以更新显示的列表
                        EditText etSearch = getView() != null ? getView().findViewById(R.id.et_search) : null;
                        String currentFilter = etSearch != null ? etSearch.getText().toString() : "";
                        TextView tvStat = getView() != null ? getView().findViewById(R.id.tv_stat) : null;
                        filterProps(currentFilter, tvStat);
                        editDialog.dismiss();
                    } else {
                        Toast.makeText(context, "修改失败，可能没有足够的权限", Toast.LENGTH_SHORT).show();
                    }
                    });
                    
                    // 设置删除按钮的点击事件
                    editDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                        // 二次确认删除
                        new MaterialAlertDialogBuilder(context)
                            .setTitle("确认删除")
                            .setMessage("确定要删除属性 \"" + key + "\" 吗？")
                            .setPositiveButton("删除", (confirmDialog, which) -> {
                            boolean success = false;
                            if (ShizukuShellUtils.isShizukuAvailable()) {
                                if (currentFilter == R.id.filter_getprop) {
                                    success = ShizukuShellUtils.executeShellCommand(context, "setprop", key, "");
                                } else {
                                    String settingsType;
                                    if (currentFilter == R.id.filter_system) {
                                        settingsType = "system";
                                    } else if (currentFilter == R.id.filter_global) {
                                        settingsType = "global";
                                    } else {
                                        settingsType = "secure";
                                    }
                                    success = ShizukuShellUtils.executeShellCommand(context, "settings", "delete", settingsType, key);
                                }
                            } else {
                                Toast.makeText(context, "Shizuku不可用，无法删除属性", Toast.LENGTH_SHORT).show();
                                editDialog.dismiss();
                                return;
                            }
                            
                            if (success) {
                                Toast.makeText(context, "删除成功", Toast.LENGTH_SHORT).show();
                                // 刷新属性列表
                                loadAllProperties();
                                // 重新应用过滤器以更新显示的列表
                                EditText etSearch = getView() != null ? getView().findViewById(R.id.et_search) : null;
                                String currentFilter = etSearch != null ? etSearch.getText().toString() : "";
                                TextView tvStat = getView() != null ? getView().findViewById(R.id.tv_stat) : null;
                                filterProps(currentFilter, tvStat);
                                editDialog.dismiss();
                            } else {
                                Toast.makeText(context, "删除失败，可能没有足够的权限", Toast.LENGTH_SHORT).show();
                            }
                        })
                            .setNegativeButton("取消", null)
                            .show();
                    });
                });
                
                editDialog.show();
            });
        }
        
        public void setData(List<Map.Entry<String, String>> d) {
            data = d;
            notifyDataSetChanged();
        }
        
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_all_info, parent, false);
            return new VH(v);
        }
        
        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            Map.Entry<String, String> entry = data.get(position);
            holder.tvKey.setText(entry.getKey());
            holder.tvValue.setText(entry.getValue());
            
            // 设置复制按钮点击事件
            holder.btnCopy.setOnClickListener(v -> {
                String text = entry.getKey() + ": " + entry.getValue();
                android.content.ClipboardManager clipboard = (android.content.ClipboardManager) 
                    v.getContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                android.content.ClipData clip = android.content.ClipData.newPlainText("属性", text);
                clipboard.setPrimaryClip(clip);
                Toast.makeText(v.getContext(), "已复制: " + text, Toast.LENGTH_SHORT).show();
            });

            // 设置编辑按钮状态和点击事件
            holder.btnEdit.setEnabled(true);  // 始终启用编辑按钮
            holder.btnEdit.setAlpha(1.0f);    // 始终显示完全不透明
            holder.btnEdit.setOnClickListener(v -> {
                showEditDialog(v.getContext(), entry.getKey(), entry.getValue());
            });
        }
        
        @Override
        public int getItemCount() {
            return data.size();
        }
        
        class VH extends RecyclerView.ViewHolder {
            TextView tvKey, tvValue;
            com.google.android.material.button.MaterialButton btnCopy, btnEdit;
            
            VH(View v) {
                super(v);
                tvKey = v.findViewById(R.id.tv_key);
                tvValue = v.findViewById(R.id.tv_value);
                btnCopy = v.findViewById(R.id.btn_copy);
                btnEdit = v.findViewById(R.id.btn_edit);
            }
        }
    }
} 