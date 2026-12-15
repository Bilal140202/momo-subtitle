package com.momosubtitle.app

import androidx.test.platform.app.InstrumentationRegistry

/**
 * Whether this device is a software-emulated one, and how much room to give it.
 *
 * The runners have no working hardware acceleration: /dev/kvm exists and the
 * runner user can read and write it, but the emulator starts and the guest never
 * registers with adb. With -accel off and ANDROID_I_WANT_MY_TCG=yes the guest
 * boots in about six minutes, and TCG has no avx and no f16c, so anything
 * running ggml inference is on a slow fallback path.
 *
 * On a device like that behaviour still has to be enforced and speed must not
 * be. The workflow passes -e slowDevice true when it boots the emulator that
 * way; every run then prints the timing it measured next to the limit it would
 * have failed, so a green run can never be read as a speed result.
 */
object DeviceSpeed {

    val isSlow: Boolean by lazy {
        runCatching {
            InstrumentationRegistry.getArguments().getString("slowDevice") == "true"
        }.getOrDefault(false)
    }

    /** Hardware waits stay as they are; a slow device gets room to assert. */
    fun allowance(hardwareMs: Long): Long = if (isSlow) hardwareMs * 10 else hardwareMs

    /**
     * The line a timing assertion prints. On hardware it reads like a result; on
     * software emulation it says out loud that the number is not gated, so nobody
     * reads a green run as a performance claim.
     */
    fun timing(measured: String, limit: String): String =
        if (isSlow) "timing measured on software emulation, not gated: $measured (hardware limit $limit)"
        else "timing: $measured (limit $limit)"
}
