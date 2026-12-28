package dev.local.toolkit

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.*
import androidx.lifecycle.*
import com.google.gson.Gson
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Entry(
    val source: Source,
    val options: Options,
    val id: String = UUID.randomUUID().toString(),
    val status: String = "Queued",
    val active: Boolean = true,
    val uri: String = "",
    val length: Long = 0,
    val info: String = "",
    val prepared: String? = null,
    val started: Long = 0,
    val elapsed: Long = 0,
)

// Older versions stored other job types. Ignore retired tools before decoding the enum.
internal fun imageHistory(json: String): List<Entry> {
    val gson = Gson()
    return com.google.gson.JsonParser.parseString(json).asJsonArray.mapNotNull { row ->
        runCatching {
                val name = row.asJsonObject.getAsJsonObject("options").get("tool").asString
                val tool = Tool.valueOf(name)
                gson.fromJson(row, Entry::class.java).takeIf { tool.acceptsSource(it.source) }
            }
            .getOrNull()
    }
}

class Toolkit : Application() {
    val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    val entries = MutableStateFlow<List<Entry>>(emptyList())
    private val gson = Gson()
    var running: Job? = null
    var runningId = ""

    override fun onCreate() {
        super.onCreate()
        cacheDir.listFiles()?.filter { it.name.startsWith("media-") }?.forEach { it.delete() }
        entries.value =
            runCatching {
                    imageHistory(prefs.getString("history", "[]") ?: "[]").map {
                        if (it.active)
                            it.copy(
                                active = false,
                                status = "Interrupted · restart required",
                                prepared = null,
                            )
                        else it
                    }
                }
                .getOrDefault(emptyList())
    }

    @Synchronized
    fun save(change: (List<Entry>) -> List<Entry>) {
        entries.value = change(entries.value)
        prefs.edit().putString("history", gson.toJson(entries.value)).apply()
    }

    fun enqueue(items: List<Entry>) {
        save { old -> old.filter { it.active } + items + old.filterNot { it.active }.take(100) }
        try {
            startForegroundService(Intent(this, ExportService::class.java))
        } catch (e: Exception) {
            save { list ->
                list.map {
                    if (it in items)
                        it.copy(
                            active = false,
                            status = "Can't start service. Retry with app open.",
                        )
                    else it
                }
            }
        }
    }

    fun cancel(item: Entry) {
        if (item.id == runningId && item.status != "Verifying and saving") running?.cancel()
        else if (item.id == runningId) return
        else {
            item.prepared?.let { File(it).delete() }
            save { list ->
                list.map {
                    if (it.id == item.id && it.active) it.copy(active = false, status = "Canceled")
                    else it
                }
            }
        }
    }
}

