package com.momosubtitle.app.service

/**
 * Every notification id the app uses, in one place.
 *
 * These used to be private constants in each service, and they collided:
 * transcription used 41 for its progress and 42 for its finished notification,
 * while the export and the model download both used 42 for progress and 43 for
 * finished. Notification ids are per package, not per service, so an export
 * finishing cancelled whatever was showing under 42 and overwrote whatever was
 * showing under 43. What a person saw was a finished export next to a progress
 * notification stuck at a full bar, which was really another service's message
 * wearing the same number.
 *
 * One block per service, ongoing then finished, and nothing shares.
 */
object NotificationIds {
    const val TRANSCRIPTION_ONGOING = 41
    const val TRANSCRIPTION_DONE = 42
    const val EXPORT_ONGOING = 42
    const val EXPORT_DONE = 43
    const val MODEL_ONGOING = 42
    const val MODEL_DONE = 43
}
