package io.github.duzhaokun123.fuckcainiao.features

import android.app.Activity
import com.github.kyuubiran.ezxhelper.utils.findAllMethods
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.hookReturnConstant
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/** 启动页与开屏广告 */
object SplashFeature {

    private const val CLS_WELCOME = "com.cainiao.wireless.homepage.view.activity.WelcomeActivity"

    fun install() = Hooks.feature("splash") {
        if (!Cfg.bool("splash", true)) {
            Hooks.mark("splash=false 不处理")
            return@feature
        }

        val cls = loadClassOrNull(CLS_WELCOME)
        if (cls == null) {
            Hooks.mark("WelcomeActivity 不存在，跳过")
            return@feature
        }

        // 热启动时直接结束欢迎页
        cls.findAllMethods { name == "onCreate" }
            .hookBefore { param ->
                val activity = param.thisObject as? Activity ?: return@hookBefore
                if (activity.intent?.getBooleanExtra("isHotLaunch", false) == true) {
                    activity.finish()
                }
            }
        Hooks.mark("WelcomeActivity.onCreate 热启动直接 finish")

        // 不请求开屏素材
        cls.findAllMethods { name == "requestMamaAndRtbSplash" }
            .hookReturnConstant(false)
        Hooks.mark("WelcomeActivity.requestMamaAndRtbSplash -> false")
    }
}