class ExportService : Service() {
    private val app
        get() = application as Toolkit

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var worker: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel("exports", "Exports", NotificationManager.IMPORTANCE_LOW)
            )
    }

    private fun notification(text: String): Notification {
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val cancel =
            PendingIntent.getService(
                this,
                0,
                Intent(this, ExportService::class.java).setAction("cancel"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification.Builder(this, "exports")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Media Toolkit")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Cancel current", cancel).build())
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "cancel") {
            app.entries.value.firstOrNull { it.id == app.runningId }?.let { app.cancel(it) }
            if (worker == null) stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            22,
            notification("Preparing exports"),
            if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        if (worker?.isActive != true)
            worker =
                scope.launch {
                    while (isActive) {
                        val entry = app.entries.value.firstOrNull { it.active } ?: break
                        app.runningId = entry.id
                        val task = launch(Dispatchers.IO) { process(entry) }
                        app.running = task
                        task.join()
                        app.runningId = ""
                        app.running = null
                        app.save { list ->
                            list.map {
                                if (it.id == entry.id && it.active)
                                    it.copy(active = false, status = "Canceled")
                                else it
                            }
                        }
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
        return START_NOT_STICKY
    }

    private suspend fun process(e: Entry) {
        val out = File(e.prepared ?: File(cacheDir, "media-" + e.id + "." + e.options.ext).path)
        val started = SystemClock.elapsedRealtime()
        fun update(result: Entry) {
            app.save { list ->
                list.map {
                    if (it.id == e.id)
                        result.copy(elapsed = SystemClock.elapsedRealtime() - started)
                    else it
                }
            }
        }
        var last = ""
        fun stage(text: String) {
            if (text == last) return
            last = text
            app.entries.update { list ->
                list.map { if (it.id == e.id) e.copy(status = text, started = started) else it }
            }
            getSystemService(NotificationManager::class.java)
                .notify(22, notification("$text · ${e.source.name}"))
        }
        try {
            e.options.editIssue(e.source)?.let { error(it) }
            stage("Preparing")
            val info =
                if (e.prepared != null) e.info else encode(e.source, e.options, out, ::stage).info
            ensureActiveForExport()
            stage("Verifying and saving")
            currentCoroutineContext().ensureActive()
            val dest = publish(e.source, e.options, out)
            update(
                e.copy(
                    active = false,
                    status = "Complete",
                    length = out.length(),
                    uri = dest.toString(),
                    info = info,
                    prepared = null,
                )
            )
        } catch (t: CancellationException) {
            update(e.copy(active = false, status = "Canceled"))
        } catch (t: Exception) {
            val reason =
                when (t) {
                    is SecurityException -> "Choose the source again to restore access."
                    is java.io.IOException -> "Check storage space and file access."
                    else -> t.message?.take(160) ?: "Check the source and retry."
                }
            update(e.copy(active = false, status = "Failed · $reason", prepared = null))
        } finally {
            out.delete()
        }
    }

    private suspend fun ensureActiveForExport() = currentCoroutineContext().ensureActive()

    override fun onTimeout(startId: Int, fgsType: Int) {
        app.running?.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        app.save { list ->
            list.map {
                if (it.active) it.copy(active = false, status = "Interrupted · restart required")
                else it
            }
        }
        super.onDestroy()
    }
}

data class Draft(
    val sources: List<Source> = emptyList(),
    val options: Options? = null,
    val message: String = "",
    val busy: Boolean = false,
    val candidate: Candidate? = null,
)

class Editor(private val app: Toolkit) : ViewModel() {
    val state = MutableStateFlow(Draft())
    var requested: Tool? = null
    private var work: Job? = null

    fun reset(d: Draft = Draft()) {
        work?.cancel()
        state.value.candidate?.file?.delete()
        state.value = d
    }

    fun load(uris: List<Uri>, append: Boolean = false) {
        if (uris.isEmpty()) return
        val previous = if (append) state.value else Draft()
        val known = previous.sources.map { it.uri }.toSet()
        val pending = uris.distinct().filterNot { it.toString() in known }
        if (pending.isEmpty()) return
        reset(previous.copy(candidate = null, message = "", busy = true))
        val tool = if (append) null else requested
        work =
            viewModelScope.launch {
                val results =
                    withContext(Dispatchers.IO) {
                        pending.map { uri ->
                            currentCoroutineContext().ensureActive()
                            runCatching {
                                val source = app.readSource(uri)
                                runCatching {
                                    app.contentResolver.takePersistableUriPermission(
                                        uri,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                    )
                                }
                                source
                            }
                        }
                    }
                val files = results.mapNotNull { it.getOrNull() }
                val errors =
                    results.mapIndexedNotNull { i, r ->
                        r.exceptionOrNull()?.let { "File ${i+1} · ${it.message?:"Cannot read"}" }
                    }
                if (append) {
                    state.value = previous.withAdditionalPhotos(files, errors)
                    return@launch
                }
                state.value = Draft(files, message = errors.joinToString("\n"))
                if (tool != null && errors.isEmpty() && files.all { tool.acceptsSource(it) })
                    choose(tool)
                else if (tool != null && errors.isEmpty())
                    state.value =
                        Draft(
                            files,
                            message =
                                if (tool == Tool.Repack) "Recompression requires JPEG files."
                                else "Restoration requires JPEG XL files.",
                        )
            }
    }

    fun choose(tool: Tool) {
        val list = state.value.sources
        reset(
            Draft(
                list,
                Options(
                    tool,
                    if (tool == Tool.Repack) "JPEG XL"
                    else if (tool == Tool.Restore) "JPEG"
                    else if (list.all { it.special } && tool != Tool.Target) "PNG 16"
                    else if (list.any { it.alpha } || list.first().mime == "image/png") "PNG"
                    else "JPEG",
                    list.first().w.toString(),
                    allowResize = tool == Tool.Target || tool == Tool.Quality,
                    stripTags = app.prefs.getBoolean("removeExif", false),
                ),
            )
        )
    }

    fun edit(o: Options) {
        if (o != state.value.options) reset(Draft(state.value.sources, o))
    }

    fun preview() {
        val d = state.value
        reset(d.copy(busy = true, candidate = null, message = ""))
        work =
            viewModelScope.launch {
                val file = File(app.cacheDir, "media-" + UUID.randomUUID() + "." + d.options!!.ext)
                try {
                    val candidate =
                        withContext(Dispatchers.IO) {
                            app.encode(d.sources.first(), d.options, file) {}
                        }
                    state.value = d.copy(candidate = candidate, message = "")
                } catch (t: CancellationException) {
                    file.delete()
                    throw t
                } catch (t: Exception) {
                    file.delete()
                    state.value = d.copy(candidate = null, message = t.message ?: "Preview failed")
                }
            }
    }

    fun export() {
        val d = state.value
        app.enqueue(d.exportEntries())
        state.value = Draft()
    }
}

internal fun List<Source>.outputFormats() = buildList {
    add("JPEG")
    add("PNG")
    add("JPEG XL")
    if (this@outputFormats.none { it.alpha }) {
        add("HEIC")
        if (
            this@outputFormats.all {
                it.special || it.mime in listOf("image/jpeg", "image/png", "image/webp")
            }
        )
            add("JP2")
    }
    if (this@outputFormats.all { it.special }) {
        add("TIFF 16")
        add("PNG 16")
    }
}

internal fun Draft.withAdditionalPhotos(added: List<Source>, errors: List<String>): Draft {
    val photos = (sources + added).distinctBy { it.uri }
    val messages = errors.toMutableList()
    val next =
        options?.let {
            if (it.format in photos.outputFormats()) it
            else {
                messages.add(
                    "Switched to PNG because the previous format is unavailable for this selection."
                )
                it.copy(format = "PNG")
            }
        }
    return Draft(photos, next, message = messages.joinToString("\n"))
}

internal fun Draft.exportEntries(): List<Entry> {
    val settings = checkNotNull(options)
    require(!busy && sources.isNotEmpty() && settings.valid())
    return sources.mapIndexed { i, source ->
        val prepared = candidate.takeIf { i == 0 }
        Entry(source, settings, prepared = prepared?.file?.path, info = prepared?.info ?: "")
    }
}
