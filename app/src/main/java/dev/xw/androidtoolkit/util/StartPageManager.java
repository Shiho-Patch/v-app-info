package dev.xw.androidtoolkit.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import dev.xw.androidtoolkit.R;

/**
 * 启动页管理器
 * 负责管理应用启动时默认展示的页面设置
 */
public class StartPageManager {
    private static final String TAG = "StartPageManager";
    private static final String PREFS_NAME = "start_page_prefs";
    private static final String KEY_START_PAGE = "start_page";

    // 默认启动页为"功能"页面
    public static final int START_PAGE_EXTRA_FEATURES = R.id.nav_extra_features;
    public static final int START_PAGE_BASE_INFO = R.id.nav_base_info;
    public static final int START_PAGE_MODULES = R.id.nav_modules;
    public static final int START_PAGE_SETTINGS = R.id.nav_app_setting;

    // 默认启动页ID
    private static final int DEFAULT_START_PAGE = START_PAGE_EXTRA_FEATURES;

    private static StartPageManager instance;
    private final Context context;
    private final SharedPreferences preferences;

    private StartPageManager(Context context) {
        this.context = context.getApplicationContext();
        this.preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * 获取单例实例
     */
    public static synchronized StartPageManager getInstance(Context context) {
        if (instance == null) {
            instance = new StartPageManager(context);
        }
        return instance;
    }

    /**
     * 验证页面ID是否有效
     */
    private boolean isValidPageId(int pageId) {
        return pageId == R.id.nav_base_info ||
                pageId == R.id.nav_extra_features ||
                pageId == R.id.nav_modules ||
                pageId == R.id.nav_app_setting;
    }

    /**
     * 获取当前设置的启动页ID
     */
    public int getStartPageId() {
        int startPageId = preferences.getInt(KEY_START_PAGE, DEFAULT_START_PAGE);

        // 验证ID是否有效，如果无效则返回默认值
        if (!isValidPageId(startPageId)) {
            Log.w(TAG, "无效的启动页ID: " + startPageId + ", 使用默认值");
            startPageId = DEFAULT_START_PAGE;
            // 更新为有效值
            setStartPageId(startPageId);
        }

        Log.d(TAG, "获取启动页ID: " + startPageId);
        return startPageId;
    }

    /**
     * 设置启动页ID
     */
    public void setStartPageId(int pageId) {
        // 验证ID是否有效
        if (!isValidPageId(pageId)) {
            Log.w(TAG, "尝试设置无效的启动页ID: " + pageId + ", 忽略");
            return;
        }

        preferences.edit()
                .putInt(KEY_START_PAGE, pageId)
                .apply();
        Log.d(TAG, "设置启动页ID: " + pageId);
    }

    /**
     * 获取启动页名称
     */
    public String getStartPageName(int pageId) {
        if (pageId == R.id.nav_base_info) {
            return "信息";
        } else if (pageId == R.id.nav_extra_features) {
            return "功能";
        } else if (pageId == R.id.nav_modules) {
            return "模块";
        } else if (pageId == R.id.nav_app_setting) {
            return "设置";
        } else {
            return "功能";
        }
    }

    /**
     * 获取当前启动页名称
     */
    public String getCurrentStartPageName() {
        int pageId = getStartPageId();
        return getStartPageName(pageId);
    }
}
