package com.anodomino.lifemino

import android.app.Application
import android.content.Context
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import com.anodomino.lifemino.data.*
import com.anodomino.lifemino.work.Alarms
import com.anodomino.lifemino.work.Notifications
import com.anodomino.lifemino.widget.Widgets
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

class App : Application(), SingletonImageLoader.Factory {
    lateinit var core: Core private set

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        core = Core(this, Db.open(this))
        core.start()
    }

    override fun newImageLoader(context: PlatformContext) =
        ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.build()

    companion object { fun of(context: Context) = context.applicationContext as App }
}

/** Everything the screens, widgets and reminders share. */
class Core(val context: Context, val db: Db) {
    /** Work that must finish even when a screen closes. A failure here never takes the app down. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("Lifemino", "background work failed: ${e.javaClass.simpleName}") })
    val local = LocalSettings(context)
    val media = MediaFiles(context)
    val settings = Settings(db, scope)
    val store = Store(this)
    val backup = Backup(context, db, BuildConfig.VERSION_NAME)
    val mediaBackup = MediaBackup(context, db, media)
    val catalogue = Catalogue(context)
    val quotes = QuoteBook(context)
    val questions = Questions(context)
    val library = Library(context)
    var tmdb = Tmdb(context, local)
        internal set
    val lock = DiaryLock(local)
    val desk = com.anodomino.lifemino.link.Desk(this)
    /** Counts every change, so that a connected computer knows when to look again. */
    val changes = java.util.concurrent.atomic.AtomicLong()

    /** Set when the database cannot be opened. The file is left alone. */
    val broken = MutableStateFlow(false)

    fun start() {
        lock.watch()
        scope.launch {
            try { db.settings().list() } catch (_: Exception) { broken.value = true; return@launch }
            store.bookRepeatingPayments(LocalDate.now())
            changed()
            media.clean(db.diary().allMedia().map { it.fileName }.toSet())
            tmdb.forgetOldAnswers()
        }
    }

    private var following: Job? = null
    /** The slow part after a change: reminders and widgets. The screen does not wait for it. */
    fun changed() {
        changes.incrementAndGet()
        following?.cancel()
        following = scope.launch {
            delay(300)
            Alarms.plan(this@Core)
            Widgets.update(context)
        }
    }
}
