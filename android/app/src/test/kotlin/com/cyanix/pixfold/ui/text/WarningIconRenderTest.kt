package com.cyanix.pixfold.ui.text

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/**
 * 三角形警示图标(`ic_warning_triangle`)的**真实可绘制性**守护
 * (2026-10-05 用户要求把 `⚠️` emoji 换成矢量图后补；
 * 2026-12-25 全站统一升级为官方 Material Symbols Rounded 线框版 `warning_24px.xml`)。
 *
 * 与 [com.cyanix.pixfold.ui.organize.ExclamationIconRenderTest] 同一教训:
 * 语义层断言「节点存在」**不等于**「图标看得见」,更不等于「图标长得对」。
 * 矢量资源的以下两类错误都能骗过语义测试:
 *  1. 图形被画到画布外(负坐标 / `viewportWidth` 不符)-> **零像素**;
 *  2. 内三角挖空或感叹号子路径异常 -> 退化成实心三角或丢失感叹号。
 *
 * `warning_24px.xml` 视口为 960×960:
 *  - 外三角:顶点 `(480,120)`,底边 `y=840`,左右底角 `(75,780..109,840)` / `(885,780..851,840)`;
 *  - 内空三角:`(480,240)-(178,760)-(782,760)`;
 *  - 感叹号竖笔:`x∈[440,520], y∈[400,600]`;
 *  - 感叹号圆点:中心 `(480,680)`,半径 `40`(`y∈[640,720]`)。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WarningIconRenderTest {

    private companion object {
        const val SIZE = 96
        const val VIEWPORT = 960
    }

    private fun render(resId: Int): Bitmap {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val d = ContextCompat.getDrawable(ctx, resId)
            ?: throw AssertionError("资源无法加载: $resId")
        d.setBounds(0, 0, SIZE, SIZE)
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)
        d.draw(canvas)
        return bmp
    }

    /** 取 960×960 设计坐标 `(vx, vy)` 映射到 96×96 位图后的像素是否非透明。 */
    private fun opaque(bmp: Bitmap, vx: Int, vy: Int): Boolean {
        val px = (vx * SIZE / VIEWPORT).coerceIn(0, SIZE - 1)
        val py = (vy * SIZE / VIEWPORT).coerceIn(0, SIZE - 1)
        return Color.alpha(bmp.getPixel(px, py)) > 0
    }

    @Test
    fun `icon actually paints pixels`() {
        val bmp = render(R.drawable.ic_warning_triangle)
        var n = 0
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                if (Color.alpha(bmp.getPixel(x, y)) > 0) n++
            }
        }
        // 线框三角 + 感叹号竖笔与圆点。若画到画布外或 viewport 不符,这里会接近 0。
        assertTrue(n > 800, "三角形警示图标只画了 $n 个非透明像素 —— 过少说明图形不可见")
    }

    @Test
    fun `the triangle has an outlined stroke and is empty outside`() {
        val bmp = render(R.drawable.ic_warning_triangle)

        // 外三角**描边**:顶边、底边、左右两腰 —— 挡住「整个三角没画出来」
        assertTrue(opaque(bmp, 480, 180), "三角顶部描边 (480,180) 应为实心")
        assertTrue(opaque(bmp, 300, 480), "三角左腰描边 (300,480) 应为实心")
        assertTrue(opaque(bmp, 660, 480), "三角右腰描边 (660,480) 应为实心")
        assertTrue(opaque(bmp, 480, 800), "三角底边描边 (480,800) 应为实心")

        // 三角**体外**:顶点上方、左右斜边之外 —— 挡住「画成矩形 / 整块填满」
        assertTrue(!opaque(bmp, 480, 40), "顶点之上 (480,40) 应为透明")
        assertTrue(!opaque(bmp, 200, 200), "左上斜边之外 (200,200) 应为透明")
        assertTrue(!opaque(bmp, 80, 480), "三角左侧外部 (80,480) 应为透明")
        assertTrue(!opaque(bmp, 880, 480), "三角右侧外部 (880,480) 应为透明")

        // 三角**内部镂空区**(两腰与中轴感叹号之间)-> 透明,确认是线框而非实心三角
        assertTrue(!opaque(bmp, 380, 480), "三角内左侧镂空区 (380,480) 应为透明")
        assertTrue(!opaque(bmp, 580, 480), "三角内右侧镂空区 (580,480) 应为透明")
        assertTrue(!opaque(bmp, 320, 680), "三角内左下镂空区 (320,680) 应为透明")
        assertTrue(!opaque(bmp, 640, 680), "三角内右下镂空区 (640,680) 应为透明")
    }

    @Test
    fun `the exclamation mark is drawn inside the outlined triangle`() {
        val bmp = render(R.drawable.ic_warning_triangle)

        // 感叹号**竖笔**中段(x∈[440,520] y∈[400,600])-> 实心
        assertTrue(
            opaque(bmp, 480, 500),
            "感叹号竖笔处 (480,500) 应为实心 —— 否则说明线框三角内感叹号缺失",
        )

        // 感叹号**圆点**中段(圆心 (480,680), r=40)-> 实心
        assertTrue(
            opaque(bmp, 480, 680),
            "感叹号圆点处 (480,680) 应为实心",
        )

        // 竖笔与圆点**之间**的间隔(y∈(600,640))-> 透明,
        // 否则竖笔与圆点连成一根长条,图标不成感叹号。
        assertTrue(
            !opaque(bmp, 480, 620),
            "感叹号竖笔与圆点之间 (480,620) 应为透明 —— 二者不该连成一条",
        )
    }
}
