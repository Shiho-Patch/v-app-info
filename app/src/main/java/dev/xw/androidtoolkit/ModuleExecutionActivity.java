package dev.xw.androidtoolkit;

import android.graphics.Color;
import com.google.android.material.color.MaterialColors;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.File;

import dev.xw.androidtoolkit.model.ModuleInfo;
import dev.xw.androidtoolkit.util.ModuleExecutor;

/**
 * 模块执行Activity
 * 全屏显示模块执行的实时输出
 */
public class ModuleExecutionActivity extends AppCompatActivity {

    public static final String EXTRA_MODULE_ID = "module_id";
    public static final String EXTRA_MODULE_NAME = "module_name";
    public static final String EXTRA_MODULE_SCRIPT_PATH = "module_script_path";
    public static final String EXTRA_NEEDS_SHIZUKU = "module_needs_shizuku";

    private TextView tvOutput;
    private ScrollView scrollView;
    private MaterialToolbar toolbar;

    private ModuleExecutor moduleExecutor;
    private boolean isExecuting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 应用预定义主题，与 MainActivity 保持一致
        dev.xw.androidtoolkit.util.ThemeManager.getInstance(this).applyTheme(this);
        setContentView(R.layout.activity_module_execution);

        initViews();
        executeModule();
    }

    private void initViews() {
        toolbar = findViewById(R.id.toolbar);
        tvOutput = findViewById(R.id.tv_output);
        scrollView = findViewById(R.id.scroll_view);

        // 设置返回按钮
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void executeModule() {
        String scriptPath = getIntent().getStringExtra(EXTRA_MODULE_SCRIPT_PATH);
        boolean needsShizuku = getIntent().getBooleanExtra(EXTRA_NEEDS_SHIZUKU, true);
        if (scriptPath == null) {
            appendOutput("错误: 模块路径无效\n");
            return;
        }

        moduleExecutor = new ModuleExecutor(this);
        isExecuting = true;

        // 清空初始文本并显示开始执行
        tvOutput.setText("");

        // 提取脚本根目录名称
        String scriptDir = new File(scriptPath).getParentFile().getName();

        moduleExecutor.executeScriptFile(scriptPath, needsShizuku, new ModuleExecutor.ExecutionCallback() {
            @Override
            public void onOutput(String output) {
                appendOutput(output);
            }

            @Override
            public void onError(String error) {
                appendError(error);
            }

            @Override
            public void onComplete(int exitCode, long executionTime) {
                isExecuting = false;
            }
        });
    }

    private void appendOutput(String text) {
        if (tvOutput != null) {
            tvOutput.append(text);
            scrollToBottom();
        }
    }

    private void appendError(String error) {
        if (tvOutput != null) {
            int errorColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorError, Color.RED);
            SpannableString ss = new SpannableString(error);
            ss.setSpan(new ForegroundColorSpan(errorColor), 0, ss.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvOutput.append(ss);
            scrollToBottom();
        }
    }

    private void scrollToBottom() {
        if (scrollView != null) {
            scrollView.post(() -> scrollView.fullScroll(ScrollView.FOCUS_DOWN));
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 清理资源
        if (moduleExecutor != null) {
            // ModuleExecutor的清理逻辑（如果有的话）
        }
    }
}
