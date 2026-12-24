// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager

import android.app.Application
import android.content.Context
import android.os.Build
import com.topjohnwu.superuser.Shell
import com.monetcarlos.monetsu.manager.diagnostics.CrashJournal
import com.monetcarlos.monetsu.manager.diagnostics.Diagnostics
import com.monetcarlos.monetsu.manager.ktx.logd
import com.monetcarlos.monetsu.manager.receiver.BootStartupJob
import com.monetcarlos.monetsu.manager.starter.ServiceRecovery
import com.monetcarlos.monetsu.manager.starter.DebuggingPreferences
import com.monetcarlos.monetsu.manager.tools.DebugPauseService
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.core.util.BuildUtils.atLeast30
import kotlin.system.exitProcess

lateinit var application: MonetSUApplication

class MonetSUApplication : Application() {

    internal lateinit var signatureStatus: AppSignature
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        signatureStatus = AppSignature.current(this)
        if (signatureStatus == AppSignature.THIRD_PARTY && !AppSignature.hasAuthorCredit(this)) {
            // Exit before crash capture, application logging, or provider startup.
            exitProcess(0)
        }

        logd("MonetSUApplication", "init")
        Shell.setDefaultBuilder(Shell.Builder.create().setFlags(Shell.FLAG_REDIRECT_STDERR))
        if (Build.VERSION.SDK_INT >= 28) HiddenApiBypass.setHiddenApiExemptions("")
        if (atLeast30) System.loadLibrary("adb")
    }

    override fun onCreate() {
        super.onCreate()
        application = this
        CrashJournal.install(this)
        MonetSUSettings.initialize(this)
        DebugPauseService.restorePending(this)
        BootStartupJob.restoreBootReceiver(this)
        Diagnostics.initialize()
        ServiceRecovery.initialize()
        DebuggingPreferences.sync(this)
        MonetSUSettings.applyNightMode(this)
    }

}
