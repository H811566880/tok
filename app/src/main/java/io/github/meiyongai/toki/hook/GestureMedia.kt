package io.github.meiyongai.toki.hook

import io.github.meiyongai.toki.R
import io.github.meiyongai.toki.hook.QuadrantGestureHook.text
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import java.io.File
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection

/** Capture the selected post before opening the picker. No cell, activity or URL enters diagnostics. */
internal object GestureMedia {
    private const val FEATURE = "QuadrantGestureHook"
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean()
    private enum class Kind(val diagnostic: String, val directory: String, val label: Int) {
        VIDEO("视频", "Movies", R.string.gm_video),
        AUDIO("音频", "Music", R.string.gm_audio),
        IMAGE("图片", "Pictures", R.string.gm_image)
    }

    private fun Any?.call(name: String): Any? = this?.let {
        runCatching { it.javaClass.getMethod(name).invoke(it) }.getOrNull()
    }

    private fun Any?.urls(): List<String> = (call("getUrlList") as? List<*>)
        .orEmpty().filterIsInstance<String>().filter { it.startsWith("https://", true) }.distinct()

    private fun notify(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }

    internal fun videoSources(video: Any?): List<String> {
        val source = video.call("getDownloadNoWatermarkAddr") ?: return emptyList()
        return if (source.call("hasDashBitrate") == true) emptyList() else source.urls()
    }

    internal fun originalSources(video: Any?, muted: Boolean): List<String> {
        if (muted) return emptyList()
        return listOf("getPlayAddr", "getPlayAddrH264", "getPlayAddrBytevc1", "getRawPlayAddr\$common_model_release")
            .flatMap { getter -> video.call(getter).urls().take(3) }.distinct()
    }

    private fun picker(activity: Activity, title: String, items: Array<String>, select: (Int) -> Unit) {
        val night = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val theme = if (night) android.R.style.Theme_Material_Dialog_Alert
            else android.R.style.Theme_Material_Light_Dialog_Alert
        val dialog = AlertDialog.Builder(activity, theme).setTitle(title)
            .setItems(items) { _, index -> select(index) }
            .setNegativeButton(text(activity, R.string.gm_cancel), null).show()
        dialog.window?.apply {
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = 26f * activity.resources.displayMetrics.density
                setColor(if (night) Color.rgb(32, 32, 35) else Color.WHITE)
            })
            decorView.clipToOutline = true
            setLayout(minOf((activity.resources.displayMetrics.widthPixels * .86f).toInt(),
                (420 * activity.resources.displayMetrics.density).toInt()), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    fun show(activity: Activity, cell: Any?) {
        val app = activity.applicationContext
        val post = cell.call("getAweme") ?: return notify(app, text(activity, R.string.gm_unknown))
        val policy = post.call("getAwemeACLShareInfo").call("getDownloadGeneral")
        if (policy != null && policy.call("getCode") != 0) return notify(app, text(activity, R.string.gm_blocked))
        val photo = post.call("getPhotoModeImageInfo")
        val images = (photo.call("getPhotoModeImageList") as? List<*>).orEmpty().map { item ->
            runCatching { item!!.javaClass.getDeclaredField("urlModel").apply { isAccessible = true }.get(item) }.getOrNull().urls()
        }.ifEmpty { (photo.call("getImageList") as? List<*>).orEmpty().map { it.urls() } }
        val model = if (images.isEmpty()) post.call("getVideo") else null
        val video = videoSources(model)
        val muted = policy.call("getMute") == true
        val playback = originalSources(model, muted)
        val original = (video + playback).distinct()
        val audio = if (!muted && images.isNotEmpty()) post.call("getMusic").call("getPlayUrl").urls() else original
        val choices = linkedMapOf<String, () -> Unit>()
        if (images.isEmpty()) choices[text(activity, R.string.gm_clean)] = {
            if (video.isEmpty()) notify(app, text(activity, R.string.gm_unavailable))
            else save(app, Kind.VIDEO, listOf(video), playback, muted)
        }
        if (audio.isNotEmpty() && !muted) {
            choices[if (original.isEmpty()) text(activity, R.string.gm_music) else text(activity, R.string.gm_original)] = { save(app, Kind.AUDIO, listOf(audio)) }
        }
        if (images.any { it.isNotEmpty() }) choices[text(activity, R.string.gm_images, images.size)] = {
            val items = arrayOf(text(activity, R.string.gm_all), *images.indices.map { text(activity, R.string.gm_index, it + 1) }.toTypedArray())
            picker(activity, text(activity, R.string.gm_photos), items) { i ->
                save(app, Kind.IMAGE, if (i == 0) images else listOf(images[i - 1]))
            }
        }
        if (choices.isEmpty()) return notify(app, text(activity, R.string.gm_empty))
        picker(activity, text(activity, R.string.gm_title), choices.keys.toTypedArray()) { i ->
            choices.values.elementAt(i).invoke()
        }
    }

    private fun save(app: Context, kind: Kind, batch: List<List<String>>,
        playback: List<String> = emptyList(), muted: Boolean = false) {
        val label = text(app, kind.label)
        val progress = text(app, R.string.gm_downloading, label)
        if (!busy.compareAndSet(false, true)) return notify(app, text(app, R.string.gm_busy))
        notify(app, progress)
        worker.execute {
            try {
                val stamp = System.currentTimeMillis()
                val saved = batch.withIndex().count { (index, urls) ->
                    runCatching { download(app, kind, urls, "Toki_${stamp}_${index + 1}", playback, muted) }.isSuccess
                }
                HookRuntime.count(FEATURE, "${kind.diagnostic}保存成功", saved.toLong())
                if (saved < batch.size) HookRuntime.count(FEATURE, "${kind.diagnostic}保存失败", (batch.size - saved).toLong())
                val label = text(app, kind.label)
                notify(app, if (saved == 0) text(app, R.string.gm_failed, label)
                    else text(app, R.string.gm_saved, label, saved, batch.size))
            } finally { busy.set(false) }
        }
    }

    private fun fetch(url: String, input: File) {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 12000
            connection.readTimeout = 25000
            check(connection.responseCode == 200)
            connection.inputStream.use { source -> input.outputStream().use { source.copyTo(it) } }
            check(input.length() > 0 && (connection.contentLengthLong < 0 || input.length() == connection.contentLengthLong))
        } finally { connection.disconnect() }
    }

