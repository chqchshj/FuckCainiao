package io.github.duzhaokun123.fuckcainiao.features

import android.view.View
import com.github.kyuubiran.ezxhelper.utils.findAllMethods
import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.getObjectOrNull
import com.github.kyuubiran.ezxhelper.utils.hookAfter
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/** 物流详情页里的广告位：横幅 banner、TANX banner、红包浮层 */
object LogisticsFeature {

    private const val CLS_ADS_ENTITY = "com.taobao.cainiao.logistic.response.model.LdAdsCommonEntity"
    private const val CLS_DETAIL_BANNER = "com.taobao.cainiao.logistic.ui.view.component.LogisticDetailBannerView"
    private const val CLS_TANX_BANNER = "com.taobao.cainiao.logistic.ui.view.component.LogisticDetailTANX_BannerView"
    private const val CLS_DETAIL_TEMPLATE = "com.taobao.cainiao.logistic.ui.newview.LogisticDetailTemplateFragment"

    fun install() = Hooks.feature("logistics.ads") {
        if (!Cfg.bool("ads", true)) {
            Hooks.mark("ads=false 不处理")
            return@feature
        }

        val adsEntity = loadClassOrNull(CLS_ADS_ENTITY)
        if (adsEntity == null) {
            Hooks.mark("$CLS_ADS_ENTITY 不存在，跳过广告位处理")
            return@feature
        }

        loadClassOrNull(CLS_DETAIL_BANNER)
            ?.findAllMethods { paramCount == 1 && parameterTypes[0] == adsEntity }
            ?.hookBefore { it.args[0] = null }
        Hooks.mark("LogisticDetailBannerView(*, LdAdsCommonEntity) -> null")

        loadClassOrNull(CLS_TANX_BANNER)
            ?.findMethod { paramCount == 1 && parameterTypes[0] == adsEntity }
            ?.hookBefore { it.args[0] = null }
        Hooks.mark("LogisticDetailTANX_BannerView(*, LdAdsCommonEntity) -> null")

        loadClassOrNull(CLS_DETAIL_TEMPLATE)
            ?.findMethod { name == "updateAdsInfo" }
            ?.hookAfter { param ->
                runCatching {
                    val self = param.thisObject
                    self.getObjectOrNull("mLogisticRedPacketViewStub")
                        ?.let { it as? View }
                        ?.let { it.visibility = View.GONE }
                }.onFailure { Logx.w("隐藏红包浮层失败: ${it.message}") }
            }
        Hooks.mark("LogisticDetailTemplateFragment.updateAdsInfo 隐藏红包浮层")
    }
}
