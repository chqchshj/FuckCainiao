package io.github.chqchshj.fuckcainiao

import android.app.Application
import com.github.kyuubiran.ezxhelper.init.EzXHelperInit
import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.hookAfter
import com.github.kyuubiran.ezxhelper.utils.loadClass
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.callbacks.XC_LoadPackage
import io.github.chqchshj.fuckcainiao.core.Cfg
import io.github.chqchshj.fuckcainiao.core.Hooks
import io.github.chqchshj.fuckcainiao.core.Logx
import io.github.chqchshj.fuckcainiao.features.FeedsFeature
import io.github.chqchshj.fuckcainiao.features.HeaderFeature
import io.github.chqchshj.fuckcainiao.features.H5CleanFeature
import io.github.chqchshj.fuckcainiao.features.HomeTabsFeature
import io.github.chqchshj.fuckcainiao.features.LogisticsFeature
import io.github.chqchshj.fuckcainiao.features.MineFeature
import io.github.chqchshj.fuckcainiao.features.PackageListFeature
import io.github.chqchshj.fuckcainiao.features.SectionsFeature
import io.github.chqchshj.fuckcainiao.features.SplashFeature
import io.github.chqchshj.fuckcainiao.features.WebProbeFeature

class XposedInit : IXposedHookLoadPackage, IXposedHookZygoteInit {

    companion object {
        private const val PKG_CAINIAO = "com.cainiao.wireless"
        private const val CLS_APPLICATION = "android.app.Application"
    }

    @Volatile
    private var installed = false

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != PKG_CAINIAO) return

        EzXHelperInit.initHandleLoadPackage(lpparam)
        EzXHelperInit.setLogTag(Logx.TAG)

        // 等 Application.onCreate 再装 hook：
        //   1) 这时 AndroidAppHelper.currentApplication() 可用，配置文件读得到、默认配置写得进去
        //   2) Application.onCreate 早于任何 Activity.onCreate，业务类都还没开始跑，装 hook 不会晚
        loadClass(CLS_APPLICATION)
            .findMethod { name == "onCreate" && parameterTypes.isEmpty() }
            .hookAfter { installAll(lpparam.processName) }
    }

    private fun installAll(processName: String) {
        if (installed) return
        installed = true

        Logx.enabled = Cfg.bool("log", true)
        Logx.i("FuckCainiao ${AboutEntry.versionText()} -> $processName")

        // 每个 feature 独立容错：某个类改名只会让对应 feature 失效，不会连累其它 hook
        HomeTabsFeature.install()
        FeedsFeature.install()
        HeaderFeature.install()
        PackageListFeature.install()
        SectionsFeature.install()
        MineFeature.install()
        H5CleanFeature.install()
        LogisticsFeature.install()
        SplashFeature.install()
        WebProbeFeature.install()
        AboutEntry.install()

        Logx.i("install done: ${Hooks.okCount()}/${Hooks.totalCount()}\n${Hooks.report()}")
    }

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        EzXHelperInit.initZygote(startupParam)
    }
}
