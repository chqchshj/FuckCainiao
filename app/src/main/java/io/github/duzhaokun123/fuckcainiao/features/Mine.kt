package io.github.duzhaokun123.fuckcainiao.features

import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.loadClass
import io.github.duzhaokun123.fuckcainiao.AboutEntry
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * 「我的」页面净化：去掉休闲娱乐分组、底部 banner，并往设置列表里插一条“关于 FuckCainiao”。
 *
 * 旧版用 data.get(data.size - 4) 硬算位置，条目数一变就 IndexOutOfBounds（整页渲染失败）。
 * 这里改成倒序找“退出登录”那一项，插在它前面；找不到就安静跳过。
 */
object MineFeature {

    private const val CLS_DX_ADAPTER = "com.cainiao.wireless.cubex.mvvm.adapter.DXRecyclerViewAdapter"
    private const val KEY_QUIT = "guoguo_new_my_settings_quit"

    private const val MATCH_ENTERTAINMENT = "\"group_id\":\"entertainment\""
    private const val MATCH_BOTTOM_PLACEHOLDER = "\"group_type\":\"bottom_place_holder\""

    fun install() = Hooks.feature("mine") {
        if (!Cfg.bool("mine", true)) {
            Hooks.mark("mine=false 不处理")
            return@feature
        }

        loadClass(CLS_DX_ADAPTER)
            .findMethod { name == "setData" && parameterTypes.size == 1 }
            .hookBefore { param ->
                val data = param.args[0] as? MutableList<Any> ?: return@hookBefore
                runCatching { cleanAndInject(data) }
                    .onFailure { Logx.e("处理「我的」页面数据失败", it) }
            }
    }

    private fun cleanAndInject(data: MutableList<Any>) {
        data.removeAll { item ->
            val s = item.toString()
            s.contains(MATCH_ENTERTAINMENT) || s.contains(MATCH_BOTTOM_PLACEHOLDER)
        }

        val quitIndex = findQuitIndex(data)
        if (quitIndex <= 0) {
            Logx.d("没找到退出项，跳过注入（条目数 ${data.size}）")
            return
        }

        val template = data[quitIndex - 1] as? Map<*, *> ?: return
        @Suppress("UNCHECKED_CAST")
        val about = cloneItem(template as Map<String, Any>)
        applyAboutContent(about)
        data.add(quitIndex - 1, about)
        Logx.d("已注入「关于 FuckCainiao」入口，位置 ${quitIndex - 1}/${data.size}")
    }

    private fun findQuitIndex(data: List<Any>): Int {
        for (i in data.indices.reversed()) {
            val template = (data[i] as? Map<*, *>)?.get("template") as? Map<*, *> ?: continue
            if (template["name"] == KEY_QUIT) return i
        }
        return -1
    }

    private fun cloneItem(src: Map<String, Any>): MutableMap<String, Any> {
        val out = HashMap<String, Any>(src)
        // 深拷贝一级：materialContentMapper 是被就地改写的嵌套 map
        val mapper = out["materialContentMapper"] as? Map<String, Any>
        if (mapper != null) out["materialContentMapper"] = HashMap(mapper)
        return out
    }

    private fun applyAboutContent(item: MutableMap<String, Any>) {
        item["adUtArgs"] = "xxx"
        item["utLdArgs"] = "xxx"
        item["id"] = "114514"
        item["materialId"] = "114514"
        item["pitId"] = "114514"

        val mapper = (item["materialContentMapper"] as? MutableMap<String, Any>) ?: return
        mapper["hasGroupHeader"] = ""
        mapper["groupTitle"] = ""
        mapper["title"] = "关于 FuckCainiao"
        mapper["title_right"] = "版本 ${AboutEntry.versionText()}"
        mapper["type"] = "normal"
        mapper["jumpUrl"] = AboutEntry.URL_ABOUT
    }
}
