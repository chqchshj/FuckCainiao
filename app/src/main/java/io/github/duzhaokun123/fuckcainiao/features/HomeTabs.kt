package io.github.duzhaokun123.fuckcainiao.features

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.getIdByName
import com.github.kyuubiran.ezxhelper.utils.hookAfter
import com.github.kyuubiran.ezxhelper.utils.loadClass
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/** 首页 Activity：砍掉底部导航里除首页以外的 Tab，顺便把导航栏染成菜鸟的深灰 */
object HomeTabsFeature {

    private const val CLS_HOME_ACTIVITY = "com.cainiao.wireless.homepage.view.activity.HomePageActivity"
    private const val ID_NAV_TAB = "ll_navigation_tab_layout"
    private const val NAV_BAR_COLOR = 0xFF1A1A1A.toInt()

    fun install() = Hooks.feature("home.tabs") {
        val hideTabs = Cfg.str("navTabs", "hide").lowercase() != "keep"

        loadClass(CLS_HOME_ACTIVITY)
            .findMethod { name == "onCreate" && paramCount == 1 }
            .hookAfter { param ->
                val activity = param.thisObject as? Activity ?: return@hookAfter

                if (hideTabs) {
                    runCatching {
                        val navLayout: LinearLayout? =
                            activity.findViewById(getIdByName(ID_NAV_TAB, activity))
                        if (navLayout == null) {
                            Logx.w("找不到 $ID_NAV_TAB")
                        } else {
                            // 只保留 index 0（首页），其余全隐藏；用 childCount 循环，
                            // 菜鸟以后加 Tab 也不用改代码
                            for (i in 1 until navLayout.childCount) {
                                navLayout.getChildAt(i).visibility = View.GONE
                            }
                            Logx.d("隐藏导航 Tab ${navLayout.childCount - 1} 个")
                        }
                    }.onFailure { Logx.e("隐藏导航 Tab 失败", it) }
                }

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
}
