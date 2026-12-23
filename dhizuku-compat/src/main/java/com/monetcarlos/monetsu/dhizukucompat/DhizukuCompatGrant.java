package com.monetcarlos.monetsu.dhizukucompat;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;

public final class DhizukuCompatGrant extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if ("com.rosan.dhizuku.action.request.permission".equals(getIntent().getAction())
                && DhizukuCompatProvider.trustedManager(this)) {
            Bundle request = getIntent().getExtras();
            if (request != null) {
                Intent target = new Intent(DhizukuCompatProvider.MANAGER + ".action.REQUEST_DHIZUKU_PERMISSION")
                        .setPackage(DhizukuCompatProvider.MANAGER).putExtras(request);
                try { startActivity(target); }
                catch (ActivityNotFoundException ignored) { }
            }
        }
        finish();
    }
}
