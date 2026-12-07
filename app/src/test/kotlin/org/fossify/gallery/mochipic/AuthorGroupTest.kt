package org.fossify.gallery.mochipic

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthorGroupTest {

    @Test
    fun markerRoundTrip() {
        val text = AuthorGroup.markerText(listOf("1巻", "2巻", "番外編"))
        assertEquals("# MochiPic group\n1巻\n2巻\n番外編\n", text)
        assertEquals(listOf("1巻", "2巻", "番外編"), AuthorGroup.parseMarker(text))
    }

    @Test
    fun markerIgnoresCommentsBlankLinesBomAndDuplicates() {
        val text = "﻿# MochiPic group\r\n\r\n 2巻 \r\n# memo\r\n1巻\r\n2巻\r\n"
        assertEquals(listOf("2巻", "1巻"), AuthorGroup.parseMarker(text))
    }

    @Test
    fun volumesWithoutSavedOrderUseNaturalOrder() {
        val names = listOf("10巻", "2巻", "1巻", "番外編")
        assertEquals(listOf("1巻", "2巻", "10巻", "番外編"), AuthorGroup.orderVolumes(names, emptyList()))
    }

    @Test
    fun savedOrderFirstThenNewVolumesAtTheEnd() {
        val names = listOf("1巻", "2巻", "3巻", "10巻", "番外編")
        val saved = listOf("番外編", "2巻", "1巻", "消えた巻")
        assertEquals(listOf("番外編", "2巻", "1巻", "3巻", "10巻"), AuthorGroup.orderVolumes(names, saved))
    }

    @Test
    fun savedOrderIgnoresCase() {
        assertEquals(listOf("Vol2", "vol1"), AuthorGroup.orderVolumes(listOf("vol1", "Vol2"), listOf("vol2", "VOL1")))
    }

    @Test
    fun displayNamePrefixesVolumeName() {
        val g = "/storage/emulated/0/Pictures/作者A"
        assertEquals("1巻_001.jpg", AuthorGroup.displayName(g, "$g/1巻/001.jpg"))
        assertEquals("2巻_150.jpg", AuthorGroup.displayName("$g/", "$g/2巻/150.jpg"))
        assertEquals("cover.jpg", AuthorGroup.displayName(g, "$g/cover.jpg"))
        assertEquals("x.jpg", AuthorGroup.displayName(g, "/storage/emulated/0/Other/x.jpg"))
    }

    private fun dir(path: String, count: Int) =
        org.fossify.gallery.models.Directory(null, path, "$path/1.jpg", java.io.File(path).name, count, 0L, 0L, 0L, 0, 1, "")

    /** 2026-12-07 (v0.1.14): 一覧の表示（cachedOnly）は、分かっている結果だけでまとめる。確かめるのは refresh（親フォルダだけ）。 */
    @Test
    fun cachedOnlyCollapseUsesRefreshedResults() {
        val root = java.nio.file.Files.createTempDirectory("mochigroup").toFile()
        try {
            val author = java.io.File(root, "作者A").apply { mkdirs() }
            java.io.File(author, "1巻").mkdirs()
            java.io.File(author, "2巻").mkdirs()
            java.io.File(author, ".mochigroup").writeText("# MochiPic group\n1巻\n2巻\n")
            AuthorGroup.forgetAll()
            val dirs = listOf(dir("${author.path}/2巻", 3), dir("${author.path}/1巻", 2))

            // まだ確かめていない: まとめない（ファイルも調べない）
            assertEquals(2, AuthorGroup.collapse(dirs, cachedOnly = true).size)

            assertEquals(true, AuthorGroup.refresh(dirs))      // 親（作者A）を確かめてグループと分かった
            assertEquals(false, AuthorGroup.refresh(dirs))     // 2 回目は変化なし
            val collapsed = AuthorGroup.collapse(dirs, cachedOnly = true)
            assertEquals(1, collapsed.size)
            assertEquals(author.path, collapsed[0].path)
            assertEquals(5, collapsed[0].mediaCnt)
            assertEquals("${author.path}/1巻/1.jpg", collapsed[0].tmb)   // 目印ファイルの順（1巻が先）

            // 目印ファイルを消すと、refresh で外れる
            java.io.File(author, ".mochigroup").delete()
            assertEquals(true, AuthorGroup.refresh(dirs))
            assertEquals(2, AuthorGroup.collapse(dirs, cachedOnly = true).size)
        } finally {
            AuthorGroup.forgetAll()
            root.deleteRecursively()
        }
    }

    /** 保存の形（起動直後にファイルを調べずに使う一覧）。 */
    @Test
    fun savedGroupsRoundTrip() {
        val text = "/sdcard/作者A\t1巻\u001F2巻\n/sdcard/作者B\t"
        val decoded = AuthorGroup.decodeSaved(text)
        assertEquals(listOf("/sdcard/作者A" to listOf("1巻", "2巻"), "/sdcard/作者B" to emptyList<String>()), decoded)
        assertEquals(emptyList<Pair<String, List<String>>>(), AuthorGroup.decodeSaved(""))
    }
}
