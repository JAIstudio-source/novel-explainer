package jai.novel.explainer.work

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import jai.novel.explainer.NovelExplainerApp

/**
 * Handles the "Cancel" action button directly inside the voiceover progress notification.
 */
class CancelWorkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val bookId = intent.getStringExtra(PreparationScheduler.KEY_BOOK_ID)
        val app = context.applicationContext as? NovelExplainerApp
        if (!bookId.isNullOrBlank()) {
            PreparationScheduler.cancelBookWork(context, bookId)
            app?.container?.progressStore?.update(
                BookPreparationProgress(
                    bookId = bookId,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = "Stopped. All finished audio is saved.",
                    isActive = false
                )
            )
        } else {
            PreparationScheduler.cancelAllWork(context)
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(SynthesizeAudioWorker.NOTIFICATION_ID)
    }
}
