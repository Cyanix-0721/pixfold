package com.cyanix.pixfold.data.saf

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SafFolderOpenerTest {

    private lateinit var baseContext: Context

    private companion object {
        const val EXPECTED_FLAGS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
        val VALID_TREE_URI: Uri =
            "content://com.android.externalstorage.documents/tree/primary%3AComics".toUri()
        val INVALID_TREE_URI: Uri = "content://not-a-tree/folder".toUri()
    }

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `合法 treeUri 构造首选目录 MIME 与无 MIME 回退双 Intent`() {
        val expectedDocUri = DocumentsContract.buildDocumentUriUsingTree(
            VALID_TREE_URI,
            DocumentsContract.getTreeDocumentId(VALID_TREE_URI),
        )
        assertNotEquals(VALID_TREE_URI, expectedDocUri)
        assertTrue(expectedDocUri.toString().contains("/document/"))

        val intents = buildOpenFolderIntents(VALID_TREE_URI)

        assertEquals(2, intents.size)
        val primary = intents[0]
        assertEquals(Intent.ACTION_VIEW, primary.action)
        assertEquals(expectedDocUri, primary.data)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, primary.type)
        assertEquals(EXPECTED_FLAGS, primary.flags)

        val fallback = intents[1]
        assertEquals(Intent.ACTION_VIEW, fallback.action)
        assertEquals(expectedDocUri, fallback.data)
        assertNull(fallback.type)
        assertEquals(EXPECTED_FLAGS, fallback.flags)
    }

    @Test
    fun `非法非 tree URI 安全降级为单条无 MIME Intent`() {
        val intents = buildOpenFolderIntents(INVALID_TREE_URI)

        assertEquals(1, intents.size)
        val fallback = intents[0]
        assertEquals(Intent.ACTION_VIEW, fallback.action)
        assertEquals(INVALID_TREE_URI, fallback.data)
        assertNull(fallback.type)
        assertEquals(EXPECTED_FLAGS, fallback.flags)
    }

    @Test
    fun `空或空白 URI 返回空候选列表`() {
        assertTrue(buildOpenFolderIntents(Uri.EMPTY).isEmpty())
        assertTrue(buildOpenFolderIntents("   ".toUri()).isEmpty())
    }

    @Test
    fun `首个 Intent 成功时直接返回 true 且不再触发回退`() {
        val context = RecordingContext(baseContext) { _, _ -> }

        val opened = openWorkspaceInFileManager(context, VALID_TREE_URI)

        assertTrue(opened)
        assertEquals(1, context.launched.size)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, context.launched[0].type)
    }

    @Test
    fun `首个抛 ActivityNotFoundException 时回退第二个并成功`() {
        val context = RecordingContext(baseContext) { index, _ ->
            if (index == 0) throw ActivityNotFoundException("no dir handler")
        }

        val opened = openWorkspaceInFileManager(context, VALID_TREE_URI)

        assertTrue(opened)
        assertEquals(2, context.launched.size)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, context.launched[0].type)
        assertNull(context.launched[1].type)
    }

    @Test
    fun `首个抛 SecurityException 时回退第二个并成功`() {
        val context = RecordingContext(baseContext) { index, _ ->
            if (index == 0) throw SecurityException("permission denied")
        }

        val opened = openWorkspaceInFileManager(context, VALID_TREE_URI)

        assertTrue(opened)
        assertEquals(2, context.launched.size)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, context.launched[0].type)
        assertNull(context.launched[1].type)
    }

    @Test
    fun `全部候选 Intent 失败时返回 false 且不崩溃`() {
        val notFoundContext = RecordingContext(baseContext) { _, _ ->
            throw ActivityNotFoundException("no handler")
        }
        assertFalse(openWorkspaceInFileManager(notFoundContext, VALID_TREE_URI))
        assertEquals(2, notFoundContext.launched.size)

        val mixedFailureContext = RecordingContext(baseContext) { index, _ ->
            if (index == 0) {
                throw SecurityException("denied")
            } else {
                throw IllegalStateException("unexpected failure")
            }
        }
        assertFalse(openWorkspaceInFileManager(mixedFailureContext, VALID_TREE_URI))
        assertEquals(2, mixedFailureContext.launched.size)
    }

    @Test
    fun `非法 URI 与空 URI 调用 openWorkspaceInFileManager 均安全处理`() {
        val okContext = RecordingContext(baseContext) { _, _ -> }
        assertTrue(openWorkspaceInFileManager(okContext, INVALID_TREE_URI))
        assertEquals(1, okContext.launched.size)
        assertEquals(INVALID_TREE_URI, okContext.launched[0].data)
        assertNull(okContext.launched[0].type)

        val failContext = RecordingContext(baseContext) { _, _ ->
            throw ActivityNotFoundException("no handler")
        }
        assertFalse(openWorkspaceInFileManager(failContext, INVALID_TREE_URI))
        assertEquals(1, failContext.launched.size)

        val emptyContext = RecordingContext(baseContext) { _, _ -> }
        assertFalse(openWorkspaceInFileManager(emptyContext, Uri.EMPTY))
        assertTrue(emptyContext.launched.isEmpty())
    }

    private class RecordingContext(
        base: Context,
        private val onStart: (attemptIndex: Int, intent: Intent) -> Unit,
    ) : ContextWrapper(base) {
        val launched = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            val index = launched.size
            launched += intent
            onStart(index, intent)
        }
    }
}
