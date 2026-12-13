package com.momosubtitle.app

import android.app.Application
import com.momosubtitle.app.service.ExportService
import com.momosubtitle.app.service.ModelDownloadService
import com.momosubtitle.app.service.TranscriptionService
import com.momosubtitle.core.common.AppServicesBridge
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.processing.TranscriptionJobManager

class MomoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        // The job controller is implemented in :core:processing and installed here so that
        // feature modules depend only on the stable interface in :core:common.
        AppServicesBridge.jobController = TranscriptionJobManager(
            appContext = Graph.appContext,
            database = Graph.database,
            settings = Graph.settings
        )
        // Foreground service entry points (background transcription + notification progress).
        AppServicesBridge.transcription = object : AppServicesBridge.TranscriptionRunner {
            override fun start(context: android.content.Context, runId: String) =
                TranscriptionService.start(context, runId)

            override fun pause(context: android.content.Context, runId: String) =
                TranscriptionService.pause(context, runId)

            override fun resume(context: android.content.Context, runId: String) =
                TranscriptionService.resume(context, runId)

            override fun cancel(context: android.content.Context, runId: String) =
                TranscriptionService.cancel(context, runId)
        }

        // Video export: a foreground service so the burn outlives the screen.
        AppServicesBridge.export = object : AppServicesBridge.ExportRunner {
            override fun start(
                context: android.content.Context,
                request: com.momosubtitle.core.common.export.ExportRequest
            ) = ExportService.start(context, request)

            override fun cancel(context: android.content.Context) = ExportService.cancel(context)
        }

        // Background model downloads: foreground service + notification progress.
        AppServicesBridge.modelDownload = object : AppServicesBridge.ModelDownloadRunner {
            override fun start(context: android.content.Context, specId: String) =
                ModelDownloadService.start(context, specId)

            override fun cancel(context: android.content.Context, specId: String) =
                ModelDownloadService.cancel(context, specId)
        }
    }
}
