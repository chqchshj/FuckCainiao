package io.github.duzhaokun123.fuckcainiao.features

import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.hookAfter
import com.github.kyuubiran.ezxhelper.utils.invokeMethodAutoAs
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * 首页顶部区域（HomeHeaderSection）净化。
 *
 * dataArray 里每一条是顶部的一行：promotion（运营大卡）、todo_list（功能图标）、
 * user_award、vip3_member 等。旧版直接截断成只剩第 0 条，这里保留同样的默认行为，
 * 另外提供 clean 模式：只删运营位，保留功能图标。
 */
object HeaderFeature {

    private const val CLS_HEADER = "com.cainiao.wireless.homepage.v9.HomeHeaderSection"

    private val PRUNE_PREFIX = listOf("promotion")
    private val PRUNE_EXACT = setOf("user_award", "vip3_member")
    private const val KEY_EXCHANGE_OLD_THINGS = "exchange_old_things"

    fun install() = Hooks.feature("home.header") {
        val mode = Cfg.str("header", "first").lowercase()
        if (mode == "keep") {
            Hooks.mark("header=keep 顶部区域不处理")
            return@feature
        }

        val cls = loadClassOrNull(CLS_HEADER)
        if (cls == null) {
            Hooks.mark("HomeHeaderSection 不存在，跳过")
            return@feature
        }

        cls.findMethod { name == "processHeaderData" && paramCount == 2 }
            .hookAfter { param ->
                val array = param.args[0] ?: return@hookAfter
                runCatching {
                    if (mode == "clean") pruneAdRows(array) else keepFirstRow(array)
                }.onFailure { Logx.e("处理顶部数据失败", it) }
            }
        Hooks.mark("HomeHeaderSection.processHeaderData ($mode)")
    }

    /** 旧版行为：只保留第 0 条，并去掉里面的“换废旧”入口 */
    private fun keepFirstRow(array: Any) {
        val size = array.invokeMethodAutoAs<Int>("size") ?: return
        for (i in size - 1 downTo 1) array.invokeMethodAutoAs<Any>("remove", i)

        val first = array.invokeMethodAutoAs<Any>("get", 0) ?: return
        val items = first.invokeMethodAutoAs<Any>("get", "bizData")
            ?.invokeMethodAutoAs<Any>("get", "items")
            ?: return
        val count = items.invokeMethodAutoAs<Int>("size") ?: return
        for (i in 0 until count) {
            val item = items.invokeMethodAutoAs<Any>("get", i) ?: continue
            if (item.invokeMethodAutoAs<Any>("get", "key") == KEY_EXCHANGE_OLD_THINGS) {
                items.invokeMethodAutoAs<Any>("remove", i)
                break
            }
        }
    }

    /** clean 模式：按 type 删运营位，其余保留 */
    private fun pruneAdRows(array: Any) {
        val size = array.invokeMethodAutoAs<Int>("size") ?: return
        for (i in size - 1 downTo 0) {
            val row = array.invokeMethodAutoAs<Any>("get", i) ?: continue
            val type = row.invokeMethodAutoAs<Any>("get", "type")?.toString() ?: continue
            val drop = PRUNE_EXACT.contains(type) || PRUNE_PREFIX.any { type.startsWith(it, ignoreCase = true) }
            if (drop) {
                array.invokeMethodAutoAs<Any>("remove", i)
                Logx.d("移除顶部行: $type")
            }
        }
    }
}
