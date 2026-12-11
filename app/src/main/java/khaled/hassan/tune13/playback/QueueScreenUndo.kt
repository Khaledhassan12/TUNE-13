package khaled.hassan.tune13.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val ACTION_QUEUE_REMOVE_WITH_UNDO = "khaled.hassan.tune13.action.QUEUE_REMOVE_WITH_UNDO"
const val ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO = "khaled.hassan.tune13.action.QUEUE_REMOVE_ENTRIES_WITH_UNDO"
const val ACTION_QUEUE_CLEAR_WITH_UNDO = "khaled.hassan.tune13.action.QUEUE_CLEAR_WITH_UNDO"
const val ACTION_QUEUE_UNDO = "khaled.hassan.tune13.action.QUEUE_UNDO"
const val EXTRA_QUEUE_UNDO_TOKEN = "tune13.queueUndo.token"
const val EXTRA_QUEUE_BULK_MEDIA_IDS = "tune13.queueBulk.mediaIds"
const val EXTRA_QUEUE_BULK_ENTRY_IDS = "tune13.queueBulk.entryIds"
const val EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT = "tune13.queueBulk.entryIdPresent"
const val EXTRA_QUEUE_BULK_OCCURRENCES = "tune13.queueBulk.occurrences"

/** Process-local, latest-only UI feedback; never persisted or sent to a party. */
data class QueueUndoNotice(val token: String, val message: String)

object QueueScreenUndo {
    private val mutableNotice = MutableStateFlow<QueueUndoNotice?>(null)
    val notice: StateFlow<QueueUndoNotice?> = mutableNotice.asStateFlow()

    internal fun publish(notice: QueueUndoNotice) {
        mutableNotice.value = notice
    }

    internal fun clear() {
        mutableNotice.value = null
    }
}
