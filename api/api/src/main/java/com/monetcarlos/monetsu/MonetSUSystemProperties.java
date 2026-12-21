// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu;

import android.os.RemoteException;

/**
 * @since added from version 9
 */
public class MonetSUSystemProperties {

    public static String get(String key) throws RemoteException {
        return MonetSU.requireService().getSystemProperty(key, null);
    }

    public static String get(String key, String def) throws RemoteException {
        return MonetSU.requireService().getSystemProperty(key, def);
    }

    public static int getInt(String key, int def) throws RemoteException {
        return Integer.decode(MonetSU.requireService().getSystemProperty(key, Integer.toString(def)));
    }

    public static long getLong(String key, long def) throws RemoteException {
        return Long.decode(MonetSU.requireService().getSystemProperty(key, Long.toString(def)));
    }

    public static boolean getBoolean(String key, boolean def) throws RemoteException {
        return Boolean.parseBoolean(MonetSU.requireService().getSystemProperty(key, Boolean.toString(def)));
    }

    public static void set(String key, String val) throws RemoteException {
        MonetSU.requireService().setSystemProperty(key, val);
    }
}
