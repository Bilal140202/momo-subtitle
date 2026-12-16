package com.momosubtitle.app.batch

import androidx.compose.runtime.Composable

/**
 * The free edition has no batch queue. This file exists so the navigation code
 * compiles in both editions; there is no screen behind it and nothing to open.
 */
const val BATCH_QUEUE_AVAILABLE = false

@Composable
fun BatchEntry(onBack: () -> Unit) {
    // Nothing to show: the free build does not have the queue.
}
