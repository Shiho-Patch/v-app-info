package dev.xw.androidtoolkit.adapter;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.xw.androidtoolkit.R;
import dev.xw.androidtoolkit.model.ModuleInfo;

/**
 * 模块列表适配器
 * 支持 Shell 脚本型（运行按钮）和开关型（MaterialSwitch）两种模块
 */
public class ModuleAdapter extends RecyclerView.Adapter<ModuleAdapter.ModuleViewHolder> {

    private static final String PREFS_TOGGLE_STATE = "module_toggle_state";

    private List<ModuleInfo> modules = new ArrayList<>();
    private OnModuleActionListener actionListener;

    /**
     * 模块操作监听器
     */
    public interface OnModuleActionListener {
        void onPlayClick(ModuleInfo module);

        void onShareClick(ModuleInfo module);

        void onDeleteClick(ModuleInfo module);

        /**
         * 开关型模块状态切换
         *
         * @param module  对应模块
         * @param enabled true = 开，false = 关
         */
        void onToggleChange(ModuleInfo module, boolean enabled);
    }

    public void setOnModuleActionListener(OnModuleActionListener listener) {
        this.actionListener = listener;
    }

    public void setModules(List<ModuleInfo> modules) {
        this.modules = modules != null ? new ArrayList<>(modules) : new ArrayList<>();
        sortModules();
        notifyDataSetChanged();
    }

    private void sortModules() {
        Collections.sort(this.modules, (m1, m2) -> {
            if (m1.isCanDelete() == m2.isCanDelete())
                return 0;
            return m1.isCanDelete() ? 1 : -1;
        });
    }

    public void addModule(ModuleInfo module) {
        modules.add(module);
        sortModules();
        notifyDataSetChanged();
    }

    public void removeModule(int position) {
        if (position >= 0 && position < modules.size()) {
            modules.remove(position);
            notifyItemRemoved(position);
        }
    }

    public void removeModule(ModuleInfo module) {
        int position = modules.indexOf(module);
        if (position >= 0) {
            removeModule(position);
        }
    }

    /**
     * 从外部更新指定模块的开关状态并刷新对应 item
     * 同时同步写入 SharedPreferences，保持与 bind() 读取一致
     *
     * @param moduleId 模块 ID
     * @param state    true=开，false=关
     */
    public void updateToggleState(Context context, String moduleId, boolean state) {
        for (int i = 0; i < modules.size(); i++) {
            if (moduleId.equals(modules.get(i).getId())) {
                context.getSharedPreferences(PREFS_TOGGLE_STATE, Context.MODE_PRIVATE)
                        .edit().putBoolean(moduleId, state).apply();
                notifyItemChanged(i);
                break;
            }
        }
    }

    @NonNull
    @Override
    public ModuleViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_module, parent, false);
        return new ModuleViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ModuleViewHolder holder, int position) {
        ModuleInfo module = modules.get(position);
        holder.bind(module);
    }

    @Override
    public int getItemCount() {
        return modules.size();
    }

    class ModuleViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvModuleName;
        private final TextView tvModuleAuthor;
        private final TextView tvModuleDescription;
        private final TextView tvModuleScopeChip;
        private final TextView tvModuleVersion;

        private final MaterialButton btnShare;
        private final MaterialButton btnDelete;
        private final MaterialButton btnPlay;
        private final MaterialSwitch switchToggle;

        public ModuleViewHolder(@NonNull View itemView) {
            super(itemView);
            tvModuleName = itemView.findViewById(R.id.tv_module_name);
            tvModuleAuthor = itemView.findViewById(R.id.tv_module_author);
            tvModuleDescription = itemView.findViewById(R.id.tv_module_description);
            tvModuleScopeChip = itemView.findViewById(R.id.tv_module_scope_chip);
            tvModuleVersion = itemView.findViewById(R.id.tv_module_version);

            btnShare = itemView.findViewById(R.id.btn_share);
            btnDelete = itemView.findViewById(R.id.btn_delete);
            btnPlay = itemView.findViewById(R.id.btn_play);
            switchToggle = itemView.findViewById(R.id.switch_toggle);
        }

        public void bind(ModuleInfo module) {
            tvModuleName.setText(module.getName());
            tvModuleAuthor.setText("作者: " + module.getAuthor());
            tvModuleDescription.setText(module.getDescription());
            tvModuleScopeChip.setText(module.getScope());
            tvModuleVersion.setText("v" + module.getVersion());

            if (module.isToggleType()) {
                // 开关型模块
                btnPlay.setVisibility(View.GONE);
                switchToggle.setVisibility(View.VISIBLE);

                // 读取持久化的开关状态，避免触发监听
                switchToggle.setOnCheckedChangeListener(null);
                Context ctx = itemView.getContext();
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_TOGGLE_STATE, Context.MODE_PRIVATE);
                boolean saved = prefs.getBoolean(module.getId(), false);
                switchToggle.setChecked(saved);

                switchToggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    // 持久化状态
                    ctx.getSharedPreferences(PREFS_TOGGLE_STATE, Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(module.getId(), isChecked)
                            .apply();
                    if (actionListener != null) {
                        actionListener.onToggleChange(module, isChecked);
                    }
                });

                // 优化：点击卡片切换状态
                itemView.setOnClickListener(v -> switchToggle.toggle());
            } else {
                // Shell 脚本型模块
                btnPlay.setVisibility(View.VISIBLE);
                switchToggle.setVisibility(View.GONE);
                switchToggle.setOnCheckedChangeListener(null);

                View.OnClickListener playClick = v -> {
                    if (actionListener != null) {
                        actionListener.onPlayClick(module);
                    }
                };
                btnPlay.setOnClickListener(playClick);
                // 优化：点击卡片即运行
                itemView.setOnClickListener(playClick);
            }

            btnShare.setOnClickListener(v -> {
                if (actionListener != null) {
                    actionListener.onShareClick(module);
                }
            });

            btnDelete.setOnClickListener(v -> {
                if (actionListener != null) {
                    actionListener.onDeleteClick(module);
                }
            });
        }
    }
}
