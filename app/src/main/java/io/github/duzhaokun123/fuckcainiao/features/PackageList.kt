package io.github.duzhaokun123.fuckcainiao.features

import com.github.kyuubiran.ezxhelper.utils.findField
import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.getObjectOrNull
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/** 首页包裹列表 / 时间轴 / 引导广告位 */
object PackageListFeature {

    /** 列表里的“去寄件/去取件”动作卡片，属于运营位 */
    private const val BIZZ_TYPE_ACTION_CARD = "PKG_ACTION_CARD"
    private const val CLS_PACKAGE_LIST_SECTION = "com.cainiao.wireless.homepage.v9.PackageListSection"
    private const val CLS_TIMELINE_DECORATE = "com.cainiao.wireless.homepage.view.widget.PackageTimeLineDecorateView"
    private const val CLS_GUIDE_ADS_SECTION = "com.cainiao.wireless.homepage.v9.GuideAdsSection"

    fun install() = Hooks.feature("home.packageList") {
        // 1) 包裹列表里的运营卡片
        loadClassOrNull(CLS_PACKAGE_LIST_SECTION)
            ?.findMethod { name == "bindPackageListData" && paramCount == 1 }
            ?.hookBefore { param ->
                val data = param.args[0] as? MutableList<*> ?: return@hookBefore
                val removed = data.removeAll { it?.getObjectOrNull("bizzType") == BIZZ_TYPE_ACTION_CARD }
                if (removed) Logx.d("移除 $BIZZ_TYPE_ACTION_CARD 卡片")
            }
        Hooks.mark("PackageListSection.bindPackageListData 过滤 $BIZZ_TYPE_ACTION_CARD")

        // 2) 时间轴上的角标图标
        loadClassOrNull(CLS_TIMELINE_DECORATE)
            ?.findMethod { name == "setData" }
            ?.hookBefore { param ->
                val data = param.args.getOrNull(0) ?: return@hookBefore
                if (data.getObjectOrNull("tagIconList") != null) {
                    runCatching {
                        data.javaClass.findField { name == "tagIconList" }
                            .set(data, arrayListOf<Any>())
                    }.onFailure { Logx.w("清空 tagIconList 失败: ${it.message}") }
                }
            }
        Hooks.mark("PackageTimeLineDecorateView.setData 清空 tagIconList")

        // 3) 引导广告位不占位
        loadClassOrNull(CLS_GUIDE_ADS_SECTION)
            ?.findMethod { name == "getBizDataCount" }
            ?.hookBefore { it.result = 0 }
        Hooks.mark("GuideAdsSection.getBizDataCount -> 0")

        // 4) 首页底部悬浮 banner
        if (Cfg.str("floatBanner", "hide").lowercase() != "keep") {
            loadClassOrNull("com.cainiao.wireless.homepage.view.widget.bottom.NewBottomFloatBanner")
                ?.findMethod { name == "init" }
                ?.hookBefore {
                    // init() 是 void：置空 result 等价于跳过原方法，视图就不会被 inflate 出来，
                    // 也就不会有任何悬浮内容。旧版用的是同样的手法。
                    it.result = null
                }
            Hooks.mark("NewBottomFloatBanner.init 跳过")
        }
    }
}
