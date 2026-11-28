package io.github.duzhaokun123.fuckcainiao.features

import android.os.Handler
import android.os.Looper
import com.github.kyuubiran.ezxhelper.utils.hookAllConstructorAfter
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * UC WebView 探针：摸清 H5 页面的 DOM 结构（「我的」= page.cainiao.com/cn-app-web/profile）。
 *
 * 只做侦察，不隐藏任何东西。JS 只在 profile 页跑，先列出滚动容器下每个区块（tag/class/位置/文字），
 * 再把「热门活动」标题向上 6 层的祖先链打出来，用来确定要删哪一层容器。
 * 默认关闭，webProbe=true 才装。
 */
object WebProbeFeature {

    private const val CLS_UC_WEBVIEW = "com.uc.webview.export.WebView"
    private const val TARGET_URL = "profile/index.html"
    private const val KEYWORD = "热门活动"
    private val CB_TYPE = android.webkit.ValueCallback::class.java

    @Volatile
    private var lastHash = 0

    private val OUTLINE_JS = """
(function(){
  try{
    if (location.href.indexOf('$TARGET_URL') < 0) return '{"skip":1}';
    var root = document.querySelector('.adm-pull-to-refresh-content') || document.body;
    function desc(el, d, path){
      var r = el.getBoundingClientRect();
      var t = (el.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 42);
      var cls = (typeof el.className === 'string') ? el.className : '';
      return { d: d, path: path, tag: el.tagName, id: el.id || '', cls: cls.slice(0, 48),
               top: Math.round(r.top), h: Math.round(r.height), text: t };
    }
    var out = { url: location.href.split('?')[0], sections: [] };
    var kids = root.children;
    for (var i = 0; i < kids.length && i < 20; i++){
      var c = kids[i];
      out.sections.push(desc(c, 1, '' + i));
      if (c.getBoundingClientRect().height < 40) continue;
      var g = c.children;
      for (var j = 0; j < g.length && j < 25; j++){
        out.sections.push(desc(g[j], 2, i + '.' + j));
      }
    }
    return JSON.stringify(out);
  }catch(e){ return '{"err":"' + e + '"}'; }
})()
    """.trim()

    fun install() = Hooks.feature("web.probe") {
        if (!Cfg.bool("webProbe", false)) {
            Hooks.mark("webProbe=false 不装探针")
            return@feature
        }
        val cls = loadClassOrNull(CLS_UC_WEBVIEW)
        if (cls == null) {
            Hooks.mark("$CLS_UC_WEBVIEW 不存在")
            return@feature
        }
        cls.hookAllConstructorAfter { param -> scheduleProbe(param.thisObject) }
        Hooks.mark("UC WebView 构造后延迟注入 DOM 结构探针")
    }

    private fun scheduleProbe(webView: Any) {
        val handler = Handler(Looper.getMainLooper())
        listOf(3000L, 7000L, 12000L, 18000L, 26000L).forEach { delay ->
            handler.postDelayed({ evalJs(webView, OUTLINE_JS) }, delay)
        }
    }

    private fun evalJs(webView: Any, js: String) {
        runCatching {
            val callback = android.webkit.ValueCallback<String> { value ->
                val v = value.orEmpty()
                if (v.isNotEmpty() && v != "null" && !v.contains("\"skip\":1")) {
                    val h = v.hashCode()
                    if (h != lastHash) {
                        lastHash = h
                        Logx.d("webOutline: $v")
                    }
                }
            }
            webView.javaClass
                .getMethod("evaluateJavascript", String::class.java, CB_TYPE)
                .invoke(webView, js, callback)
        }.onFailure { Logx.w("webProbe 注入失败: ${it.message}") }
    }
}
