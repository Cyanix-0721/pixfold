package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import kotlin.test.Test
import kotlin.test.assertEquals

class CollectionWorkbenchStateTest {

    private fun cbzItem(id: String) = SourceItem(
        id = id,
        collectionId = id,
        dir = "",
        baseName = "book",
        ext = "cbz",
        sizeBytes = 1024L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = 0,
        uri = "content://doc/$id",
    )

    @Test
    fun `工作台枚举包含页面信息交付与两种终点`() {
        assertEquals(
            listOf(WorkbenchTab.Pages, WorkbenchTab.Info, WorkbenchTab.Delivery),
            WorkbenchTab.entries,
        )
        assertEquals(
            listOf(DeliveryEndpoint.OrganizeToFolder, DeliveryEndpoint.PackToCbz),
            DeliveryEndpoint.entries,
        )
    }

    @Test
    fun `根级散图文件夹默认整理到文件夹`() {
        val loose = ImageCollection(
            id = "download-2024-10",
            name = "download-2024-10",
            rootDirName = "download-2024-10",
            images = emptyList(),
        )
        assertEquals(DeliveryEndpoint.OrganizeToFolder, defaultDeliveryEndpointFor(loose))
    }

    @Test
    fun `系列内目录与已打包 CBZ 默认打包成 CBZ`() {
        val inSeries = ImageCollection(
            id = "系列A/第01卷",
            name = "第01卷",
            rootDirName = "第01卷",
            images = emptyList(),
            seriesKey = "系列A",
            seriesName = "系列A",
        )
        val packed = ImageCollection(
            id = "book.cbz",
            name = "book",
            rootDirName = "book",
            images = emptyList(),
            packedCbz = cbzItem("book.cbz"),
        )
        assertEquals(DeliveryEndpoint.PackToCbz, defaultDeliveryEndpointFor(inSeries))
        assertEquals(DeliveryEndpoint.PackToCbz, defaultDeliveryEndpointFor(packed))
    }

    @Test
    fun `根级 ZIP 归档默认打包成 CBZ`() {
        val zip = ImageCollection(
            id = "raw.zip",
            name = "raw",
            rootDirName = "raw",
            images = emptyList(),
            sourceZip = SourceItem(
                id = "raw.zip",
                collectionId = "raw.zip",
                dir = "",
                baseName = "raw",
                ext = "zip",
                sizeBytes = 2048L,
                modifiedEpochMillis = 0L,
                createdEpochMillis = null,
                seed = 1,
                uri = "content://doc/raw.zip",
            ),
        )
        assertEquals(DeliveryEndpoint.PackToCbz, defaultDeliveryEndpointFor(zip))
    }
}
