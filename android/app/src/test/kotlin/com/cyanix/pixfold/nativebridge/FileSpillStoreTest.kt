package com.cyanix.pixfold.nativebridge

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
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

    @Test
    fun `cleanupAll removes only files created by this store`() {
        val directory = tempFolder.newFolder()
        val store = FileSpillStore(directory)
        val otherStoreActiveFile = File(directory, "cbzmeta-active.bin").apply {
            writeText("active")
        }

        store.cleanupAll()

        assertTrue(
            otherStoreActiveFile.exists(),
            "cleanupAll 不能清理其他 FileSpillStore 实例仍在使用的文件",
        )
    }

    @Test
    fun `read returns zero at end of file`() {
        val directory = tempFolder.newFolder()
        val store = FileSpillStore(directory)
        val slot = store.create()!!
        try {
            slot.write(byteArrayOf(1, 2, 3))
            slot.finishWrite()
            val buffer = ByteArray(8)

            assertEquals(3, slot.read(buffer))
            assertEquals(0, slot.read(buffer), "读到末尾后必须返回 0，而不是 -1")
        } finally {
            slot.discard()
        }
    }
}
