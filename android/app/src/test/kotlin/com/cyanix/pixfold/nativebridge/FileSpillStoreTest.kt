package com.cyanix.pixfold.nativebridge

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FileSpillStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `cleanupStale removes only spill files left by previous runs`() {
        val directory = tempFolder.newFolder()
        val stale = File(directory, "cbzmeta-123.bin").apply { writeText("stale") }
        val unrelated = File(directory, "keep.bin").apply { writeText("keep") }

        FileSpillStore.cleanupStale(directory)

        assertFalse(stale.exists(), "历史 spill 文件应被清理")
        assertTrue(unrelated.exists(), "非 spill 文件不能被误删")
    }
}
