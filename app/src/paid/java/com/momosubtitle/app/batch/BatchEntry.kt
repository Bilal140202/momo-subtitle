package com.momosubtitle.app.batch

import androidx.compose.runtime.Composable

/**
 * The paid edition's way in. The free build has a file of the same name with no
 * screen behind it, so the free APK does not contain the queue at all.
 */
const val BATCH_QUEUE_AVAILABLE = true

@Composable
fun BatchEntry(onBack: () -> Unit) {
    BatchScreen(onBack = onBack)
}
