package com.cyanix.pixfold.data.saf

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log

private const val TAG = "SafFolderOpener"

private const val OPEN_FOLDER_FLAGS =
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK

/**
 * 构造「在文件管理器中打开工作区目录」的候选 Intent 列表（按优先级排序）。
 *
 * - 合法 SAF tree URI：先用 `getTreeDocumentId` + `buildDocumentUriUsingTree` 构造目录 document URI：
 *   1. 首选显式指定 [DocumentsContract.Document.MIME_TYPE_DIR]，命中系统「文件」应用与多数管理器；
 *   2. 回退不设 MIME 类型，兼容部分只匹配 URI scheme 的第三方文件管理器。
 * - 非法或异常 URI（`getTreeDocumentId` / `buildDocumentUriUsingTree` 抛 [IllegalArgumentException]
 *   或其他异常，或 docId 为空）：安全降级为单条不带 MIME 的 `ACTION_VIEW(treeUri)` Intent，绝不崩溃。
 * - 空 URI（[Uri.EMPTY] 或空白字符串）：返回空列表，避免发出无目标的 Intent。
 */
fun buildOpenFolderIntents(treeUri: Uri): List<Intent> {
    if (treeUri == Uri.EMPTY || treeUri.toString().isBlank()) return emptyList()

    val docUri = try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        if (docId.isBlank()) {
            null
        } else {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        }
    } catch (e: Exception) {
        Log.w(TAG, "无法从 treeUri 解析目录 documentId，降级为原始 URI: $treeUri", e)
        null
    }

    return if (docUri != null) {
        listOf(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                .addFlags(OPEN_FOLDER_FLAGS),
            Intent(Intent.ACTION_VIEW, docUri)
                .addFlags(OPEN_FOLDER_FLAGS),
        )
    } else {
        listOf(
            Intent(Intent.ACTION_VIEW, treeUri)
                .addFlags(OPEN_FOLDER_FLAGS),
        )
    }
}

/**
 * 尝试在系统或第三方文件管理器中打开 [treeUri] 对应的工作区目录。
 *
 * 逐个尝试 [buildOpenFolderIntents] 返回的候选 Intent，首个成功返回 `true`。
 * 捕获 [ActivityNotFoundException]、[SecurityException] 及其他 [Exception] 后继续回退；
 * 全部失败或候选列表为空时返回 `false`，绝不崩溃。
 */
fun openWorkspaceInFileManager(context: Context, treeUri: Uri): Boolean {
    val intents = buildOpenFolderIntents(treeUri)
    for (intent in intents) {
        try {
            context.startActivity(intent)
            return true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "无可用文件管理器处理 Intent: type=${intent.type}, data=${intent.data}", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "打开文件管理器权限被拒: type=${intent.type}, data=${intent.data}", e)
        } catch (e: Exception) {
            Log.w(TAG, "打开文件管理器失败: type=${intent.type}, data=${intent.data}", e)
        }
    }
    return false
}
