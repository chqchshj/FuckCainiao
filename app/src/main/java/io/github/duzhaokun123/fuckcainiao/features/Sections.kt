package io.github.duzhaokun123.fuckcainiao.features

import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks

/**
 * CubeX 动态渲染的页面（CubeXLinearLayoutFragment 系列，如部分「我的 / 驿站」子页）：
 * 旧版把数据数组截断到只剩第一条，保留同样的默认行为。
 */
object SectionsFeature {

    private const val CLS_CUBEX_FRAGMENT = "com.cainiao.wireless.cubex.mvvm.view.CubeXLinearLayoutFragment"

    fun install() = Hooks.feature("cubex.sections") {
        val mode = Cfg.str("sections", "first").lowercase()
        if (mode == "keep") {
            Hooks.mark("sections=keep 不处理")
            return@feature
        }

        val cls = loadClassOrNull(CLS_CUBEX_FRAGMENT)
        if (cls == null) {
            Hooks.mark("CubeXLinearLayoutFragment 不存在，跳过")
            return@feature
        }

        cls.findMethod { name == "setEmpty" && paramCount == 2 }
            .hookBefore { param ->
                @Suppress("UNCHECKED_CAST")
                val array = param.args[1] as? MutableList<Any> ?: return@hookBefore
                for (i in array.size - 1 downTo 1) array.removeAt(i)
            }
        Hooks.mark("CubeXLinearLayoutFragment.setEmpty 只保留第一条")
    }
}
