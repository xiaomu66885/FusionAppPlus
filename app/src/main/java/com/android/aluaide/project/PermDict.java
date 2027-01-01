package com.android.aluaide.project;

import java.util.ArrayList;
import java.util.List;

/** Built-in common permission dictionary used by the manifest editor. */
public final class PermDict {

    public static final class Entry {
        public final String shortName;
        public final String fullName;
        public final String label;
        public final String description;

        Entry(String shortName, String label, String description) {
            this.shortName = shortName;
            this.fullName = "android.permission." + shortName;
            this.label = label;
            this.description = description == null ? "" : description;
        }
    }

    private static final String[][] COMMON = {
            {"CAMERA", "拍照", "使用相机拍摄照片和视频"},
            {"RECORD_AUDIO", "录音", "使用麦克风录制音频"},
            {"READ_CONTACTS", "读取联系人", "读取手机通讯录"},
            {"WRITE_CONTACTS", "修改联系人", "修改手机通讯录"},
            {"GET_ACCOUNTS", "查找设备上的账号", "获取设备上的账户列表"},
            {"READ_CALENDAR", "读取日历", "读取日历活动和详情"},
            {"WRITE_CALENDAR", "写入日历", "添加或修改日历活动"},
            {"ACCESS_FINE_LOCATION", "精确位置", "通过 GPS 获取精确位置"},
            {"ACCESS_COARSE_LOCATION", "大致位置", "通过网络获取大致位置"},
            {"ACCESS_BACKGROUND_LOCATION", "后台位置", "应用在后台时获取位置"},
            {"READ_SMS", "读取短信", "读取短信内容"},
            {"SEND_SMS", "发送短信", "发送短信"},
            {"RECEIVE_SMS", "接收短信", "接收短信"},
            {"RECEIVE_MMS", "接收彩信", ""},
            {"READ_PHONE_STATE", "读取手机状态", "获取设备信息和通话状态"},
            {"READ_PHONE_NUMBERS", "读取电话号码", ""},
            {"CALL_PHONE", "拨打电话", "直接拨打电话"},
            {"ANSWER_PHONE_CALLS", "接听电话", ""},
            {"READ_CALL_LOG", "读取通话记录", "读取通话记录"},
            {"WRITE_CALL_LOG", "写入通话记录", "修改通话记录"},
            {"ADD_VOICEMAIL", "添加语音信箱", ""},
            {"USE_SIP", "使用 SIP 服务", ""},
            {"READ_EXTERNAL_STORAGE", "读取外部存储", "读取共享存储中的文件"},
            {"WRITE_EXTERNAL_STORAGE", "写入外部存储", "修改共享存储中的文件"},
            {"MANAGE_EXTERNAL_STORAGE", "管理所有文件", "Android 11+ 所有文件访问权限"},
            {"READ_MEDIA_IMAGES", "读取图片", "读取共享存储中的图片"},
            {"READ_MEDIA_VIDEO", "读取视频", "读取共享存储中的视频"},
            {"READ_MEDIA_AUDIO", "读取音频", "读取共享存储中的音频"},
            {"ACCESS_MEDIA_LOCATION", "访问媒体位置信息", ""},
            {"INTERNET", "访问网络", "拥有完全的网络访问权限"},
            {"ACCESS_NETWORK_STATE", "查看网络连接", "查看当前网络状态"},
            {"ACCESS_WIFI_STATE", "查看WLAN连接", "查看 WLAN 连接状态"},
            {"CHANGE_WIFI_STATE", "更改WLAN连接状态", "连接或断开 WLAN"},
            {"CHANGE_NETWORK_STATE", "更改网络连接状态", ""},
            {"REQUEST_INSTALL_PACKAGES", "请求安装应用", "允许应用请求安装文件包"},
            {"INSTALL_PACKAGES", "安装应用（系统）", ""},
            {"DELETE_PACKAGES", "卸载应用（系统）", ""},
            {"REQUEST_DELETE_PACKAGES", "请求删除应用", ""},
            {"POST_NOTIFICATIONS", "发送通知", "显示系统通知"},
            {"VIBRATE", "控制振动", ""},
            {"WAKE_LOCK", "防止手机休眠", ""},
            {"FOREGROUND_SERVICE", "前台服务", "允许应用运行前台服务"},
            {"FOREGROUND_SERVICE_MEDIA_PLAYBACK", "前台服务（媒体播放）", ""},
            {"RECEIVE_BOOT_COMPLETED", "开机启动", "应用在开机后自动启动"},
            {"SYSTEM_ALERT_WINDOW", "显示在其他应用上层", "允许悬浮窗显示"},
            {"WRITE_SETTINGS", "修改系统设置", "修改部分系统设置"},
            {"MODIFY_AUDIO_SETTINGS", "修改音频设置", ""},
            {"BLUETOOTH", "使用蓝牙", ""},
            {"BLUETOOTH_ADMIN", "蓝牙管理", ""},
            {"BLUETOOTH_CONNECT", "连接蓝牙设备", "Android 12+"},
            {"BLUETOOTH_SCAN", "扫描蓝牙设备", "Android 12+"},
            {"BLUETOOTH_ADVERTISE", "广播蓝牙设备", "Android 12+"},
            {"NFC", "使用 NFC", ""},
            {"ACTIVITY_RECOGNITION", "身体活动识别", ""},
            {"BODY_SENSORS", "身体传感器", ""},
            {"USE_BIOMETRIC", "使用生物识别", ""},
            {"USE_FINGERPRINT", "使用指纹（旧版）", ""},
            {"REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "忽略电池优化", ""},
            {"SCHEDULE_EXACT_ALARM", "精确闹钟", ""},
            {"USE_EXACT_ALARM", "使用精确闹钟", "Android 13+"},
            {"GET_TASKS", "查看最近运行的应用", ""},
            {"REORDER_TASKS", "重新排序任务", ""},
            {"KILL_BACKGROUND_PROCESSES", "结束后台进程", ""},
            {"EXPAND_STATUS_BAR", "展开/收起状态栏", ""},
            {"DISABLE_KEYGUARD", "禁用锁屏", ""},
            {"FLASHLIGHT", "使用闪光灯", ""},
            {"RECEIVE_USER_PRESENT", "解锁后接收广播", ""},
            {"READ_SYNC_SETTINGS", "读取同步设置", ""},
            {"WRITE_SYNC_SETTINGS", "修改同步设置", ""},
            {"READ_SYNC_STATS", "读取同步统计", ""},
            {"AUTHENTICATE_ACCOUNTS", "使用账户认证", ""},
            {"MANAGE_ACCOUNTS", "管理账户", ""},
            {"USE_CREDENTIALS", "使用凭据", ""},
            {"READ_PROFILE", "读取个人资料", ""},
            {"WRITE_PROFILE", "修改个人资料", ""},
            {"QUERY_ALL_PACKAGES", "查询所有已安装应用", "Android 11+"},
            {"ACCESS_NOTIFICATION_POLICY", "查看/修改通知策略", ""},
    };

    private PermDict() {
    }

    public static List<Entry> common() {
        List<Entry> list = new ArrayList<>();
        for (String[] item : COMMON) {
            list.add(new Entry(item[0], item[1], item.length > 2 ? item[2] : ""));
        }
        return list;
    }

    /** Human readable label for a full permission name, or the short name when unknown. */
    public static String labelOf(String fullName) {
        if (fullName == null) {
            return "";
        }
        String shortName = fullName.startsWith("android.permission.")
                ? fullName.substring("android.permission.".length()) : fullName;
        for (String[] item : COMMON) {
            if (item[0].equals(shortName)) {
                return item[1];
            }
        }
        return shortName;
    }
}
