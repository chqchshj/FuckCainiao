package io.github.duzhaokun123.fuckcainiao.features

import android.view.View
import com.github.kyuubiran.ezxhelper.utils.findMethod
import com.github.kyuubiran.ezxhelper.utils.findMethodOrNull
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.loadClass
import com.github.kyuubiran.ezxhelper.utils.loadClassOrNull
import com.github.kyuubiran.ezxhelper.utils.paramCount
import io.github.duzhaokun123.fuckcainiao.core.Cfg
import io.github.duzhaokun123.fuckcainiao.core.Hooks
import io.github.duzhaokun123.fuckcainiao.core.Logx

/**
 * 首页「猜你喜欢」推荐流（CNRecommendView / CNRecommendSection）处理。
 *
 * === 旧版为什么会“上滑之后页面不对” ===
 *
 * 菜鸟 v9 首页的结构是：
 *
 *   CNNestedScrollParent2Layout
 *     ├── mParentRecyclerView  = 首页包裹列表（RecyclerView）
 *     └── mNestedItemView      = 推荐流条目 CNRecommendView（作为列表 footer）
 *           └── mChildRecyclerView = 推荐流内部的 RecyclerView
 *
 * 上滑时父容器在 onNestedPreScroll() 里自己做“父子接力”：
 *
 *   if (mNestedItemView != null && mNestedItemView.isAttachedToWindow() && ...) {
 *       if (view == mParentRecyclerView) handleParentRecyclerViewScroll(offset, dy, consumed)
 *   }
 *   ...
 *   if (i <= judgeDistance && dy > 0) {          // 推荐流已经滚到顶部附近
 *       if (mChildRecyclerView.canScrollVertically(1)) mChildRecyclerView.scrollBy(0, dy)
 *       consumed[1] = dy                          // 不管谁滚了，手势都算被吃掉
 *   }
 *
 * 旧模块把 CNRecommendView 设成 GONE，但视图仍然作为 footer 挂在列表里，所以
 * isAttachedToWindow() 依然为 true，接力逻辑照跑；于是上滑的手势被滚动一个“看不见的”
 * 子 RecyclerView 全部消费掉 —— 表现就是：上滑到推荐流位置后页面卡住 / 不动 / 回弹 /
 * 只剩一片空白占位。
 *
 * === 现在的做法 ===
 *
 * 让 CNRecommendSection 回到 App 自己就有的“没有推荐流视图”分支（mCNRecommendView == null）：
 *   - onCreateViewHolder() -> new CubeXViewHolder(new View(context))   高度 0 的占位
 *   - getRealViewGroup()   -> new View(context)                      从未 attach
 * 于是 onNestedPreScroll() 里的 isAttachedToWindow() 直接为 false，整段接力逻辑被跳过，
 * 父列表用自己的嵌套滚动，滚到包裹列表底部就自然停下 —— 没有空白，也没有吃掉手势。
 */
object FeedsFeature {

    private const val CLS_SECTION = "com.cainiao.wireless.homepage.v9.CNRecommendSection"
    private const val CLS_ADAPTER = "com.cainiao.wireless.homepage.v9.HomePageRecycleAdapter"
    private const val CLS_RECOMMEND_VIEW = "com.cainiao.wireless.recommend.CNRecommendView"
    private const val CLS_NESTED_LAYOUT = "com.cainiao.wireless.widget.view.scroll.CNNestedScrollParent2Layout"

    fun install() = Hooks.feature("home.feeds") {
        when (val mode = Cfg.str("feeds", "off").lowercase()) {
            "keep" -> Hooks.mark("feeds=$mode 推荐流保持原样")

            "hide" -> {
                // 旧版行为，只留作对照验证
                loadClass(CLS_RECOMMEND_VIEW)
                    .findMethod { name == "initView" }
                    .hookBefore { (it.thisObject as View).visibility = View.GONE }
                Hooks.mark("feeds=hide: CNRecommendView.initView -> GONE（旧行为）")
            }

            else -> detachFeeds(mode)
        }
    }

    /** 彻底把推荐流条目从首页列表里摘掉 */
    private fun detachFeeds(mode: String) {
        Hooks.mark("feeds=$mode 摘除推荐流条目")

        // 1) 核心：section 侧不再持有 CNRecommendView
        loadClass(CLS_SECTION)
            .findMethod { name == "setMCNRecommendView" && paramCount == 1 }
            .hookBefore { it.args[0] = null }
        Hooks.mark("CNRecommendSection.setMCNRecommendView -> null（走 App 自带的空占位分支）")

        // 2) 双保险：adapter 侧不再注入 footer
        loadClassOrNull(CLS_ADAPTER)
            ?.findMethodOrNull { name == "setFooterView" && paramCount == 1 }
            ?.hookBefore { it.args[0] = null }
        Hooks.mark("HomePageRecycleAdapter.setFooterView -> null")

        // 3) 兜底：不可见或没挂上窗口的 nested item view 不参与父子接力
        loadClassOrNull(CLS_NESTED_LAYOUT)
            ?.findMethodOrNull { name == "setNestedItemView" && paramCount == 1 }
            ?.hookBefore { param ->
                val v = param.args[0] as? View ?: return@hookBefore
                if (v.visibility != View.VISIBLE || !v.isAttachedToWindow) {
                    param.args[0] = null
                    Logx.d("nestedItemView 不可用（visibility=${v.visibility}, attached=${v.isAttachedToWindow}），切断滚动接力")
                }
            }
        Hooks.mark("CNNestedScrollParent2Layout.setNestedItemView 过滤不可用视图")

        // 4) 其它入口（物流详情页等）里的推荐流保持隐藏，和旧版表现一致
        val cls = loadClassOrNull(CLS_RECOMMEND_VIEW)
        cls?.findMethodOrNull { name == "initView" }
            ?.hookBefore { (it.thisObject as View).visibility = View.GONE }

        // 5) 切断内部列表的滚动与手势接管，杜绝漏网实例变成死区
        cls?.findMethodOrNull { name == "setInnerRecycleViewNestedScrollingEnabled" && paramCount == 1 }
            ?.hookBefore { it.args[0] = false }
        cls?.findMethodOrNull { name == "setNeedHandleActionMoveEvent" && paramCount == 1 }
            ?.hookBefore { it.args[0] = false }
        Hooks.mark("CNRecommendView 内部列表禁用嵌套滚动/手势接管")
    }
}
