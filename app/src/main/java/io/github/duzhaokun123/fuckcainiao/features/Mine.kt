package io.github.duzhaokun123.fuckcainiao.features

import android.app.AndroidAppHelper
import com.github.kyuubiran.ezxhelper.utils.findAllMethods
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.invokeMethodAutoAs
import com.github.kyuubiran.ezxhelper.utils.loadClass
import io.github.duzhaokun123.fuckcainiao.AboutEntry
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx
import java.io.File

/**
 * 「我的」页面净化。
 *
 * 这个页面是 DX（DinamicX）动态渲染的：整页就是一个 JSONArray，每个元素一个 group，
 * 字段是 group_id / group_type / group_title，group 下面才是具体卡片。
 * 运营位（热门活动、banner 广告、休闲娱乐…）全在服务端下发，所以不能靠类名或下标，
 * 只能按 group 的字段过滤。
 *
 * 提供的过滤维度（都可在配置文件里改）：
 *   mineRemoveTitles=热门活动        —— group_title 含这些词就整组删掉
 *   mineRemoveGroups=activity,ad    —— group_id 命中就删
 *   mineRemoveTypes=ad,banner,promo —— group_type 含这些词就删
 *
 * 另外第一次渲染时会把整页 group 结构 dump 到
 *   /sdcard/Android/data/com.cainiao.wireless/files/mine_page.json
 * 并往日志里打一行 group 清单，用来确认到底哪个 id 是「热门活动」/ 广告位。
 */
object MineFeature {

    private const val CLS_DX_ADAPTER = "com.cainiao.wireless.cubex.mvvm.adapter.DXRecyclerViewAdapter"
    private const val KEY_QUIT = "guoguo_new_my_settings_quit"
    private const val DUMP_FILE = "mine_page.json"

    @Volatile
    private var dumped = false

    fun install() = Hooks.feature("mine") {
        if (!Cfg.bool("mine", true)) {
            Hooks.mark("mine=false 不处理")
            return@feature
        }

        loadClass(CLS_DX_ADAPTER)
            .findAllMethods { name == "setData" && parameterTypes.firstOrNull()?.name == "com.alibaba.fastjson.JSONArray" }
            .hookBefore { param ->
                val data = param.args[0] as? MutableList<Any> ?: return@hookBefore
                runCatching { process(data) }
                    .onFailure { Logx.e("处理「我的」页面数据失败", it) }
            }

        Hooks.mark("DXRecyclerViewAdapter.setData 过滤 group / 注入关于入口")
    }

    private fun process(data: MutableList<Any>) {
        dumpOnce(data)
        removeOperationalGroups(data)
        injectAboutEntry(data)
    }

    // ---------------------------------------------------------------- 过滤

    private fun removeOperationalGroups(data: MutableList<Any>) {
        val titleKeywords = csv(Cfg.str("mineRemoveTitles", "热门活动"))
        val groupIds = csv(Cfg.str("mineRemoveGroups", ""))
        val typeKeywords = csv(Cfg.str("mineRemoveTypes", "ad,banner,promotion,promo,ads,advert"))

        val removed = ArrayList<String>()
        data.removeAll { item ->
            val raw = item.toString()
            val compact = raw.replace(" ", "")
            val id = field(item, "group_id") ?: extractKv(compact, "group_id")
            val type = field(item, "group_type") ?: extractKv(compact, "group_type")
            val title = titleOf(item)

            val hit = id.equals("entertainment", ignoreCase = true) ||
                type.equals("bottom_place_holder", ignoreCase = true) ||
                // 标题：字段命中，或者标题藏在嵌套结构里（原始 JSON 兜底）
                titleKeywords.any { kw -> title?.contains(kw, ignoreCase = true) == true || raw.contains(kw, ignoreCase = true) } ||
                groupIds.any { gid -> id.equals(gid, ignoreCase = true) } ||
                typeKeywords.any { kw -> typeTokenMatches(type, kw) }

            if (hit) removed.add("id=$id type=$type title=$title")
            hit
        }

        if (removed.isNotEmpty()) {
            removed.forEach { Logx.d("移除「我的」分组: $it") }
        } else if (titleKeywords.isNotEmpty()) {
            Logx.d("没有分组命中 ${titleKeywords}（看 dump 出来的结构）")
        }
    }

    /**
     * group_type 按分隔符切 token 精确比较。
     * 不能用子串匹配：`head` 结尾也是 `ad`，会把页头整组砍掉。
     * 命中规则：token 完全相等，或整串以该 token 开头（ad_banner / ad2 / banner_ad 都能覆盖）。
     */
    private fun typeTokenMatches(type: String?, kw: String): Boolean {
        val t = type?.trim()?.lowercase() ?: return false
        val k = kw.trim().lowercase()
        if (k.isEmpty()) return false
        if (t == k) return true
        return t.split('_', '-', '.').any { it == k || it.startsWith(k) }
    }

    /** 标题可能在顶层、materialContentMapper 里或 template 里，逐个试 */
    private fun titleOf(item: Any): String? {
        field(item, "group_title")?.let { return it }
        field(item, "title")?.let { return it }
        field(item, "group_name")?.let { return it }

        val nested = runCatching {
            listOf("materialContentMapper", "template", "data", "bizData").firstNotNullOfOrNull { key ->
                item.invokeMethodAutoAs<Any>("getJSONObject", key)
                    ?.let { obj ->
                        field(obj, "groupTitle") ?: field(obj, "title") ?: field(obj, "group_title")
                    }
            }
        }.getOrNull()
        return nested
    }

    // ---------------------------------------------------------- 关于入口

    private fun injectAboutEntry(data: MutableList<Any>) {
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

    // ------------------------------------------------------------- 调试

    /** 每个进程只 dump 一次，方便对着真实结构补 id */
    private fun dumpOnce(data: List<Any>) {
        if (dumped) return
        dumped = true

        val lines = ArrayList<String>()
        data.forEachIndexed { i, item ->
            val id = field(item, "group_id")
            val type = field(item, "group_type")
            val title = field(item, "group_title") ?: field(item, "title")
            val template = (item as? Map<*, *>)?.get("template") as? Map<*, *>
            lines.add("[$i] id=$id type=$type title=$title template=${template?.get("name")}")
        }
        Logx.d("「我的」页面分组结构:\n" + lines.joinToString("\n"))

        if (!Cfg.bool("mineDump", true)) return
        runCatching {
            val app = AndroidAppHelper.currentApplication() ?: return@runCatching
            val dir = app.getExternalFilesDir(null) ?: app.filesDir
            val file = File(dir, DUMP_FILE)
            file.writeText(data.joinToString(",\n", prefix = "[\n", postfix = "\n]"))
            Logx.d("「我的」页面数据已 dump 到 ${file.absolutePath}")
        }.onFailure { Logx.w("dump 失败: ${it.message}") }
    }

    // ------------------------------------------------------------- 工具

    private fun csv(raw: String): List<String> =
        raw.split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }

    /** 从序列化串里取 key 的值，兼容 JSON 和 Map.toString() 两种形态 */
    private fun extractKv(compact: String, key: String): String? = runCatching {
        Regex("[\"']?${Regex.escape(key)}[\"']?\\s*[:=]\\s*[\"']?([^\"',}]+)", RegexOption.IGNORE_CASE)
            .find(compact)?.groupValues?.get(1)?.trim()
    }.getOrNull()

    private fun field(item: Any, name: String): String? = runCatching {
        (item.invokeMethodAutoAs<Any>("getString", name) as? String)?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}
