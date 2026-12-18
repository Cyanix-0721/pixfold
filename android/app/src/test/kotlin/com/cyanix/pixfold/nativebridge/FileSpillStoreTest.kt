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
        var deleteAllowed = false
        val store = FileSpillStore(directory) { file ->
            deleteAllowed && file.delete()
        }
        val otherStoreActiveFile = File(directory, "cbzmeta-active.bin").apply {
            writeText("active")
        }
        val slot = store.create()!!
        val ownFile = directory.listFiles()!!.single { it != otherStoreActiveFile }
        slot.write(byteArrayOf(1))
        slot.finishWrite()
        slot.discard()

        assertTrue(ownFile.exists(), "删除失败后本 store 的残留文件应保留")
        deleteAllowed = true
        store.cleanupAll()

        assertFalse(ownFile.exists(), "cleanupAll 必须清理本 store 的残留文件")
        assertTrue(
            otherStoreActiveFile.exists(),
            "cleanupAll 不能清理其他 FileSpillStore 实例仍在使用的文件",
        )
    }

    @Test
    fun `failed discard keeps the spill file registered for cleanupAll`() {
        val directory = tempFolder.newFolder()
        var deleteAllowed = false
        var deleteCalls = 0
        val store = FileSpillStore(directory) { file ->
            deleteCalls += 1
            deleteAllowed && file.delete()
        }
        val slot = store.create()!!
        val spillFile = directory.listFiles()!!.single()

        slot.write(byteArrayOf(1, 2, 3))
        slot.finishWrite()
        slot.discard()

        assertTrue(spillFile.exists(), "删除失败时文件仍在磁盘上")
        assertEquals(1, deleteCalls)
        deleteAllowed = true
        store.cleanupAll()
        assertFalse(spillFile.exists(), "cleanupAll 应重试删除此前删除失败的槽位文件")
        assertEquals(2, deleteCalls)

        store.cleanupAll()
        assertEquals(2, deleteCalls, "登记列表清空后再次 cleanupAll 不应重复尝试删除")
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
