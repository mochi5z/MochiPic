package org.fossify.gallery.mochipic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-07 (v0.1.14): 起動時間の記録と、.nomedia の差分更新で使う状態の読み取り。 */
class LoadTraceTest {

    @Test
    fun stampParsingKeepsColonsInVersion() {
        val m = LoadCache.parseStamp("external_primary:35:abc:1200,1234-ABCD:v1:7")!!
        assertEquals("35:abc" to 1200L, m["external_primary"])
        assertEquals("v1" to 7L, m["1234-ABCD"])
        assertNull(LoadCache.parseStamp("broken"))
    }

    @Test
    fun traceSummaryAndDescription() {
        val text = StartupTrace.encode(
            "2026-12-07 23:30:00",
            listOf(Triple("データベースを読む（10 フォルダ）", 120L, "裏"), Triple("一覧を表示", 450L, "画面"), Triple("完了（高速方式）", 3100L, "裏")),
        )
        assertEquals("一覧を表示 0.45 秒・読み込み完了 3.10 秒", StartupTrace.summary(text))
        val d = StartupTrace.describe(text)!!
        assert(d.startsWith("開いた日時: 2026-12-07 23:30:00"))
        assert(d.contains("一覧を表示（+0.33 秒、画面）"))
        assertNull(StartupTrace.describe(""))
    }
}
