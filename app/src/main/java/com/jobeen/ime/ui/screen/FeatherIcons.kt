// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Feather 线形图标（v3 G6）：build-v3.py 与 build-voice-cmdpanel.py 的 ICONS
 * 里的 Feather path 原样转成 Compose ImageVector（24×24 viewport，
 * stroke 宽 1.8，圆头圆角）。line/polyline/polygon/path 按 Feather 语义
 * 逐段转成 pathData；circle/rect 按圆弧拼成 pathData（圆角矩形四角
 * 各一段 arcTo）；fill="currentColor" 的圆点（moreVertical、grip）
 * 用 fill 画，不走 stroke。
 *
 * 例外（报告里已写明）：home、fileText 不在上述两个生成器的 ICONS 里
 * （mockup 底栏只用了 ⌂/▤ 字符），此处按 Feather 原版同名图标的
 * 标准 path 补——与生成器里其余图标同一套 Feather 画法，可到
 * feathericons.com 核对 home / file-text。
 *
 * 画笔颜色写死黑：调用方用 Icon(imageVector, tint = …) 时 tint 会
 * 整体覆盖；不用 Material 图标替代。
 */
object FeatherIcons {

    // 注意：本工程 Compose 1.11 的向量 DSL 是 ImageVector.Builder.path
    // （PathBuilder），旧的 PathDataBuilder／pathData() 在此版本已不存在，
    // 不能按老写法调（已对 ui 1.11.4 的类核实过）。
    private fun strokeIcon(name: String, build: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = build,
            )
            .build()

