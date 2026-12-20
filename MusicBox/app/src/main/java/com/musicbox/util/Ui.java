package com.musicbox.util;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.lang.reflect.Method;

public final class Ui {

    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Ui() {
    }

    public static void toast(Context context, String message) {
        try {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {
        }
    }

    public static void toastLong(Context context, String message) {
        try {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        } catch (Exception ignored) {
        }
    }

    public static String time(long ms) {
        if (ms <= 0) return "00:00";
        long total = ms / 1000;
        long min = total / 60;
        long sec = total % 60;
        return two(min) + ":" + two(sec);
    }

    private static String two(long value) {
        return value < 10 ? "0" + value : String.valueOf(value);
    }

    public static int dp(Context context, int value) {
        float density = context.getResources().getDisplayMetrics().density;
        return (int) (value * density + 0.5f);
    }

    public static boolean hasStorage(Context context) {
        try {
            int result = context.checkPermission(
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    android.os.Process.myPid(),
                    android.os.Process.myUid());
            return result == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Android 6+ 需要运行时申请；2.x～5.x 安装时就已授权。
     */
    public static boolean ensureStorage(Activity activity) {
        if (hasStorage(activity)) return true;
        requestStorage(activity);
        toast(activity, "需要存储权限才能下载，请允许后重试");
        return false;
    }

    private static void requestStorage(Activity activity) {
        try {
            Method method = Activity.class.getMethod("requestPermissions",
                    String[].class, int.class);
            method.invoke(activity,
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    Integer.valueOf(1001));
        } catch (Throwable ignored) {
        }
    }
}
