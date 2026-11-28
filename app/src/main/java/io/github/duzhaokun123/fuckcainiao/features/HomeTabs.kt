package io.github.duzhaokun123.fuckcainiao.features

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.getObjectOrNull
import com.github.kyuubiran.ezxhelper.utils.hookAfter
import com.github.kyuubiran.ezxhelper.utils.loadClass
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * 底部导航栏。
 *
 * 菜鸟的 Tab 不是写死在布局里的：`NavigationView.renderNavigationTabs(scene)` 每次从
 * NavigationTabDefaultConfig / 服务端配置里取 key 列表（homepage、hudong、im、personal_center_h5 …），
 * 再动态往 ll_navigation_tab_layout 里 addView。所以按固定下标隐藏（旧版 getChildAt(1..3)）
 * 一旦菜鸟换 Tab 顺序就会砍错东西。
 *
 * 现在按 key 过滤，并在 renderNavigationTabs 之后执行 —— Tab 每次重建都会重新应用一次，
 * 所以“刷新导航”之后也不会偷偷变回去。
 *
 * 配置：navTabs=home,mine   可信 token：home / mine / im / hudong / score，也可以直接写原始 key
 */
object HomeTabsFeature {

    private const val CLS_HOME_ACTIVITY = "com.cainiao.wireless.homepage.view.activity.HomePageActivity"
    private const val CLS_NAV_VIEW = "com.cainiao.commonlibrary.navigation.NavigationView"
    private const val FIELD_TAB_LAYOUT = "tabItemLayout"

    private const val NAV_BAR_COLOR = 0xFF1A1A1A.toInt()

    /** token -> 该 token 匹配的 key 规则 */
    private val TOKEN_MATCHERS: Map<String, (String) -> Boolean> = mapOf(
        "home" to { key -> key == "homepage" || key == "home" || key.startsWith("homepage") },
        "mine" to { key -> key.startsWith("personal_center") || key == "mine" || key == "my" },
        "im" to { key -> key == "im" || key.startsWith("im_") },
        "hudong" to { key -> key.startsWith("hudong") },
        "score" to { key -> key.startsWith("cainiao_score") || key.contains("score") },
    )

    fun install() = Hooks.feature("home.tabs") {
        val keepSpec = Cfg.str("navTabs", "home,mine").lowercase()
        Hooks.mark("navTabs = $keepSpec")

        if (keepSpec != "keep") {
            // 0.3.0 之前写过 navTabs=hide 的旧配置：语义按当前默认处理（首页 + 我的），
            // 不然老配置文件会把“我的”继续藏起来。
            val normalized = if (keepSpec == "hide") "home,mine" else keepSpec
            val tokens = normalized.split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }
            val navView = loadClassOrNull(CLS_NAV_VIEW)
            if (navView == null) {
                Hooks.mark("NavigationView 不存在，Tab 过滤跳过")
            } else {
                navView.findMethod { name == "renderNavigationTabs" && paramCount == 1 }
                    .hookAfter { param ->
                        runCatching { filterTabs(param.thisObject, tokens) }
                            .onFailure { Logx.e("过滤底部 Tab 失败", it) }
                    }
                Hooks.mark("NavigationView.renderNavigationTabs 之后按 key 过滤")
            }
        }

        // 导航栏配色（顺手把系统导航条也染成菜鸟的深灰）
        loadClass(CLS_HOME_ACTIVITY)
            .findMethod { name == "onCreate" && paramCount == 1 }
            .hookAfter { param ->
                val activity = param.thisObject as? Activity ?: return@hookAfter
                runCatching {
                    activity.window?.apply {
                        navigationBarColor = NAV_BAR_COLOR
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            navigationBarDividerColor = NAV_BAR_COLOR
                        }
                    }
                }.onFailure { Logx.e("设置导航栏颜色失败", it) }
            }
    }

    private fun filterTabs(navView: Any, tokens: List<String>) {
        val layout = navView.getObjectOrNull(FIELD_TAB_LAYOUT) as? LinearLayout ?: run {
            Logx.w("取不到 $FIELD_TAB_LAYOUT，跳过 Tab 过滤")
            return
        }
        val count = layout.childCount
        if (count == 0) return

        val views = ArrayList<View>(count)
        val keys = ArrayList<String?>(count)
        for (i in 0 until count) {
            val child = layout.getChildAt(i)
            views.add(child)
            keys.add(tabKey(child))
        }

        val keep = BooleanArray(count) { i ->
            val key = keys[i] ?: return@BooleanArray false
            tokens.any { token ->
                val matcher = TOKEN_MATCHERS[token]
                if (matcher != null) matcher(key) else key == token || key.startsWith(token)
            }
        }

        // 保底：认不出“我的”时，通常它就是最后一个 Tab —— 别把它一起砍掉
        if (tokens.contains("mine") && (0 until count).none { keep[it] && isMine(keys[it]) }) {
            keep[count - 1] = true
            Logx.w("没按 key 认出「我的」，退回保留最后一个 Tab: ${keys.lastOrNull()}")
        }

        views.forEachIndexed { i, v ->
            v.visibility = if (keep[i]) View.VISIBLE else View.GONE
        }

        val shown = keys.filterIndexed { i, _ -> keep[i] }
        Logx.d("底部 Tab 全部=$keys → 保留=$shown")
    }

    private fun isMine(key: String?): Boolean =
        key != null && (TOKEN_MATCHERS.getValue("mine")(key))

    private fun tabKey(view: View): String? = runCatching {
        (view.javaClass.getMethod("getKey").invoke(view) as? String)
            ?: view.getObjectOrNull("key") as? String
    }.getOrNull()
}
