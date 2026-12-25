package vn.canhan.xemtrenxe

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Search {
    data class State(
        val query: String = "",
        val items: List<Video> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null
    )

    val state = MutableStateFlow(State())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: YouTube.SearchSession? = null
    private var job: Job? = null

    fun start(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        job?.cancel()
        session = null
        state.value = State(query = q, loading = true)
        load { YouTube.SearchSession(q) }
    }

    fun more() {
        val s = session ?: return
        if (state.value.loading || !s.hasMore) return
        state.value = state.value.copy(loading = true)
        load { s }
    }

    private fun load(open: () -> YouTube.SearchSession) {
        job = scope.launch {
            state.value = try {
                val (s, loaded) = withContext(Dispatchers.IO) {
                    val ss = open()
                    ss to ss.load()
                }
                session = s
                state.value.copy(
                    items = (state.value.items + loaded).distinctBy { it.id },
                    loading = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.value.copy(
                    loading = false,
                    error = e.message ?: e::class.java.simpleName
                )
            }
        }
    }
}
