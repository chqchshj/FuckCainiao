package io.github.duzhaokun123.fuckcainiao.core

/**
 * hook 注册框架。
 *
 * 旧版本的做法是一条大函数从头串到尾，任何一个 loadClass 失败都会让后面所有 hook 全部失效 ——
 * 菜鸟一改类名，模块就整体“看起来还在但已经不管用”。这里每个 feature 独立 try/catch，
 * 互不影响，并且把安装结果记录下来，在“关于”弹窗里可以直接看到哪些 feature 生效了。
 */
object Hooks {

    private val results = LinkedHashMap<String, String>()

    fun feature(name: String, block: () -> Unit) {
        try {
            block()
            results[name] = "ok"
            Logx.d("feature[$name] installed")
        } catch (t: Throwable) {
            results[name] = "fail: ${t.javaClass.simpleName}: ${t.message}"
            Logx.e("feature[$name] install failed", t)
        }
    }

    /** 记录一条具体的注入点，纯粹为了日志可读性 */
    fun mark(what: String) {
        Logx.d("  - $what")
    }

    fun report(): String = buildString {
        append("已安装 feature：\n")
        results.forEach { (k, v) ->
            append(if (v == "ok") "✔ " else "✘ ").append(k)
            if (v != "ok") append("  (").append(v).append(')')
            append('\n')
        }
    }.trimEnd()

    fun okCount(): Int = results.count { it.value == "ok" }

    fun totalCount(): Int = results.size
}
