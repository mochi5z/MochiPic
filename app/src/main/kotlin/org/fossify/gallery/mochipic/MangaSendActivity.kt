package org.fossify.gallery.mochipic

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.gallery.R
import org.fossify.gallery.activities.MainActivity
import org.fossify.gallery.activities.SimpleActivity
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * MochiPic: PC の「漫画翻訳」アプリへ画像を送る画面（2026-10-31）。
 *
 * 漫画翻訳のページ（スマホの Chrome）にある「MochiPic で選ぶ」から
 * `mochipic://manga?server=<漫画翻訳のアドレス>&job=<追加先の作品 ID（任意）>` で開かれる。
 * MochiPic の選択画面（MainActivity の GET_CONTENT と同じ）で画像を選ぶと、
 * 漫画翻訳の POST /api/jobs へそのまま送り、終わったら閉じて Chrome に戻る。
 *
 * Chrome のファイル選択（カメラ／「写真と動画」）には他のギャラリーアプリが出ないため、この方法にした。
 * 送り先は LAN・Tailscale のアドレスだけに限り、初めての送り先は確認してから送る（他のサイトから悪用されないように）。
 */
class MangaSendActivity : SimpleActivity() {

    private lateinit var infoText: TextView
    private lateinit var progressText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var retryButton: Button
    private lateinit var cancelButton: Button

