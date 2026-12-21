package com.monetcarlos.monetsu.manager

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import java.security.MessageDigest

internal enum class AppSignature {
    MONETCARLOS,
    THIRD_PARTY;

    companion object {
        private const val AUTHOR = "MonetCarlos"
        private val officialCertificateDigest =
            "7a6ff8504d1a98e4aa6e1494b423cdb8ee8b78cca015b2f428c56834bf2f8584"
                .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        fun current(context: Context): AppSignature {
            val digest = runCatching {
                val packages = context.packageManager
                val flags = PackageManager.GET_SIGNING_CERTIFICATES
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    packages.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    packages.getPackageInfo(context.packageName, flags)
                }
                val signing = info.signingInfo ?: return THIRD_PARTY
                if (signing.hasMultipleSigners()) return THIRD_PARTY
                val signature = signing.signingCertificateHistory?.lastOrNull() ?: return THIRD_PARTY
                MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
            }.getOrNull()
            return if (digest != null && MessageDigest.isEqual(officialCertificateDigest, digest)) {
                MONETCARLOS
            } else {
                THIRD_PARTY
            }
        }

        fun hasAuthorCredit(context: Context): Boolean = try {
            context.getString(R.string.app_author) == AUTHOR
        } catch (_: Resources.NotFoundException) {
            false
        }
    }
}
