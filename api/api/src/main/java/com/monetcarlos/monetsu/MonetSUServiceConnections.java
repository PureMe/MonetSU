// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class MonetSUServiceConnections {

    private static final Map<String, MonetSUServiceConnection> CACHE = Collections.synchronizedMap(new HashMap<>());

    @NonNull
    static MonetSUServiceConnection get(MonetSU.UserServiceArgs args) {
        String key = args.tag != null ? args.tag : args.componentName.getClassName();
        MonetSUServiceConnection connection = CACHE.get(key);

        if (connection == null) {
            connection = new MonetSUServiceConnection(args);
            CACHE.put(key, connection);
        }
        return connection;
    }

    static void remove(MonetSUServiceConnection connection) {
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, MonetSUServiceConnection> entry : CACHE.entrySet()) {
            if (entry.getValue() == connection) {
                keys.add(entry.getKey());
            }
        }
        for (String key : keys) {
            CACHE.remove(key);
        }
    }
}
