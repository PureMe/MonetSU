// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.server;

import com.monetcarlos.monetsu.server.util.Logger;

public abstract class ConfigPackageEntry {

    protected static final Logger LOGGER = new Logger("ConfigPackageEntry");

    public ConfigPackageEntry() {
    }

    public abstract boolean isAllowed();

    public abstract boolean isDenied();
}
