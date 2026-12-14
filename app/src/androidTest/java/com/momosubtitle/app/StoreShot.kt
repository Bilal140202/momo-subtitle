package com.momosubtitle.app

import android.app.Activity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Store art has to be the app, not the app plus the phone's buttons.
 *
 * This is the test driving the device, not a change to the app: the rule's own
 * host activity is the thing being told to give up its navigation bars, and the
 * app keeps drawing exactly what it draws for a user. The device-level
 * immersive setting does not stick on this emulator image; this call does.
 */
fun hideNavigationBars(activity: Activity) {
    activity.runOnUiThread {
        val controller = WindowInsetsControllerCompat(
            activity.window,
            activity.window.decorView
        )
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
    }
    // The bars slide away over a few frames; capturing mid-animation leaves a
    // ghost of them in the shot.
    Thread.sleep(500)
}
