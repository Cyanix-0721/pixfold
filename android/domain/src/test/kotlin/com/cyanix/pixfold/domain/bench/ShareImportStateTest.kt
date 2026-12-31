package com.cyanix.pixfold.domain.bench

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareImportStateTest {

    @Test
    fun classifySharedItem_prefers_cbz_extension_under_wildcard_and_zip_mime() {
        assertEquals(SharedItemKind.Cbz, classifySharedItem("vol01.CBZ", "*/*"))
        assertEquals(SharedItemKind.Cbz, classifySharedItem("vol02.cbz", "application/zip"))
        assertEquals(SharedItemKind.Cbz, classifySharedItem("vol03.cbz", null))
    }

    @Test
    fun classifySharedItem_detects_zip_and_mime_fallbacks() {
        assertEquals(SharedItemKind.Zip, classifySharedItem("chapter.zip", "*/*"))
        assertEquals(SharedItemKind.Zip, classifySharedItem("noext", "application/zip"))
        assertEquals(SharedItemKind.Zip, classifySharedItem("noext", "application/x-zip-compressed"))
        assertEquals(SharedItemKind.Cbz, classifySharedItem("noext", "application/vnd.comicbook+zip"))
        assertEquals(SharedItemKind.Cbz, classifySharedItem("noext", "application/x-cbz"))
    }

    @Test
    fun classifySharedItem_detects_supported_images_and_rejects_svg_and_docs() {
        assertEquals(SharedItemKind.Image, classifySharedItem("001.jpg", "application/octet-stream"))
        assertEquals(SharedItemKind.Image, classifySharedItem("002.WEBP", null))
        assertEquals(SharedItemKind.Image, classifySharedItem("blob", "image/png; charset=utf-8"))
        assertEquals(SharedItemKind.Unsupported, classifySharedItem("vector.svg", "image/svg+xml"))
        assertEquals(SharedItemKind.Unsupported, classifySharedItem("notes.pdf", "application/pdf"))
        assertEquals(SharedItemKind.Unsupported, classifySharedItem("readme.txt", "text/plain"))
    }

    @Test
    fun buildShareImportPlan_routes_single_cbz_directly_to_workbench() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/a.cbz", "海辺の記録 01.cbz", "*/*", 1024L),
            ),
            sourceAppLabel = "QQ",
            batchId = "b1",
        )
        val direct = assertIs<ShareImportPlan.DirectArchiveWorkbench>(plan)
        assertEquals("share:b1:arc-0", direct.collection.id)
        assertEquals("海辺の記録 01", direct.collection.name)
        assertTrue(direct.collection.isPackedCbz)
        assertNotNull(direct.collection.packedCbz)
        assertNull(direct.collection.sourceZip)
        assertEquals("QQ", direct.source.sourceAppLabel)
        assertEquals(0, direct.source.ignoredCount)
        assertTrue(direct.source.isTemporaryCopy)
    }

    @Test
    fun buildShareImportPlan_routes_single_zip_as_sourceZip_archive() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/b.zip", "scan.zip", "application/zip", 2048L),
            ),
            sourceAppLabel = "  ",
            batchId = "b2",
        )
        val direct = assertIs<ShareImportPlan.DirectArchiveWorkbench>(plan)
        assertTrue(direct.collection.isZipArchive)
        assertNotNull(direct.collection.sourceZip)
        assertNull(direct.collection.packedCbz)
        assertNull(direct.source.sourceAppLabel)
    }

    @Test
    fun buildShareImportPlan_routes_multiple_archives_to_picker() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/1.cbz", "book1.cbz", "application/vnd.comicbook+zip", 10L),
                SharedIncomingItem("file:///cache/2.zip", "book2.zip", "application/zip", 20L),
                SharedIncomingItem("file:///cache/3.cbz", "book3.cbz", "*/*", 30L),
            ),
            sourceAppLabel = "WeChat",
            batchId = "b3",
        )
        val multi = assertIs<ShareImportPlan.MultiArchivePicker>(plan)
        assertEquals(3, multi.collections.size)
        assertTrue(multi.collections[0].isPackedCbz)
        assertTrue(multi.collections[1].isZipArchive)
        assertTrue(multi.collections[2].isPackedCbz)
        assertEquals(0, multi.source.ignoredCount)
    }

    @Test
    fun buildShareImportPlan_groups_multiple_images_and_counts_ignored_unsupported() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/p1.jpg", "page1.jpg", "image/jpeg", 100L),
                SharedIncomingItem("file:///cache/p2", "blob", "image/png", 200L),
                SharedIncomingItem("file:///cache/doc.txt", "doc.txt", "text/plain", 50L),
            ),
            sourceAppLabel = "Gallery",
            batchId = "b4",
            looseCollectionName = "Shared images",
        )
        val loose = assertIs<ShareImportPlan.LooseImagesWorkbench>(plan)
        assertEquals("Shared images", loose.collection.name)
        assertEquals(2, loose.collection.images.size)
        assertEquals("jpg", loose.collection.images[0].ext)
        assertEquals("png", loose.collection.images[1].ext)
        assertEquals(1, loose.source.ignoredCount)
    }

    @Test
    fun buildShareImportPlan_mixed_archive_and_images_prioritizes_archive_and_counts_ignored() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/v.cbz", "vol.cbz", "*/*", 500L),
                SharedIncomingItem("file:///cache/p.jpg", "p.jpg", "image/jpeg", 100L),
                SharedIncomingItem("file:///cache/x.pdf", "x.pdf", "application/pdf", 300L),
            ),
            batchId = "b5",
        )
        val direct = assertIs<ShareImportPlan.DirectArchiveWorkbench>(plan)
        assertEquals(2, direct.source.ignoredCount)
    }

    @Test
    fun buildShareImportPlan_all_unsupported_or_empty_returns_unsupported_payload() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/a.pdf", "a.pdf", "application/pdf", 10L),
                SharedIncomingItem("file:///cache/b.txt", "b.txt", "text/plain", 20L),
            ),
            sourceAppLabel = "Files",
        )
        val unsupported = assertIs<ShareImportPlan.UnsupportedPayload>(plan)
        assertEquals(2, unsupported.rejectedCount)
        assertEquals(2, unsupported.source.ignoredCount)
        assertEquals("Files", unsupported.source.sourceAppLabel)

        val emptyPlan = buildShareImportPlan(emptyList())
        assertEquals(0, assertIs<ShareImportPlan.UnsupportedPayload>(emptyPlan).rejectedCount)
    }

    @Test
    fun buildShareImportPlan_covers_mime_ext_fallbacks_dotfile_and_exact_metadata() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/p1", ".hidden", "image/jpeg", 111L),
                SharedIncomingItem("file:///cache/p2", "trailing.", "image/webp", 222L),
                SharedIncomingItem("file:///cache/p3", "noext", "image/pjpeg", 333L),
                SharedIncomingItem("file:///cache/p4", "x.gif", "application/octet-stream", 444L),
                SharedIncomingItem("file:///cache/bad.txt", "bad.txt", "text/plain", 55L),
            ),
            sourceAppLabel = "ShareApp",
            batchId = "edge",
        )
        val loose = assertIs<ShareImportPlan.LooseImagesWorkbench>(plan)
        assertEquals(4, loose.collection.images.size)
        assertEquals(listOf("jpg", "webp", "jpg", "gif"), loose.collection.images.map { it.ext })
        assertEquals(listOf("file:///cache/p1", "file:///cache/p2", "file:///cache/p3", "file:///cache/p4"), loose.collection.images.map { it.uri })
        assertEquals(listOf(111L, 222L, 333L, 444L), loose.collection.images.map { it.sizeBytes })
        assertEquals(1, loose.source.ignoredCount)
        assertTrue(loose.source.isTemporaryCopy)

        val singleArc = buildShareImportPlan(
            items = listOf(SharedIncomingItem("file:///cache/a.cbz", "a.cbz", "*/*", 777L)),
            batchId = "s",
        ) as ShareImportPlan.DirectArchiveWorkbench
        assertEquals(777L, singleArc.collection.packedCbz?.sizeBytes)
        assertEquals("file:///cache/a.cbz", singleArc.collection.packedCbz?.uri)
        assertEquals("cbz", singleArc.collection.packedCbz?.ext)
    }

    @Test
    fun buildShareImportPlan_maps_extended_image_mimes_and_rejects_svg() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/1", "noext1", "image/avif", 10L),
                SharedIncomingItem("file:///cache/2", "noext2", "image/heic", 10L),
                SharedIncomingItem("file:///cache/3", "noext3", "image/heif", 10L),
                SharedIncomingItem("file:///cache/4", "noext4", "image/jxl", 10L),
                SharedIncomingItem("file:///cache/5", "noext5", "image/tiff", 10L),
                SharedIncomingItem("file:///cache/6", "noext6", "image/x-ms-bmp", 10L),
                SharedIncomingItem("file:///cache/7", "noext7", "image/jpeg", 10L),
                SharedIncomingItem("file:///cache/8", "noext8", "image/svg+xml", 10L),
            ),
            batchId = "mime-ext",
        )
        val loose = assertIs<ShareImportPlan.LooseImagesWorkbench>(plan)
        assertEquals(
            listOf("avif", "heic", "heif", "jxl", "tiff", "bmp", "jpg"),
            loose.collection.images.map { it.ext },
        )
        assertEquals(1, loose.source.ignoredCount)
    }

    @Test
    fun buildShareImportPlan_maps_remaining_image_mimes_and_flags_temporary_copy() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/p", "p", "image/png", 10L),
                SharedIncomingItem("file:///cache/w", "w", "image/webp", 10L),
                SharedIncomingItem("file:///cache/g", "g", "image/gif", 10L),
                SharedIncomingItem("file:///cache/b", "b", "image/bmp", 10L),
                SharedIncomingItem("file:///cache/j", "j", "image/x-jxl", 10L),
            ),
            batchId = "mime-all",
        )
        val loose = assertIs<ShareImportPlan.LooseImagesWorkbench>(plan)
        assertEquals(listOf("png", "webp", "gif", "bmp", "jxl"), loose.collection.images.map { it.ext })
        assertTrue(loose.source.isTemporaryCopy)
    }
}
