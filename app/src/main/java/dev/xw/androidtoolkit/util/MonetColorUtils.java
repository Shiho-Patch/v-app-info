package dev.xw.androidtoolkit.util;

import android.graphics.Color;
import android.os.Build;
import android.util.Log;

/**
 * 简化版颜色工具类
 * 保留必要的工具方法，增加莫奈取色功能
 */
public class MonetColorUtils {

    private static final String TAG = "MonetColorUtils";

    /**
     * 检查是否支持Material You (Android 12+)
     */
    public static boolean isMonetAvailable() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    /**
     * 将颜色转换为十六进制字符串
     */
    public static String colorToHex(int color) {
        return String.format("#%08X", color);
    }

    /**
     * 判断颜色是否为浅色
     */
    public static boolean isColorLight(int color) {
        // 使用更精确的计算方法，考虑人眼对不同颜色的敏感度
        double luminance = 0.2126 * Color.red(color) / 255.0 +
                0.7152 * Color.green(color) / 255.0 +
                0.0722 * Color.blue(color) / 255.0;
        return luminance > 0.5;
    }

    /**
     * 调整颜色亮度
     * 
     * @param color  原始颜色
     * @param factor 调整因子，大于1增亮，小于1降低亮度
     * @return 调整后的颜色
     */
    public static int adjustBrightness(int color, float factor) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = Math.max(0f, Math.min(hsv[2] * factor, 1f));
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    /**
     * 获取深色模式下的对应颜色
     * 
     * @param lightModeColor 浅色模式颜色
     * @return 深色模式颜色
     */
    public static int getDarkModeColor(int lightModeColor) {
        float[] hsv = new float[3];
        Color.colorToHSV(lightModeColor, hsv);

        // 降低饱和度，增加亮度
        hsv[1] = Math.max(0f, hsv[1] * 0.65f);
        hsv[2] = Math.min(1f, hsv[2] * 1.35f);

        return Color.HSVToColor(Color.alpha(lightModeColor), hsv);
    }

    /**
     * 从16进制字符串解析颜色
     */
    public static int parseColor(String colorString) {
        try {
            return Color.parseColor(colorString);
        } catch (IllegalArgumentException e) {
            return Color.BLACK; // 默认返回黑色
        }
    }

    /**
     * 提取当前主题的所有 Material 3 颜色属性
     */
    public static java.util.Map<String, Integer> extractThemeColors(android.content.Context context) {
        java.util.Map<String, Integer> colorMap = new java.util.LinkedHashMap<>();
        int[] attrs = {
                com.google.android.material.R.attr.colorPrimary,
                com.google.android.material.R.attr.colorOnPrimary,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.attr.colorSecondary,
                com.google.android.material.R.attr.colorOnSecondary,
                com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
                com.google.android.material.R.attr.colorTertiary,
                com.google.android.material.R.attr.colorOnTertiary,
                com.google.android.material.R.attr.colorTertiaryContainer,
                com.google.android.material.R.attr.colorOnTertiaryContainer,
                com.google.android.material.R.attr.colorError,
                com.google.android.material.R.attr.colorOnError,
                com.google.android.material.R.attr.colorErrorContainer,
                com.google.android.material.R.attr.colorOnErrorContainer,
                com.google.android.material.R.attr.colorOutline,
                com.google.android.material.R.attr.colorOutlineVariant,
                com.google.android.material.R.attr.colorSurface,
                com.google.android.material.R.attr.colorOnSurface,
                com.google.android.material.R.attr.colorSurfaceVariant,
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                com.google.android.material.R.attr.colorSurfaceInverse,
                com.google.android.material.R.attr.colorOnSurfaceInverse,
                com.google.android.material.R.attr.colorPrimaryInverse,
                com.google.android.material.R.attr.colorSurfaceContainerLowest,
                com.google.android.material.R.attr.colorSurfaceContainerLow,
                com.google.android.material.R.attr.colorSurfaceContainer,
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                com.google.android.material.R.attr.colorSurfaceContainerHighest
        };

        String[] names = {
                "colorPrimary", "colorOnPrimary", "colorPrimaryContainer", "colorOnPrimaryContainer",
                "colorSecondary", "colorOnSecondary", "colorSecondaryContainer", "colorOnSecondaryContainer",
                "colorTertiary", "colorOnTertiary", "colorTertiaryContainer", "colorOnTertiaryContainer",
                "colorError", "colorOnError", "colorErrorContainer", "colorOnErrorContainer",
                "colorOutline", "colorOutlineVariant",
                "colorSurface", "colorOnSurface", "colorSurfaceVariant", "colorOnSurfaceVariant",
                "colorSurfaceInverse", "colorOnSurfaceInverse", "colorPrimaryInverse",
                "colorSurfaceContainerLowest", "colorSurfaceContainerLow", "colorSurfaceContainer",
                "colorSurfaceContainerHigh", "colorSurfaceContainerHighest"
        };

        android.util.TypedValue typedValue = new android.util.TypedValue();
        android.content.res.Resources.Theme theme = context.getTheme();

        for (int i = 0; i < attrs.length; i++) {
            if (theme.resolveAttribute(attrs[i], typedValue, true)) {
                colorMap.put(names[i], typedValue.data);
            }
        }

        return colorMap;
    }

    /**
     * 将颜色 Map 格式化为 XML 字符串
     */
    public static String formatColorsToXml(java.util.Map<String, Integer> colorMap) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!-- Material 3 Color Palette -->\n");
        sb.append("<resources>\n");
        for (java.util.Map.Entry<String, Integer> entry : colorMap.entrySet()) {
            sb.append("    <color name=\"").append(entry.getKey()).append("\">")
                    .append(colorToHex(entry.getValue())).append("</color>\n");
        }
        sb.append("</resources>");
        return sb.toString();
    }
}