    private var server = ""
    private var jobId = ""
    private var picked: List<Uri> = emptyList()
    @Volatile private var cancelled = false
    @Volatile private var sending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        title = getString(R.string.mochipic_manga_send)
        val data = intent.data
        server = normalizeServer(data?.getQueryParameter("server"))
        jobId = (data?.getQueryParameter("job") ?: "").filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        buildUi()
        if (savedInstanceState != null) {          // 画面の回転などで作り直されたとき: 選び直してもらう
            picked = emptyList()
        }
        if (server.isEmpty()) {
            showError(getString(R.string.mochipic_manga_bad_server))
            return
        }
        infoText.text = getString(R.string.mochipic_manga_to, Uri.parse(server).authority ?: server)
        if (savedInstanceState == null) confirmThenPick()
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    private fun buildUi() {
        val color = getProperTextColor()
        val pad = (resources.displayMetrics.density * 16).toInt()
        fun label() = TextView(this).apply { setTextColor(color); textSize = 16f }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        infoText = label()
        progressText = label()
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; visibility = View.GONE }
        retryButton = Button(this).apply {
            setText(R.string.mochipic_manga_pick_again)
            visibility = View.GONE
            setOnClickListener { if (picked.isEmpty()) pick() else startSend() }
        }
        cancelButton = Button(this).apply {
            setText(R.string.mochipic_wifi_cancel)
            setOnClickListener { cancelled = true; if (!sending) finish() }
        }
        root.addView(infoText)
        root.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(1, pad) })
        root.addView(progressBar)
        root.addView(progressText)
        root.addView(retryButton)
        root.addView(cancelButton)
        val scroll = ScrollView(this).apply { addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        setContentView(scroll)
        setupEdgeToEdge(padTopSystem = listOf(scroll), padBottomSystem = listOf(scroll))
    }

    /** 初めての送り先なら確認する。確認済みならすぐ選択画面へ */
    private fun confirmThenPick() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val known = prefs.getStringSet(KEY_SERVERS, emptySet()).orEmpty()
        if (server in known) {
            pick()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.mochipic_manga_send)
            .setMessage(getString(R.string.mochipic_manga_confirm, server))
            .setPositiveButton(R.string.mochipic_manga_allow) { _, _ ->
                prefs.edit().putStringSet(KEY_SERVERS, known + server).apply()
                pick()
            }
            .setNegativeButton(R.string.mochipic_wifi_cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    /** MochiPic 自身の選択画面（複数選択）を開く */
    private fun pick() {
        progressText.text = ""
        retryButton.visibility = View.GONE
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            setClass(this@MangaSendActivity, MainActivity::class.java)
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, REQ_PICK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, resultData)
        val data = resultData
        if (requestCode != REQ_PICK) return
        if (resultCode != RESULT_OK || data == null) {
            finish()                      // 選ばずに戻った: そのまま Chrome へ戻る
            return
        }
        val uris = ArrayList<Uri>()
        data.clipData?.let { clip -> for (k in 0 until clip.itemCount) clip.getItemAt(k).uri?.let { uris.add(it) } }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        if (uris.isEmpty()) {
            finish()
            return
        }
        picked = uris
        startSend()
    }

    private fun startSend() {
        if (sending) return
        sending = true
        cancelled = false
        retryButton.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        progressBar.progress = 0
        val uris = picked
        Thread {
            val result = try {
                upload(uris) { done, name ->
                    runOnUiThread {
                        if (!isDestroyed) {
                            progressText.text = getString(R.string.mochipic_manga_progress, done + 1, uris.size, name)
                            progressBar.progress = done * 1000 / uris.size
                        }
                    }
                }
            } catch (e: Exception) {
                Result(false, if (cancelled) getString(R.string.mochipic_manga_cancelled) else "${e.javaClass.simpleName}: ${e.message}")
            }
            runOnUiThread {
                sending = false
                if (isDestroyed) return@runOnUiThread
                progressBar.visibility = View.GONE
                if (result.ok) {
                    toast(result.message)
                    finish()                  // Chrome に戻る（漫画翻訳のページが新しい作品を開く）
                } else {
                    showError(result.message)
                }
            }
        }.start()
    }

    private fun showError(msg: String) {
        progressText.text = msg
        retryButton.visibility = if (server.isEmpty()) View.GONE else View.VISIBLE
        retryButton.setText(if (picked.isEmpty()) R.string.mochipic_manga_pick_again else R.string.mochipic_manga_retry)
        cancelButton.setText(R.string.mochipic_manga_close)
    }

    private class Result(val ok: Boolean, val message: String)

    /** 選んだ画像を multipart/form-data で POST /api/jobs へ送る（漫画翻訳のページの「ファイルを選択」と同じ形） */
    private fun upload(uris: List<Uri>, onFile: (Int, String) -> Unit): Result {
        val boundary = "----MochiPic${System.currentTimeMillis()}"
        val conn = URL("$server/api/jobs").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setChunkedStreamingMode(BUFFER_SIZE)
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.outputStream.buffered(BUFFER_SIZE).use { out ->
                uris.forEachIndexed { idx, uri ->
                    if (cancelled) throw IOException("cancelled")
                    val name = safeName(displayName(uri) ?: "mochipic_${idx + 1}.jpg")
                    onFile(idx, name)
                    val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                    out.text("--$boundary\r\nContent-Disposition: form-data; name=\"files\"; filename=\"$name\"\r\nContent-Type: $mime\r\n\r\n")
                    val input = contentResolver.openInputStream(uri) ?: throw IOException(getString(R.string.mochipic_manga_unreadable, name))
                    input.use {
                        val buf = ByteArray(BUFFER_SIZE)
                        while (true) {
                            if (cancelled) throw IOException("cancelled")
                            val n = it.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                    }
                    out.text("\r\n")
                }
                if (jobId.isNotEmpty()) {
                    out.text("--$boundary\r\nContent-Disposition: form-data; name=\"job_id\"\r\n\r\n$jobId\r\n")
                }
                out.text("--$boundary--\r\n")
            }
            val code = conn.responseCode
            val body = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.readText().orEmpty()
            if (code != 200) {
                val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull().orEmpty()
                return Result(false, getString(R.string.mochipic_manga_failed, code, detail.ifEmpty { body.take(200) }))
            }
            val added = runCatching { JSONObject(body).optInt("added", uris.size) }.getOrDefault(uris.size)
            return Result(true, getString(R.string.mochipic_manga_done, added))
        } finally {
            conn.disconnect()
        }
    }

    private fun OutputStream.text(s: String) = write(s.toByteArray(Charsets.UTF_8))

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    companion object {
        private const val REQ_PICK = 4821
        private const val PREFS = "mochipic_manga_send"
        private const val KEY_SERVERS = "allowed_servers"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 300_000
        private const val BUFFER_SIZE = 64 * 1024

        /** ファイル名から改行・引用符などを除く（multipart の見出しを壊さないように） */
        fun safeName(name: String): String =
            name.replace(Regex("[\\r\\n\"\\\\/]"), "_").trim().ifEmpty { "image.jpg" }

        /**
         * 送り先を「http(s)://ホスト[:ポート]」に整える。LAN（10/8・172.16/12・192.168/16）、
         * Tailscale（100.64/10・*.ts.net）、localhost 以外は空文字（送らない）。
         */
        fun normalizeServer(raw: String?): String {
            val u = runCatching { Uri.parse(raw ?: return "") }.getOrNull() ?: return ""
            val scheme = u.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return ""
            val host = u.host?.lowercase() ?: return ""
            if (!isLocalHost(host)) return ""
            val port = if (u.port > 0) ":${u.port}" else ""
            return "$scheme://$host$port"
        }

        fun isLocalHost(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".ts.net")) return true
            val p = host.split(".")
            if (p.size != 4) return false
            val n = p.map { it.toIntOrNull() ?: return false }
            if (n.any { it !in 0..255 }) return false
            return n[0] == 10 || n[0] == 127 ||
                (n[0] == 192 && n[1] == 168) ||
                (n[0] == 172 && n[1] in 16..31) ||
                (n[0] == 100 && n[1] in 64..127)
        }
    }
}
