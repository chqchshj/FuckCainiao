package io.github.duzhaokun123.fuckcainiao.core

import android.util.Log
import de.robv.android.xposed.XposedBridge

/**
 * 统一日志出口。同时写 logcat 和 LSPosed 日志，方便无 root / LSPatch 环境下排查。
 * 开关由配置文件里的 log= 控制（默认开）。
 */
object Logx {
    const val TAG = "FuckCainiao"

    @Volatile
    var enabled: Boolean = true

    fun d(msg: String) {
        if (!enabled) return
        runCatching { Log.d(TAG, msg) }
        runCatching { XposedBridge.log("$TAG: $msg") }
    }

    fun i(msg: String) = d(msg)

    fun w(msg: String) {
        runCatching { Log.w(TAG, msg) }
        runCatching { XposedBridge.log("$TAG W: $msg") }
    }

    fun e(msg: String, t: Throwable? = null) {
        runCatching { Log.e(TAG, msg, t) }
        runCatching {
            XposedBridge.log("$TAG E: $msg" + (t?.let { "\n" + Log.getStackTraceString(it) } ?: ""))
        }
    }
}
