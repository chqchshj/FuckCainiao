package io.github.duzhaokun123.fuckcainiao.features

import android.os.Handler
import android.os.Looper
import com.github.kyuubiran.ezxhelper.utils.hookAllConstructorAfter
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * H5 页面净化（「我的」= page.cainiao.com/cn-app-web/profile/index.html）。
 *
 * 实测结构（8.11.1125，1280x2772）：
 *
 *   .adm-pull-to-refresh-content
 *     ├─ [0] 头部（头像 / 常用驿站）                       h≈115
 *     └─ [1] 内容容器                                      h≈919
 *           ├─ [1.0] 顶部横幅（领话费 / 升级领券）
 *           ├─ [1.1] 裹酱积分 · 超时享 · 红包卡券
 *           ├─ [1.2] 常用功能
 *           ├─ [1.3] 我的钱包 · 绿色回收
 *           ├─ [1.4] 我的订单
 *           ├─ [1.5] 热门活动                                h≈254  ← 删
 *           └─ [1.6] .adm-swiper.adm-swiper-horizontal       h≈84   ← 热门活动下面的广告
 *
 * 页面是 React 渲染的，直接 removeChild 会让 React 在 commit 阶段找不到节点而报错，
 * 所以统一用 display:none（布局塌陷、React 的 virtual DOM 也保持完整），再加一个
 * MutationObserver，Tab 来回切、下拉刷新、重新渲染都不会把删掉的东西长回来。
 *
 * 配置：
 *   mineH5=true                              总开关
 *   mineH5Titles=热门活动                     按标题删整块（走标题文字，删它所在的区段）
 *   mineH5Selectors=.adm-swiper-horizontal    按 CSS 选择器删（限定在内容容器内）
 */
object H5CleanFeature {

    private const val CLS_UC_WEBVIEW = "com.uc.webview.export.WebView"
    private const val TARGET_URL = "profile/index.html"
    private val CB_TYPE = android.webkit.ValueCallback::class.java

    private val CLEAN_JS_TEMPLATE = """
(function(){
  if (location.href.indexOf('__URL__') < 0) return '{"skip":1}';
  if (window.__fcH5) { if (window.__fcClean) window.__fcClean(); return '{"already":1}'; }
  window.__fcH5 = 1;
  var TITLES = __TITLES__;
  var SELECTORS = __SELECTORS__;
  function content(){
    var c = document.querySelector('.adm-pull-to-refresh-content');
    if (!c) return null;
    return c.children.length > 1 ? c.children[1] : c;
  }
  function hide(el, why){
    if (!el || el.getAttribute('data-fc-hidden') === why) return;
    el.style.display = 'none';
    el.setAttribute('data-fc-hidden', why);
  }
  function sectionOf(node, box){
    var p = node;
    while (p && p.parentElement !== box) p = p.parentElement;
    return (p && p.parentElement === box) ? p : null;
  }
  window.__fcClean = function(){
    try {
      var box = content();
      if (!box) return 0;
      var hits = 0;
      if (TITLES.length) {
        var all = box.querySelectorAll('*');
        for (var i = 0; i < all.length; i++) {
          var el = all[i];
          if (el.children.length) continue;
          var t = (el.textContent || '').trim();
          if (!t) continue;
          for (var k = 0; k < TITLES.length; k++) {
            if (t.indexOf(TITLES[k]) === 0) {
              var sec = sectionOf(el, box);
              if (sec) { hide(sec, 'title'); hits++; }
            }
          }
        }
      }
      for (var s = 0; s < SELECTORS.length; s++) {
        var nodes = box.querySelectorAll(SELECTORS[s]);
        for (var n = 0; n < nodes.length; n++) { hide(nodes[n], 'sel'); hits++; }
      }
      return hits;
    } catch (e) { return -1; }
  };
  window.__fcClean();
  var mo = new MutationObserver(function(){
    if (window.__fcTimer) clearTimeout(window.__fcTimer);
    window.__fcTimer = setTimeout(function(){ window.__fcClean(); }, 120);
  });
  mo.observe(document.body, { childList: true, subtree: true });
  return '{"installed":1}';
})()
    """.trim()

    fun install() = Hooks.feature("h5.clean") {
        if (!Cfg.bool("mineH5", true)) {
            Hooks.mark("mineH5=false 不做 H5 净化")
            return@feature
        }

        val cls = loadClassOrNull(CLS_UC_WEBVIEW)
        if (cls == null) {
            Hooks.mark("$CLS_UC_WEBVIEW 不存在")
            return@feature
        }

        val js = buildJs()
        cls.hookAllConstructorAfter { param -> scheduleInject(param.thisObject, js) }
        Hooks.mark("UC WebView 注入 H5 净化脚本（$TARGET_URL）")
    }

    private fun buildJs(): String {
        val titles = csv(Cfg.str("mineH5Titles", "热门活动")).joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
        val selectors = csv(Cfg.str("mineH5Selectors", ".adm-swiper-horizontal"))
            .joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
        return CLEAN_JS_TEMPLATE
            .replace("__URL__", TARGET_URL)
            .replace("__TITLES__", "[$titles]")
            .replace("__SELECTORS__", "[$selectors]")
            .replace("\n", " ")
    }

    private fun scheduleInject(webView: Any, js: String) {
        val handler = Handler(Looper.getMainLooper())
        // 页面是 SPA，首次注入可能早于渲染完成；重复注入是幂等的（window.__fcH5 守卫）
        listOf(2500L, 6000L, 11000L, 18000L, 30000L).forEach { delay ->
            handler.postDelayed({ evalJs(webView, js) }, delay)
        }
    }

    private fun evalJs(webView: Any, js: String) {
        runCatching {
            val callback = android.webkit.ValueCallback<String> { value ->
                val v = value.orEmpty()
                if (v.contains("installed") || v.contains("err")) Logx.d("h5Clean: $v")
            }
            webView.javaClass
                .getMethod("evaluateJavascript", String::class.java, CB_TYPE)
                .invoke(webView, js, callback)
        }.onFailure { Logx.w("h5Clean 注入失败: ${it.message}") }
    }

    private fun csv(raw: String): List<String> =
        raw.split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }
}
