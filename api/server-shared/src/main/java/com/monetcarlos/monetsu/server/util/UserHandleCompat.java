// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.server.util;

public class UserHandleCompat {

    public static final int PER_USER_RANGE = 100000;

    public static int getUserId(int uid) {
        return uid / PER_USER_RANGE;
    }

    public static int getAppId(int uid) {
        return uid % PER_USER_RANGE;
    }
}
