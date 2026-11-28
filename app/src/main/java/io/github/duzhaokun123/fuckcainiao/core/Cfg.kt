package io.github.duzhaokun123.fuckcainiao.core

import android.app.AndroidAppHelper
import java.io.File
import java.util.Properties

/**
 * 运行期配置。模块本身没有界面，配置文件放在菜鸟的可写目录里，改完强制停止菜鸟再打开即可生效：
 *
 *   /sdcard/Android/data/com.cainiao.wireless/files/fuckcainiao.conf
 *
 * 文件不存在时会自动写一份带注释的默认配置。
 */
object Cfg {
    const val FILE_NAME = "fuckcainiao.conf"
    private const val FIXED_PATH = "/sdcard/Android/data/com.cainiao.wireless/files/$FILE_NAME"

    private val props: Properties by lazy { load() }

    private val defaults = """
        # FuckCainiao 配置文件（改完请强制停止菜鸟 App 再重新打开）
        # 布尔值可写 true/false、1/0、on/off

        # 是否输出调试日志（logcat: tag=FuckCainiao，同时写 LSPosed 日志）
        log=true

        # 首页「猜你喜欢」推荐流处理
        #   off  = 彻底移除（推荐）：列表滚到包裹列表底部即结束，不会再有空白/卡住的区域
        #   hide = 旧版行为：只把视图设为 GONE。视图仍在 RecyclerView 里，它的内部列表会
        #          默默吃掉上滑手势 —— 这就是“上滑之后页面不对”的来源，不建议再用
        #   keep = 保留原样
        feeds=off

        # 首页顶部（HomeHeaderSection）数据处理
        #   first = 只保留第一条（旧版默认）
        #   clean = 只删掉促销/奖励/VIP 这类运营位，保留功能图标
        #   keep  = 不动
        header=first

        # CubeX 页面（CubeXLinearLayoutFragment）数据
        #   first = 只保留第一条（旧版默认）
        #   keep  = 不动
        sections=first

        # 底部导航 Tab（按 Tab 的 key 过滤，逗号分隔）
        #   home,mine = 保留首页 + 我的（默认）
        #   home      = 只留首页（旧版行为）
        #   keep      = 全部保留
        # 也可以直接写菜鸟的原始 key，例如 home,mine,im
        navTabs=home,mine

        # 首页底部悬浮 banner
        #   hide / keep
        floatBanner=hide

        # 「我的」页面净化 + 关于入口
        mine=true

        # 我的页里要整组删掉的分组标题关键词（逗号分隔）
        mineRemoveTitles=热门活动

        # 要整组删掉的分组 group_id（逗号分隔，留空表示不按 id 删）
        mineRemoveGroups=

        # group_type 含这些词就整组删掉（广告/运营位）
        mineRemoveTypes=ad,banner,promotion,promo,ads

        # 首次渲染时把整页 group 结构 dump 到 files/mine_page.json，便于确认运营位真实 id
        mineDump=true

        # H5 页面净化（我的 = page.cainiao.com/cn-app-web/profile）
        mineH5=true
        # 按标题删整块（命中标题文字，删它所在的那一段）
        mineH5Titles=热门活动
        # 按 CSS 选择器删（限定在页面内容容器内）
        mineH5Selectors=.adm-swiper-horizontal

        # UC WebView DOM 探针：把 H5 页面里命中的节点链与父容器 HTML 打到日志（调试用）
        webProbe=false

        # 物流详情页广告位
        ads=true

        # 启动页 / 开屏广告
        splash=true
    """.trimIndent()

    private fun candidates(): List<File> {
        val list = ArrayList<File>(3)
        list.add(File(FIXED_PATH))
        runCatching {
            AndroidAppHelper.currentApplication()?.let { app ->
                app.getExternalFilesDir(null)?.let { list.add(File(it, FILE_NAME)) }
                list.add(File(app.filesDir, FILE_NAME))
            }
        }
        return list
    }

    private fun load(): Properties {
        val p = Properties()
        val target = candidates().firstOrNull { it.isFile }
            ?: candidates().firstOrNull { dir -> runCatching { dir.parentFile?.isDirectory == true }.getOrDefault(false) }
            ?: candidates().first()

        if (target.isFile) {
            runCatching { target.inputStream().use { p.load(it) } }
                .onFailure { Logx.e("read config failed: ${target.absolutePath}", it) }
        } else {
            runCatching {
                target.parentFile?.mkdirs()
                target.writeText(defaults)
                p.load(defaults.reader())
                Logx.i("config template written to ${target.absolutePath}")
            }.onFailure { Logx.e("write config template failed", it) }
        }
        return p
    }

    fun bool(key: String, def: Boolean): Boolean = when (props.getProperty(key)?.trim()?.lowercase()) {
        null, "" -> def
        "1", "true", "yes", "on" -> true
        "0", "false", "no", "off" -> false
        else -> def
    }

    fun str(key: String, def: String): String =
        props.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: def

    fun int(key: String, def: Int): Int = props.getProperty(key)?.trim()?.toIntOrNull() ?: def

    fun snapshot(): String {
        val keys = listOf(
            "log", "feeds", "header", "sections", "navTabs", "floatBanner",
            "mine", "mineRemoveTitles", "mineRemoveGroups", "mineRemoveTypes",
            "mineH5", "mineH5Titles", "mineH5Selectors", "ads", "splash", "webProbe"
        )
        return keys.joinToString("\n") { "$it = ${str(it, "(默认)")}" }
    }
}
