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
    const val EXPORT_ONGOING = 43
    const val EXPORT_DONE = 44
    const val MODEL_ONGOING = 45
    const val MODEL_DONE = 46

    /**
     * Channel names. A test that watches "the export channel" and a service that
     * posts to "export" are two spellings of one fact, and a typo in either is a
     * test that watches nothing.
     */
    const val CHANNEL_TRANSCRIPTION = "transcription"
    const val CHANNEL_EXPORT = "export"
    const val CHANNEL_DOWNLOADS = "downloads"

    /**
     * PendingIntent request codes. They only have to be distinct within a
     * service, which is exactly why a bare number at the call site is how two of
     * them end up the same.
     */
    const val REQUEST_CONTENT = 0
    const val REQUEST_TRANSCRIPTION_PAUSE = 1
    const val REQUEST_TRANSCRIPTION_RESUME = 2
    const val REQUEST_TRANSCRIPTION_CANCEL = 3
    const val REQUEST_MODEL_CANCEL = 4
    const val REQUEST_EXPORT_OPEN = 11
    const val REQUEST_EXPORT_CANCEL = 12
    const val REQUEST_EXPORT_PLAY = 13
}