    private fun download(app: Context, kind: Kind, urls: List<String>, name: String,
        playback: List<String>, muted: Boolean) {
        if (kind == Kind.VIDEO) {
            val result = GestureMediaTracks.prepare(app.cacheDir, urls, playback, muted, ::fetch)
            try { publish(app, kind, result, "$name.mp4", "video/mp4") }
            finally { result.delete() }
            return
        }
        val input = File.createTempFile("toki", ".part", app.cacheDir)
        try {
            if (kind == Kind.AUDIO) {
                val track = urls.firstNotNullOfOrNull { url -> runCatching {
                    fetch(url, input)
                    GestureMediaTracks.inspect(input).audio
                }.getOrNull() }
                return exportAudio(app, input, name, checkNotNull(track))
            }
            check(urls.take(3).any { url -> runCatching { fetch(url, input) }.isSuccess })
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(input.path, options)
            val mime = checkNotNull(options.outMimeType)
            val ext = checkNotNull(android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime))
            publish(app, kind, input, "$name.$ext", mime)
        } finally { input.delete() }
    }

    private fun exportAudio(app: Context, input: File, name: String, index: Int) {
        val extractor = MediaExtractor()
        val output = File.createTempFile("toki", ".m4a", app.cacheDir)
        try {
            extractor.setDataSource(input.path)
            val format = extractor.getTrackFormat(index)
            if (format.getString(MediaFormat.KEY_MIME) == "audio/mpeg" && extractor.trackCount == 1) {
                return publish(app, Kind.AUDIO, input, "$name.mp3", "audio/mpeg")
            }
            extractor.selectTrack(index)
            val mux = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track = mux.addTrack(format)
                mux.start()
                val buffer = ByteBuffer.allocateDirect(1024 * 1024)
                val info = MediaCodec.BufferInfo()
                val first = extractor.sampleTime
                check(extractor.sampleTrackIndex == index)
                do {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.set(0, size, extractor.sampleTime - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    mux.writeSampleData(track, buffer, info)
                } while (extractor.advance())
                mux.stop()
            } finally { mux.release() }
            check(GestureMediaTracks.inspect(output).audio != null)
            publish(app, Kind.AUDIO, output, "$name.m4a", "audio/mp4")
        } finally { extractor.release(); output.delete() }
    }

    private fun publish(app: Context, kind: Kind, file: File, name: String, mime: String) {
        val collection = when (kind) {
            Kind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            Kind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            Kind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${kind.directory}/Toki/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = checkNotNull(resolver.insert(collection, values))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { out -> file.inputStream().use { it.copyTo(out) } }
            if (Build.VERSION.SDK_INT >= 29) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                check(resolver.update(uri, values, null, null) == 1)
            }
        } catch (failure: Exception) {
            resolver.delete(uri, null, null)
            throw failure
        }
    }
}
