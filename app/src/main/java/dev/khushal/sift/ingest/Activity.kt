package dev.khushal.sift.ingest

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Everything Sift is doing in the background, for the activity bar. One entry per job. */
object Activity {
    data class Task(val id: String, val label: String, val done: Int = 0, val total: Int = 0) {
        val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
    }

    const val IMPORT = "import"
    const val AI = "ai"
    const val BILLS = "bills"
    const val RESORT = "resort"
    const val EXTRACT = "extract"
    const val RULE = "rule"

    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks

    fun update(id: String, label: String, done: Int = 0, total: Int = 0) = _tasks.update { list ->
        val t = Task(id, label, done, total)
        if (list.any { it.id == id }) list.map { if (it.id == id) t else it } else list + t
    }

    fun end(id: String) = _tasks.update { list -> list.filterNot { it.id == id } }

    inline fun <T> track(id: String, label: String, block: () -> T): T {
        update(id, label)
        try { return block() } finally { end(id) }
    }
}
