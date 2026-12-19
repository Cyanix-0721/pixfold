package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection

/**
 * 图集工作台三段页签。
 */
enum class WorkbenchTab {
    Pages,
    Info,
    Delivery,
}

/**
 * 图集的两种交付终点：整理到文件夹（原地改名）或打包成 CBZ。
 */
enum class DeliveryEndpoint {
    OrganizeToFolder,
    PackToCbz,
}

/**
 * 根据集合来源与系列归属给出默认交付终点（建议 ≠ 事实，用户可随时切换）。
 */
fun defaultDeliveryEndpointFor(collection: ImageCollection): DeliveryEndpoint =
    if (collection.isPackedCbz || collection.isZipArchive || collection.seriesKey.isNotEmpty()) {
        DeliveryEndpoint.PackToCbz
    } else {
        DeliveryEndpoint.OrganizeToFolder
    }