    private fun fillIcon(name: String, build: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(
                fill = SolidColor(Color.Black),
                pathBuilder = build,
            )
            .build()

    /** 底栏：主页。Feather home。 */
    val home: ImageVector = strokeIcon("home") {
        moveTo(3f, 9f)
        lineTo(12f, 2f)
        lineTo(21f, 9f)
        lineTo(21f, 20f)
        arcTo(2f, 2f, 0f, false, true, 19f, 22f)
        lineTo(5f, 22f)
        arcTo(2f, 2f, 0f, false, true, 3f, 20f)
        close()
        moveTo(9f, 22f)
        lineTo(9f, 12f)
        lineTo(15f, 12f)
        lineTo(15f, 22f)
    }

    /** 底栏：文件。Feather file-text。 */
    val fileText: ImageVector = strokeIcon("file-text") {
        moveTo(14f, 2f)
        lineTo(6f, 2f)
        arcTo(2f, 2f, 0f, false, false, 4f, 4f)
        lineTo(4f, 20f)
        arcTo(2f, 2f, 0f, false, false, 6f, 22f)
        lineTo(18f, 22f)
        arcTo(2f, 2f, 0f, false, false, 20f, 20f)
        lineTo(20f, 8f)
        close()
        moveTo(14f, 2f)
        lineTo(14f, 8f)
        lineTo(20f, 8f)
        moveTo(16f, 13f)
        lineTo(8f, 13f)
        moveTo(16f, 17f)
        lineTo(8f, 17f)
        moveTo(10f, 9f)
        lineTo(9f, 9f)
        lineTo(8f, 9f)
    }

    /** 底栏：工具。Feather grid（4 个圆角 1 的方格）。 */
    val grid: ImageVector = strokeIcon("grid") {
        moveTo(4f, 3f)
        lineTo(9f, 3f)
        arcTo(1f, 1f, 0f, false, true, 10f, 4f)
        lineTo(10f, 9f)
        arcTo(1f, 1f, 0f, false, true, 9f, 10f)
        lineTo(4f, 10f)
        arcTo(1f, 1f, 0f, false, true, 3f, 9f)
        lineTo(3f, 4f)
        arcTo(1f, 1f, 0f, false, true, 4f, 3f)
        close()
        moveTo(15f, 3f)
        lineTo(20f, 3f)
        arcTo(1f, 1f, 0f, false, true, 21f, 4f)
        lineTo(21f, 9f)
        arcTo(1f, 1f, 0f, false, true, 20f, 10f)
        lineTo(15f, 10f)
        arcTo(1f, 1f, 0f, false, true, 14f, 9f)
        lineTo(14f, 4f)
        arcTo(1f, 1f, 0f, false, true, 15f, 3f)
        close()
        moveTo(15f, 14f)
        lineTo(20f, 14f)
        arcTo(1f, 1f, 0f, false, true, 21f, 15f)
        lineTo(21f, 20f)
        arcTo(1f, 1f, 0f, false, true, 20f, 21f)
        lineTo(15f, 21f)
        arcTo(1f, 1f, 0f, false, true, 14f, 20f)
        lineTo(14f, 15f)
        arcTo(1f, 1f, 0f, false, true, 15f, 14f)
        close()
        moveTo(4f, 14f)
        lineTo(9f, 14f)
        arcTo(1f, 1f, 0f, false, true, 10f, 15f)
        lineTo(10f, 20f)
        arcTo(1f, 1f, 0f, false, true, 9f, 21f)
        lineTo(4f, 21f)
        arcTo(1f, 1f, 0f, false, true, 3f, 20f)
        lineTo(3f, 15f)
        arcTo(1f, 1f, 0f, false, true, 4f, 14f)
        close()
    }

    /** 底栏：关于。Feather info。 */
    val info: ImageVector = strokeIcon("info") {
        moveTo(2f, 12f)
        arcTo(10f, 10f, 0f, false, true, 22f, 12f)
        arcTo(10f, 10f, 0f, false, true, 2f, 12f)
        close()
        moveTo(12f, 16f)
        lineTo(12f, 12f)
        moveTo(12f, 8f)
        lineTo(12.01f, 8f)
    }

    /** 输入方案／文件管理。Feather folder。 */
    val folder: ImageVector = strokeIcon("folder") {
        moveTo(22f, 19f)
        arcTo(2f, 2f, 0f, false, true, 20f, 21f)
        lineTo(4f, 21f)
        arcTo(2f, 2f, 0f, false, true, 2f, 19f)
        lineTo(2f, 5f)
        arcTo(2f, 2f, 0f, false, true, 4f, 3f)
        lineTo(9f, 3f)
        lineTo(11f, 6f)
        lineTo(20f, 6f)
        arcTo(2f, 2f, 0f, false, true, 22f, 8f)
        close()
    }

    /** 键盘皮肤。Feather image。 */
    val image: ImageVector = strokeIcon("image") {
        moveTo(5f, 3f)
        lineTo(19f, 3f)
        arcTo(2f, 2f, 0f, false, true, 21f, 5f)
        lineTo(21f, 19f)
        arcTo(2f, 2f, 0f, false, true, 19f, 21f)
        lineTo(5f, 21f)
        arcTo(2f, 2f, 0f, false, true, 3f, 19f)
        lineTo(3f, 5f)
        arcTo(2f, 2f, 0f, false, true, 5f, 3f)
        close()
        moveTo(7f, 8.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 10f, 8.5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 7f, 8.5f)
        close()
        moveTo(21f, 15f)
        lineTo(16f, 10f)
        lineTo(5f, 21f)
    }

    /** 键盘布局。Feather sliders。 */
    val sliders: ImageVector = strokeIcon("sliders") {
        moveTo(4f, 21f)
        lineTo(4f, 14f)
        moveTo(4f, 10f)
        lineTo(4f, 3f)
        moveTo(12f, 21f)
        lineTo(12f, 12f)
        moveTo(12f, 8f)
        lineTo(12f, 3f)
        moveTo(20f, 21f)
        lineTo(20f, 16f)
        moveTo(20f, 12f)
        lineTo(20f, 3f)
        moveTo(1f, 14f)
        lineTo(7f, 14f)
        moveTo(9f, 8f)
        lineTo(15f, 8f)
        moveTo(17f, 16f)
        lineTo(23f, 16f)
    }

    /** 候选词。Feather type。 */
    val type: ImageVector = strokeIcon("type") {
        moveTo(4f, 7f)
        lineTo(4f, 4f)
        lineTo(20f, 4f)
        lineTo(20f, 7f)
        moveTo(9f, 20f)
        lineTo(15f, 20f)
        moveTo(12f, 4f)
        lineTo(12f, 20f)
    }

    /** 符号自动成对：双引号（原文行图标同款；Feather 无此图标，按同款画法补）。 */
    val quote: ImageVector = strokeIcon("quote") {
        // 左引号：上弧＋下钩。
        moveTo(10f, 4f)
        arcTo(3f, 3f, 0f, false, true, 6f, 8f)
        lineTo(8.5f, 12f)
        // 右引号：同形右移 8。
        moveTo(18f, 4f)
        arcTo(3f, 3f, 0f, false, true, 14f, 8f)
        lineTo(16.5f, 12f)
    }

    /** 键盘菜单设置。Feather menu。 */
    val menu: ImageVector = strokeIcon("menu") {
        moveTo(3f, 12f)
        lineTo(21f, 12f)
        moveTo(3f, 6f)
        lineTo(21f, 6f)
        moveTo(3f, 18f)
        lineTo(21f, 18f)
    }

    /** 语音输入。Feather mic。 */
    val mic: ImageVector = strokeIcon("mic") {
        moveTo(12f, 1f)
        arcTo(3f, 3f, 0f, false, false, 9f, 4f)
        lineTo(9f, 12f)
        arcTo(3f, 3f, 0f, false, false, 15f, 12f)
        lineTo(15f, 4f)
        arcTo(3f, 3f, 0f, false, false, 12f, 1f)
        close()
        moveTo(19f, 10f)
        lineTo(19f, 12f)
        arcTo(7f, 7f, 0f, false, true, 5f, 12f)
        lineTo(5f, 10f)
        moveTo(12f, 19f)
        lineTo(12f, 23f)
        moveTo(8f, 23f)
        lineTo(16f, 23f)
    }

    /** 用户词典。Feather book。 */
    val book: ImageVector = strokeIcon("book") {
        moveTo(4f, 19.5f)
        arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 17f)
        lineTo(20f, 17f)
        moveTo(6.5f, 2f)
        lineTo(20f, 2f)
        lineTo(20f, 22f)
        lineTo(6.5f, 22f)
        arcTo(2.5f, 2.5f, 0f, false, true, 4f, 19.5f)
        lineTo(4f, 4.5f)
        arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 2f)
        close()
    }

    /** 备份与还原。Feather rotate-ccw（生成器键名 rotate）。 */
    val rotate: ImageVector = strokeIcon("rotate") {
        moveTo(1f, 4f)
        lineTo(1f, 10f)
        lineTo(7f, 10f)
        moveTo(3.51f, 15f)
        arcTo(9f, 9f, 0f, true, false, 5.64f, 5.64f)
        lineTo(1f, 10f)
    }

    /** 顺时针回旋（方案更新菜单等）。Feather rotate-cw。 */
    val rotateCw: ImageVector = strokeIcon("rotate-cw") {
        moveTo(23f, 4f)
        lineTo(23f, 10f)
        lineTo(17f, 10f)
        moveTo(20.49f, 15f)
        arcTo(9f, 9f, 0f, true, true, 18.37f, 5.64f)
        lineTo(23f, 10f)
    }

    /** 下载。Feather download。 */
    val download: ImageVector = strokeIcon("download") {
        moveTo(21f, 15f)
        lineTo(21f, 19f)
        arcTo(2f, 2f, 0f, false, true, 19f, 21f)
        lineTo(5f, 21f)
        arcTo(2f, 2f, 0f, false, true, 3f, 19f)
        lineTo(3f, 15f)
        moveTo(7f, 10f)
        lineTo(12f, 15f)
        lineTo(17f, 10f)
        moveTo(12f, 15f)
        lineTo(12f, 3f)
    }

    /** 上传（与 download 镜像）。Feather upload。 */
    val upload: ImageVector = strokeIcon("upload") {
        moveTo(21f, 15f)
        lineTo(21f, 19f)
        arcTo(2f, 2f, 0f, false, true, 19f, 21f)
        lineTo(5f, 21f)
        arcTo(2f, 2f, 0f, false, true, 3f, 19f)
        lineTo(3f, 15f)
        moveTo(17f, 8f)
        lineTo(12f, 3f)
        lineTo(7f, 8f)
        moveTo(12f, 3f)
        lineTo(12f, 15f)
    }

    /** 按键音与震动。Feather volume。 */
    val volume: ImageVector = strokeIcon("volume") {
        moveTo(11f, 5f)
        lineTo(6f, 9f)
        lineTo(2f, 9f)
        lineTo(2f, 15f)
        lineTo(6f, 15f)
        lineTo(11f, 19f)
        close()
        moveTo(15.54f, 8.46f)
        arcTo(5f, 5f, 0f, false, true, 15.54f, 15.53f)
        moveTo(19.07f, 4.93f)
        arcTo(10f, 10f, 0f, false, true, 19.07f, 19.07f)
    }

    /** 符号栏设置。Feather hash。 */
    val hash: ImageVector = strokeIcon("hash") {
        moveTo(4f, 9f)
        lineTo(20f, 9f)
        moveTo(4f, 15f)
        lineTo(20f, 15f)
        moveTo(10f, 3f)
        lineTo(8f, 21f)
        moveTo(16f, 3f)
        lineTo(14f, 21f)
    }

    /** 脚本。Feather code。 */
    val code: ImageVector = strokeIcon("code") {
        moveTo(16f, 18f)
        lineTo(22f, 12f)
        lineTo(16f, 6f)
        moveTo(8f, 6f)
        lineTo(2f, 12f)
        lineTo(8f, 18f)
    }

    /** 常用语。Feather message-circle（生成器键名 message）。 */
    val message: ImageVector = strokeIcon("message") {
        moveTo(21f, 15f)
        arcTo(2f, 2f, 0f, false, true, 19f, 17f)
        lineTo(7f, 17f)
        lineTo(3f, 21f)
        lineTo(3f, 5f)
        arcTo(2f, 2f, 0f, false, true, 5f, 3f)
        lineTo(19f, 3f)
        arcTo(2f, 2f, 0f, false, true, 21f, 5f)
        close()
    }

    /** 剪贴板。Feather clipboard。 */
    val clipboard: ImageVector = strokeIcon("clipboard") {
        moveTo(16f, 4f)
        lineTo(18f, 4f)
        arcTo(2f, 2f, 0f, false, true, 20f, 6f)
        lineTo(20f, 20f)
        arcTo(2f, 2f, 0f, false, true, 18f, 22f)
        lineTo(6f, 22f)
        arcTo(2f, 2f, 0f, false, true, 4f, 20f)
        lineTo(4f, 6f)
        arcTo(2f, 2f, 0f, false, true, 6f, 4f)
        lineTo(8f, 4f)
        moveTo(9f, 2f)
        lineTo(15f, 2f)
        arcTo(1f, 1f, 0f, false, true, 16f, 3f)
        lineTo(16f, 5f)
        arcTo(1f, 1f, 0f, false, true, 15f, 6f)
        lineTo(9f, 6f)
        arcTo(1f, 1f, 0f, false, true, 8f, 5f)
        lineTo(8f, 3f)
        arcTo(1f, 1f, 0f, false, true, 9f, 2f)
        close()
    }

    /** 命令面板。Feather terminal。 */
    val terminal: ImageVector = strokeIcon("terminal") {
        moveTo(4f, 17f)
        lineTo(10f, 11f)
        lineTo(4f, 5f)
        moveTo(12f, 19f)
        lineTo(20f, 19f)
    }

    /** 输入统计。Feather bar-chart-2（生成器键名 chart）。 */
    val chart: ImageVector = strokeIcon("chart") {
        moveTo(12f, 20f)
        lineTo(12f, 10f)
        moveTo(18f, 20f)
        lineTo(18f, 4f)
        moveTo(6f, 20f)
        lineTo(6f, 16f)
    }

    /** 盾牌。Feather shield。 */
    val shield: ImageVector = strokeIcon("shield") {
        moveTo(12f, 22f)
        curveTo(12f, 22f, 20f, 18f, 20f, 12f)
        lineTo(20f, 5f)
        lineTo(12f, 2f)
        lineTo(4f, 5f)
        lineTo(4f, 12f)
        curveTo(4f, 18f, 12f, 22f, 12f, 22f)
        close()
    }

    /** 服务商。Feather server。 */
    val server: ImageVector = strokeIcon("server") {
        moveTo(4f, 2f)
        lineTo(20f, 2f)
        arcTo(2f, 2f, 0f, false, true, 22f, 4f)
        lineTo(22f, 8f)
        arcTo(2f, 2f, 0f, false, true, 20f, 10f)
        lineTo(4f, 10f)
        arcTo(2f, 2f, 0f, false, true, 2f, 8f)
        lineTo(2f, 4f)
        arcTo(2f, 2f, 0f, false, true, 4f, 2f)
        close()
        moveTo(4f, 14f)
        lineTo(20f, 14f)
        arcTo(2f, 2f, 0f, false, true, 22f, 16f)
        lineTo(22f, 20f)
        arcTo(2f, 2f, 0f, false, true, 20f, 22f)
        lineTo(4f, 22f)
        arcTo(2f, 2f, 0f, false, true, 2f, 20f)
        lineTo(2f, 16f)
        arcTo(2f, 2f, 0f, false, true, 4f, 14f)
        close()
        moveTo(6f, 6f)
        lineTo(6.01f, 6f)
        moveTo(6f, 18f)
        lineTo(6.01f, 18f)
    }

    /** 密钥。Feather key。 */
    val key: ImageVector = strokeIcon("key") {
        moveTo(21f, 2f)
        lineTo(19f, 4f)
        moveTo(11.39f, 11.61f)
        arcTo(5.5f, 5.5f, 0f, true, true, 3.612f, 19.388f)
        arcTo(5.5f, 5.5f, 0f, false, true, 11.389f, 11.611f)
        close()
        moveTo(15.5f, 7.5f)
        lineTo(18.5f, 10.5f)
        lineTo(22f, 7f)
        lineTo(19f, 4f)
        moveTo(15.5f, 7.5f)
        lineTo(19f, 4f)
    }

    /** 列表。Feather list。 */
    val list: ImageVector = strokeIcon("list") {
        moveTo(8f, 6f)
        lineTo(21f, 6f)
        moveTo(8f, 12f)
        lineTo(21f, 12f)
        moveTo(8f, 18f)
        lineTo(21f, 18f)
        moveTo(3f, 6f)
        lineTo(3.01f, 6f)
        moveTo(3f, 12f)
        lineTo(3.01f, 12f)
        moveTo(3f, 18f)
        lineTo(3.01f, 18f)
    }

    /** 打勾。Feather check。 */
    val check: ImageVector = strokeIcon("check") {
        moveTo(20f, 6f)
        lineTo(9f, 17f)
        lineTo(4f, 12f)
    }

    /** 删除。Feather trash-2（生成器键名 trash）。 */
    val trash: ImageVector = strokeIcon("trash") {
        moveTo(3f, 6f)
        lineTo(5f, 6f)
        lineTo(21f, 6f)
        moveTo(19f, 6f)
        lineTo(19f, 20f)
        arcTo(2f, 2f, 0f, false, true, 17f, 22f)
        lineTo(7f, 22f)
        arcTo(2f, 2f, 0f, false, true, 5f, 20f)
        lineTo(5f, 6f)
        moveTo(8f, 6f)
        lineTo(8f, 4f)
        arcTo(2f, 2f, 0f, false, true, 10f, 2f)
        lineTo(14f, 2f)
        arcTo(2f, 2f, 0f, false, true, 16f, 4f)
        lineTo(16f, 6f)
    }

    /** 新增。Feather plus。 */
    val plus: ImageVector = strokeIcon("plus") {
        moveTo(12f, 5f)
        lineTo(12f, 19f)
        moveTo(5f, 12f)
        lineTo(19f, 12f)
    }

    /** 闪电。Feather zap。 */
    val zap: ImageVector = strokeIcon("zap") {
        moveTo(13f, 2f)
        lineTo(3f, 14f)
        lineTo(12f, 14f)
        lineTo(11f, 22f)
        lineTo(21f, 10f)
        lineTo(12f, 10f)
        close()
    }

    /** 编辑。Feather edit-2（生成器键名 edit）。 */
    val edit: ImageVector = strokeIcon("edit") {
        moveTo(11f, 4f)
        lineTo(4f, 4f)
        arcTo(2f, 2f, 0f, false, false, 2f, 6f)
        lineTo(2f, 20f)
        arcTo(2f, 2f, 0f, false, false, 4f, 22f)
        lineTo(18f, 22f)
        arcTo(2f, 2f, 0f, false, false, 20f, 20f)
        lineTo(20f, 13f)
        moveTo(18.5f, 2.5f)
        arcTo(2.121f, 2.121f, 0f, false, true, 21.5f, 5.5f)
        lineTo(12f, 15f)
        lineTo(8f, 16f)
        lineTo(9f, 12f)
        lineTo(18.5f, 2.5f)
        close()
    }

    /** 时钟。Feather clock。 */
    val clock: ImageVector = strokeIcon("clock") {
        moveTo(2f, 12f)
        arcTo(10f, 10f, 0f, false, true, 22f, 12f)
        arcTo(10f, 10f, 0f, false, true, 2f, 12f)
        close()
        moveTo(12f, 6f)
        lineTo(12f, 12f)
        lineTo(16f, 14f)
    }

    /** 星。Feather star。 */
    val star: ImageVector = strokeIcon("star") {
        moveTo(12f, 2f)
        lineTo(15.09f, 8.26f)
        lineTo(22f, 9.27f)
        lineTo(17f, 14.14f)
        lineTo(18.18f, 21.02f)
        lineTo(12f, 17.77f)
        lineTo(5.82f, 21.02f)
        lineTo(7f, 14.14f)
        lineTo(2f, 9.27f)
        lineTo(8.91f, 8.26f)
        close()
    }

    /** 齿轮。Feather settings。 */
    val settings: ImageVector = strokeIcon("settings") {
        moveTo(9f, 12f)
        arcTo(3f, 3f, 0f, false, true, 15f, 12f)
        arcTo(3f, 3f, 0f, false, true, 9f, 12f)
        close()
        moveTo(19.4f, 15f)
        arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
        lineTo(19.79f, 16.88f)
        arcTo(2f, 2f, 0f, false, true, 19.79f, 19.71f)
        arcTo(2f, 2f, 0f, false, true, 16.96f, 19.71f)
        lineTo(16.9f, 19.65f)
        arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
        arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
        lineTo(14.08f, 21f)
        arcTo(2f, 2f, 0f, false, true, 12.08f, 23f)
        arcTo(2f, 2f, 0f, false, true, 10.08f, 21f)
        lineTo(10.08f, 20.91f)
        arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
        arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
        lineTo(7.12f, 19.79f)
        arcTo(2f, 2f, 0f, false, true, 4.29f, 19.79f)
        arcTo(2f, 2f, 0f, false, true, 4.29f, 16.96f)
        lineTo(4.35f, 16.9f)
        arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
        arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
        lineTo(3f, 14.08f)
        arcTo(2f, 2f, 0f, false, true, 1f, 12.08f)
        arcTo(2f, 2f, 0f, false, true, 3f, 10.08f)
        lineTo(3.09f, 10.08f)
        arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
        arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
        lineTo(4.21f, 7.12f)
        arcTo(2f, 2f, 0f, false, true, 4.21f, 4.29f)
        arcTo(2f, 2f, 0f, false, true, 7.04f, 4.29f)
        lineTo(7.1f, 4.35f)
        arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
        lineTo(9f, 4.68f)
        arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
        lineTo(10f, 3f)
        arcTo(2f, 2f, 0f, false, true, 12f, 1f)
        arcTo(2f, 2f, 0f, false, true, 14f, 3f)
        lineTo(14f, 3.09f)
        arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
        arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
        lineTo(16.88f, 4.21f)
        arcTo(2f, 2f, 0f, false, true, 19.71f, 4.21f)
        arcTo(2f, 2f, 0f, false, true, 19.71f, 7.04f)
        lineTo(19.65f, 7.1f)
        arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
        lineTo(19.32f, 9f)
        arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
        lineTo(21f, 10f)
        arcTo(2f, 2f, 0f, false, true, 23f, 12f)
        arcTo(2f, 2f, 0f, false, true, 21f, 14f)
        lineTo(20.91f, 14f)
        arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
        close()
    }

    /** 竖排三点（填充圆点，非线形）。Feather more-vertical。 */
    val moreVertical: ImageVector = fillIcon("more-vertical") {
        moveTo(10.2f, 5f)
        arcTo(1.8f, 1.8f, 0f, false, true, 13.8f, 5f)
        arcTo(1.8f, 1.8f, 0f, false, true, 10.2f, 5f)
        close()
        moveTo(10.2f, 12f)
        arcTo(1.8f, 1.8f, 0f, false, true, 13.8f, 12f)
        arcTo(1.8f, 1.8f, 0f, false, true, 10.2f, 12f)
        close()
        moveTo(10.2f, 19f)
        arcTo(1.8f, 1.8f, 0f, false, true, 13.8f, 19f)
        arcTo(1.8f, 1.8f, 0f, false, true, 10.2f, 19f)
        close()
    }

    /** 拖拽手柄（6 个填充圆点，非线形）。Feather grip（生成器键名 grip）。 */
    val grip: ImageVector = fillIcon("grip") {
        moveTo(7.5f, 6f)
        arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 6f)
        arcTo(1.5f, 1.5f, 0f, false, true, 7.5f, 6f)
        close()
        moveTo(13.5f, 6f)
        arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 6f)
        arcTo(1.5f, 1.5f, 0f, false, true, 13.5f, 6f)
        close()
        moveTo(7.5f, 12f)
        arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 12f)
        arcTo(1.5f, 1.5f, 0f, false, true, 7.5f, 12f)
        close()
        moveTo(13.5f, 12f)
        arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 12f)
        arcTo(1.5f, 1.5f, 0f, false, true, 13.5f, 12f)
        close()
        moveTo(7.5f, 18f)
        arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 18f)
        arcTo(1.5f, 1.5f, 0f, false, true, 7.5f, 18f)
        close()
        moveTo(13.5f, 18f)
        arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 18f)
        arcTo(1.5f, 1.5f, 0f, false, true, 13.5f, 18f)
        close()
    }
}
