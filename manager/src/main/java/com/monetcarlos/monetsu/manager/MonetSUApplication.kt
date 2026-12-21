// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager

import android.app.Application
import android.os.Build
import com.topjohnwu.superuser.Shell
import com.monetcarlos.monetsu.manager.diagnostics.CrashJournal
import com.monetcarlos.monetsu.manager.diagnostics.Diagnostics
import com.monetcarlos.monetsu.manager.ktx.logd
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.core.util.BuildUtils.atLeast30

lateinit var application: MonetSUApplication

class MonetSUApplication : Application() {

    companion object {

        init {
            logd("MonetSUApplication", "init")

            Shell.setDefaultBuilder(Shell.Builder.create().setFlags(Shell.FLAG_REDIRECT_STDERR))
            if (Build.VERSION.SDK_INT >= 28) {
                HiddenApiBypass.setHiddenApiExemptions("")
            }
            if (atLeast30) {
                System.loadLibrary("adb")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        application = this
        CrashJournal.install(this)
        MonetSUSettings.initialize(this)
        Diagnostics.initialize()
        MonetSUSettings.applyNightMode(this)
    }

}
