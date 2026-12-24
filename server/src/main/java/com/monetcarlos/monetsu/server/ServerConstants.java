// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.server;

public class ServerConstants {

    public static final int MANAGER_APP_NOT_FOUND = 50;

    public static final String PERMISSION = "moe.shizuku.manager.permission.API_V23";
    public static final String MANAGER_APPLICATION_ID = "com.monetcarlos.monetsu";
    public static final String REQUEST_PERMISSION_ACTION = MANAGER_APPLICATION_ID + ".intent.action.REQUEST_PERMISSION";

    public static final int BINDER_TRANSACTION_getApplications = 10001;
    public static final int BINDER_TRANSACTION_RUNTIME_LOG = 10002;
    public static final int BINDER_TRANSACTION_CLEAR_RUNTIME_LOG = 10003;
    public static final int BINDER_TRANSACTION_ROOT_DROPPED = 10004;
    public static final int BINDER_TRANSACTION_GET_INSTALLED_APPLICATIONS = 10005;
    public static final int BINDER_TRANSACTION_START_SCENE_ADB = 10006;
    public static final int BINDER_TRANSACTION_ADB_APP_STATUS = 10007;
    public static final int BINDER_TRANSACTION_START_ADB_APP = 10008;
    public static final int BINDER_TRANSACTION_STOP_ADB_APP = 10009;
    public static final int BINDER_TRANSACTION_AUTHORIZATION_DIAGNOSTICS = 10010;
    public static final int BINDER_TRANSACTION_FREEZE_APPS = 10011;
    public static final int BINDER_TRANSACTION_SET_APP_FROZEN = 10012;
    public static final int BINDER_TRANSACTION_SET_WATCHDOG = 10013;
    public static final int BINDER_TRANSACTION_ALLOWLIST_ONLY = 10014;
    public static final int BINDER_TRANSACTION_RECONNECT_AUTHORIZED_APP = 10015;
    public static final int BINDER_TRANSACTION_ACCESSIBILITY_TARGET_POLICY = 10016;
    public static final int FLAG_SESSION_ALLOWED = 1 << 16;
}
