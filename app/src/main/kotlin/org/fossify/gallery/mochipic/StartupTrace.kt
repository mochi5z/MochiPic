package org.fossify.gallery.mochipic

import android.content.Context
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * MochiPic: 起動してからアルバム一覧が出るまでの段階ごとの時間を記録する（2026-12-07、v0.1.14）。
 * アプリを開いた（MainActivity.onCreate）ときに [start]、各段階の終わりで [mark]、読み込みが終わったら [finish]。
 * 記録は直近の 1 回分だけ保存し、設定の「読み込みの記録」で見られる。
 * 開いてから [LIMIT_MS] を過ぎた段階や、[finish] の後の段階は記録しない（その後の読み直しは起動の時間ではないため）。
 */
object StartupTrace {
    private const val LIMIT_MS = 120_000L

    private class Step(val name: String, val atMs: Long, val thread: String)

    @Volatile
    private var startAt = 0L

    @Volatile
    private var active = false
    private var startedText = ""
    private val steps = ArrayList<Step>()
    private var appContext: Context? = null

    fun start(context: Context) {
        synchronized(steps) {
            appContext = context.applicationContext
            startAt = SystemClock.uptimeMillis()
            startedText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            steps.clear()
            active = true
        }
    }

    /** 段階の終わり。同じ名前が何度来ても、最初の 1 回だけ記録する。 */
    fun mark(name: String) {
        if (!active) return
        synchronized(steps) {
            val elapsed = SystemClock.uptimeMillis() - startAt
            if (!active || elapsed > LIMIT_MS) {
                active = false
                return
            }
            if (steps.any { it.name == name }) return
            val main = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
            steps.add(Step(name, elapsed, if (main) "画面" else "裏"))
        }
    }

    /** 読み込みの終わり。記録を保存して止める。 */
    fun finish(name: String = "完了") {
        if (!active) return
        mark(name)
        val text: String
        val context: Context
        synchronized(steps) {
            active = false
            context = appContext ?: return
            text = encode(startedText, steps.map { Triple(it.name, it.atMs, it.thread) })
        }
        try {
            context.mochiPrefs.lastStartupTrace = text
        } catch (ignored: Exception) {
        }
    }

    /** 保存の形: 1 行目は開いた日時、2 行目から「段階 TAB 開いてからのミリ秒 TAB スレッド」。 */
    fun encode(started: String, steps: List<Triple<String, Long, String>>): String =
        (listOf(started) + steps.map { "${it.first}\t${it.second}\t${it.third}" }).joinToString("\n")

    /** 設定画面に出す文章。各段階の時刻と、前の段階からかかった時間。記録が無ければ null。 */
    fun describe(text: String): String? {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return null
        val sb = StringBuilder("開いた日時: ${lines[0]}\n")
        var prev = 0L
        for (line in lines.drop(1)) {
            val parts = line.split('\t')
            val ms = parts.getOrNull(1)?.toLongOrNull() ?: continue
            sb.append(String.format(Locale.ROOT, "%6.2f 秒  %s（+%.2f 秒、%s）\n", ms / 1000.0, parts[0], (ms - prev) / 1000.0, parts.getOrNull(2) ?: ""))
            prev = ms
        }
        return sb.toString().trimEnd()
    }

    /** 設定の項目の下に出す一言（例: 「一覧を表示 0.42 秒・完了 3.10 秒」）。 */
    fun summary(text: String): String? {
        val lines = text.lines().filter { it.isNotBlank() }.drop(1)
        if (lines.isEmpty()) return null
        fun find(name: String) = lines.map { it.split('\t') }.firstOrNull { it[0] == name }?.getOrNull(1)?.toLongOrNull()
        val shown = find("一覧を表示")
        val done = lines.last().split('\t').getOrNull(1)?.toLongOrNull()
        return listOfNotNull(
            shown?.let { String.format(Locale.ROOT, "一覧を表示 %.2f 秒", it / 1000.0) },
            done?.let { String.format(Locale.ROOT, "読み込み完了 %.2f 秒", it / 1000.0) },
        ).joinToString("・").ifEmpty { null }
    }
}
