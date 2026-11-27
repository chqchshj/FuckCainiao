package io.github.duzhaokun123.fuckcainiao

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import com.github.kyuubiran.ezxhelper.utils.findAllMethods
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * 「我的 → 关于 FuckCainiao」入口。
 *
 * 弹窗里除了版本号，还会显示各 feature 的安装结果和当前配置 —— 出问题时截个图就能定位
 * 是哪个 hook 没挂上，不用再让用户捞 logcat。
 */
object AboutEntry {

    const val URL_ABOUT = "guoguo://go/about_fuck_cainiao"
    private const val DONATE_URL = "https://duzhaokun123.github.io/donate/"

    fun versionText(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun install() = Hooks.feature("about.entry") {
        Activity::class.java
            .findAllMethods { name == "startActivity" && parameterTypes.firstOrNull()?.name == "android.content.Intent" }
            .hookBefore { param ->
                val intent = param.args[0] as? Intent ?: return@hookBefore
                if (intent.dataString?.startsWith(URL_ABOUT) != true) return@hookBefore

                // 拦截掉：不真的去 startActivity，弹窗关掉就结束，不会顺手把页面关掉
                param.result = null

                val activity = param.thisObject as? Activity ?: return@hookBefore
                runCatching { showDialog(activity) }
                    .onFailure { Logx.e("显示关于弹窗失败", it) }
            }
    }

    private fun showDialog(activity: Activity) {
        val message = buildString {
            append("版本 ").append(versionText()).append("\n\n")
            append("【hook 状态】\n").append(Hooks.report()).append("\n\n")
            append("【当前配置】\n").append(Cfg.snapshot()).append("\n\n")
            append("配置文件：\n/sdcard/Android/data/com.cainiao.wireless/files/fuckcainiao.conf")
        }

        AlertDialog.Builder(activity)
            .setTitle("关于 FuckCainiao")
            .setMessage(message)
            .setPositiveButton("捐赠") { _, _ ->
                runCatching {
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(DONATE_URL))
                    )
                }
            }
            .setNegativeButton(android.R.string.ok, null)
            .show()
    }
}
