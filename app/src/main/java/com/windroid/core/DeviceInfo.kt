package com.windroid.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import android.content.pm.FeatureInfo

/**
 * What this device can run, detected at runtime. Windroid's engine (Box64 + 64-bit Wine with WoW64)
 * needs an ARM64 CPU and a 64-bit Android; ARM32-only devices and 32-bit Android on ARM64 hardware
 * cannot run it, and x86/x86_64 Android devices are not supported by this build.
 */
data class DeviceInfo(
    val abis: List<String>,
    val sdkInt: Int,
    val totalRamBytes: Long,
    val availRamBytes: Long,
    val lowRamDevice: Boolean,
    val cpuCores: Int,
    val vulkanLevel: Int?,
    val glEsVersion: Int,
) {
    val supportsEngine: Boolean get() = abis.firstOrNull() == "arm64-v8a" || abis.contains("arm64-v8a")
    val primaryAbi: String get() = abis.firstOrNull() ?: "unknown"

    /** Very rough tiers used for default settings; never used to block anything. */
    val tier: Tier get() = when {
        !supportsEngine -> Tier.UNSUPPORTED
        totalRamBytes < 3L * GB || lowRamDevice -> Tier.LOW
        totalRamBytes < 6L * GB -> Tier.MID
        else -> Tier.HIGH
    }

    val hasVulkan: Boolean get() = vulkanLevel != null

    enum class Tier { UNSUPPORTED, LOW, MID, HIGH }

    companion object {
        const val GB = 1024L * 1024 * 1024

        fun detect(context: Context): DeviceInfo {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val pm = context.packageManager
            val vulkan = pm.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL }?.version
            val gl = am.deviceConfigurationInfo?.reqGlEsVersion ?: FeatureInfo.GL_ES_VERSION_UNDEFINED
            return DeviceInfo(
                abis = Build.SUPPORTED_ABIS.toList(),
                sdkInt = Build.VERSION.SDK_INT,
                totalRamBytes = mem.totalMem,
                availRamBytes = mem.availMem,
                lowRamDevice = am.isLowRamDevice,
                cpuCores = Runtime.getRuntime().availableProcessors(),
                vulkanLevel = vulkan,
                glEsVersion = gl,
            )
        }
    }
}

/** Human-readable size, isolated as left-to-right text so it reads correctly inside Hebrew sentences. */
fun formatBytes(bytes: Long): String = "\u2066" + when {
    bytes >= DeviceInfo.GB -> String.format(java.util.Locale.ROOT, "%.1f GB", bytes.toDouble() / DeviceInfo.GB)
    bytes >= 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.0f MB", bytes.toDouble() / (1024 * 1024))
    else -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes.toDouble() / 1024)
} + "\u2069"
