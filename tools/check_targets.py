#!/usr/bin/env python3
"""核对模块里所有 hook 目标是否还存在于某个版本的菜鸟 APK 反编译产物里。

用法:
    # 先用 jadx 反编译样本
    JAVA_OPTS="-Xmx10g" jadx -j 8 --no-res -d samples/cainiao_src samples/cainiao_8.10.904.apk
    # 再跑校验
    python3 tools/check_targets.py samples/cainiao_src/sources

退出码 0 表示全部命中；1 表示有缺失（说明菜鸟改版了，需要按缺失项更新）。
"""
import os
import re
import sys

# class -> 需要的方法名列表（空列表表示只校验类是否存在）
TARGETS = {
    "com.cainiao.wireless.homepage.view.activity.HomePageActivity": ["onCreate"],
    "com.cainiao.wireless.homepage.view.activity.WelcomeActivity": ["onCreate", "requestMamaAndRtbSplash"],
    "com.cainiao.wireless.homepage.v9.HomeHeaderSection": ["processHeaderData"],
    "com.cainiao.wireless.homepage.v9.PackageListSection": ["bindPackageListData"],
    "com.cainiao.wireless.homepage.v9.CNRecommendSection": ["setMCNRecommendView", "getRealViewGroup"],
    "com.cainiao.wireless.homepage.v9.HomePageRecycleAdapter": ["setFooterView"],
    "com.cainiao.wireless.homepage.v9.GuideAdsSection": ["getBizDataCount"],
    "com.cainiao.wireless.homepage.view.widget.PackageTimeLineDecorateView": ["setData"],
    "com.cainiao.wireless.homepage.view.widget.bottom.NewBottomFloatBanner": ["init"],
    "com.cainiao.wireless.cubex.mvvm.view.CubeXLinearLayoutFragment": ["setEmpty"],
    "com.cainiao.wireless.cubex.mvvm.adapter.DXRecyclerViewAdapter": ["setData"],
    "com.cainiao.wireless.recommend.CNRecommendView": [
        "initView",
        "setInnerRecycleViewNestedScrollingEnabled",
        "setNeedHandleActionMoveEvent",
    ],
    "com.cainiao.wireless.widget.view.scroll.CNNestedScrollParent2Layout": ["setNestedItemView", "onNestedPreScroll"],
    "com.cainiao.commonlibrary.navigation.NavigationView": ["renderNavigationTabs"],
    "com.cainiao.commonlibrary.navigation.NavigationTabView": ["getKey"],
    "com.taobao.cainiao.logistic.response.model.LdAdsCommonEntity": [],
    "com.taobao.cainiao.logistic.ui.view.component.LogisticDetailBannerView": [],
    "com.taobao.cainiao.logistic.ui.view.component.LogisticDetailTANX_BannerView": [],
    "com.taobao.cainiao.logistic.ui.newview.LogisticDetailTemplateFragment": ["updateAdsInfo"],
}

# 资源 id 也要校验（底部导航栏）
RESOURCES = ["ll_navigation_tab_layout"]


def check_class(root, rel_path):
    return os.path.isfile(os.path.join(root, rel_path))


def has_member(path, name):
    with open(path, "r", encoding="utf-8", errors="ignore") as fh:
        body = fh.read()
    # 方法声明：`void foo(` / `public final void foo (` / `foo(` 都算
    return re.search(r"[ .]" + re.escape(name) + r"\s*\(", body) is not None


def main():
    if len(sys.argv) > 1:
        root = sys.argv[1]
    else:
        root = "samples/cainiao_src/sources"

    if not os.path.isdir(root):
        print(f"!! 反编译目录不存在: {root}")
        print("   先跑: JAVA_OPTS=-Xmx10g jadx -j 8 --no-res -d samples/cainiao_src <apk>")
        return 2

    missing = []
    for cls, methods in TARGETS.items():
        rel = cls.replace(".", os.sep) + ".java"
        path = os.path.join(root, rel)
        if not check_class(root, rel):
            missing.append(f"class {cls}")
            print(f"MISS  {cls}")
            continue
        bad = [m for m in methods if not has_member(path, m)]
        if bad:
            missing.extend(f"{cls}#{m}" for m in bad)
            print(f"MISS  {cls}  -> {', '.join(bad)}")
        else:
            print(f"OK    {cls}" + (f"  ({', '.join(methods)})" if methods else ""))

    # 资源 id
    r_file = None
    for dirpath, _dirnames, filenames in os.walk(root):
        if "R.java" in filenames:
            cand = os.path.join(dirpath, "R.java")
            with open(cand, "r", encoding="utf-8", errors="ignore") as fh:
                body = fh.read()
            if RESOURCES[0] in body:
                r_file = cand
                break
    if r_file:
        print(f"OK    resource {RESOURCES[0]}  ({r_file})")
    else:
        missing.append(f"resource {RESOURCES[0]}")
        print(f"MISS  resource {RESOURCES[0]}")

    print()
    if missing:
        print(f"共 {len(missing)} 项缺失，需要按菜鸟当前版本更新：")
        for m in missing:
            print("  - " + m)
        return 1

    print(f"全部 {len(TARGETS)} 个类 / {len(RESOURCES)} 个资源均命中。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
