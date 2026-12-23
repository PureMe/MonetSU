package com.monetcarlos.monetsu.manager.tools

import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.dhizuku.DhizukuBridge

class DeviceOwnerActivity : SubpageActivity() {
    private enum class Owner(val label: Int) {
        DEVICE(R.string.ms_device_owner), PROFILE(R.string.ms_profile_owner),
    }

    private var deviceOwner by mutableStateOf<String?>(null)
    private var profileOwner by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            ShakeGuide(lifecycle, R.string.ms_device_owner, R.string.ms_dhizuku_owner_required)
            Page(stringResource(R.string.ms_device_owner), ::returnToParent) {
                var selected by remember { mutableStateOf(Owner.DEVICE) }
                SegmentedOptions(Owner.entries, selected, { stringResource(it.label) }) { selected = it }
                val owner = if (selected == Owner.DEVICE) deviceOwner else profileOwner
                val detail = if (selected == Owner.DEVICE) R.string.ms_device_owner_scope
                    else R.string.ms_profile_owner_scope
                Block {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label(stringResource(selected.label), 18, weight = FontWeight.SemiBold)
                        Label(owner ?: stringResource(R.string.ms_device_owner_none), 15)
                        Label(stringResource(detail), 15, muted())
                    }
                }
                val isOwner = owner == packageName && DhizukuBridge.ownsProfile(this@DeviceOwnerActivity)
                if (isOwner) {
                    var enabled by remember { mutableStateOf(DhizukuBridge.enabled()) }
                    Block {
                        Row(Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Label(stringResource(R.string.ms_dhizuku_bridge), 17, weight = FontWeight.SemiBold)
                                Label(stringResource(R.string.ms_dhizuku_bridge_scope), 13, muted())
                            }
                            Switch(enabled, stringResource(R.string.ms_dhizuku_bridge), optimistic = false) { value ->
                                identity.run { DhizukuBridge.setEnabled(value); enabled = value }
                            }
                        }
                    }
                } else if (owner == null) {
                    val operation = if (selected == Owner.DEVICE) "set-device-owner" else "set-profile-owner"
                    val command = "adb shell dpm $operation " + DhizukuBridge.admin(this@DeviceOwnerActivity).flattenToShortString()
                    Label(stringResource(R.string.ms_dhizuku_owner_required), 14, muted())
                    Label(command, 14, accent())
                    Action(stringResource(R.string.ms_copy_command), Modifier.fillMaxWidth()) {
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(
                            ClipData.newPlainText("MonetSU", command))
                        Toast.makeText(this@DeviceOwnerActivity, R.string.ms_command_copied, Toast.LENGTH_SHORT).show()
                    }
                }
                Action(stringResource(R.string.ms_device_owner_guide), Modifier.fillMaxWidth()) {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://developer.android.com/work/dpc/provisioning")))
                    }
                }
                Action(stringResource(R.string.ms_device_admin_settings), Modifier.fillMaxWidth(), primary = true) {
                    openDeviceSettings()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val policy = getSystemService(DevicePolicyManager::class.java)
        val admins = policy.activeAdmins.orEmpty()
        deviceOwner = admins.firstOrNull { policy.isDeviceOwnerApp(it.packageName) }?.packageName
        profileOwner = admins.firstOrNull { policy.isProfileOwnerApp(it.packageName) }?.packageName
    }

    private fun openDeviceSettings() {
        val opened = runCatching { startActivity(Intent("android.settings.DEVICE_ADMIN_SETTINGS")) }
        if (opened.isFailure) runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    }
}
