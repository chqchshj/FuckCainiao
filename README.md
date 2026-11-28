# FuckCainiao

菜鸟（`com.cainiao.wireless`）界面净化 Xposed 模块。

本仓库是 [duzhaokun123/FuckCainiao](https://github.com/duzhaokun123/FuckCainiao) 的维护分支（fork）。
上游从 0.2.1（菜鸟 8.10.825）之后没有继续跟进，这里按当前菜鸟版本重新对齐并修掉了若干布局问题。

- 包名：`io.github.chqchshj.fuckcainiao`（独立发布包，与上游 `io.github.duzhaokun123.fuckcainiao` 不冲突）
- 当前版本：**1.0.0**（versionCode 1）
- 对齐样本：菜鸟 **8.11.1125**（versionCode 479，Redmi K90 / Android 17 实机验证）
- 最低 Android：24；作用域：`com.cainiao.wireless`

> **换包名说明**：0.3.x 沿用的是上游包名，那个包名在 LSPosed 仓库里属于上游，只能显示上游的 0.2.0。
> 为了让这个维护版能独立出现在 LSPosed 模块仓库、也方便别人装，从 1.0.0 起改用
> `io.github.chqchshj.fuckcainiao`，签名也换成本仓库的发布密钥。**升级时请先卸载旧的
> `io.github.duzhaokun123.fuckcainiao`**（两者同时启用会对同一个 App 重复 hook）。

| 版本 | 菜鸟版本 | 内容 |
|:--|:--|:--|
| 0.3.4 | 8.11.1125 | 「我的」H5 页去掉热门活动与横幅广告（WebView JS 注入） |
| 0.3.2 | 8.10.904 | 「我的」DX 页按 group 过滤（8.11 已改 H5，此逻辑保留给其它 DX 页面） |
| 0.3.1 | 8.10.904 | 恢复「我的」Tab，Tab 过滤改为按 key |
| 0.3.0 | 8.10.904 | 修复上滑死区、hook 框架重构、运行配置、目标校验脚本 |

## 0.3.4 做了什么

### 发现：「我的」不是原生页面，是 H5

用 adb 连真机（8.11.1125）一看，底部 Tab 的 key 是 `personal_center_h5`，点进去是
`com.uc.webview.export.WebView`（WindVane + UC 内核），页面来自：

```
https://page.cainiao.com/cn-app-web/profile/index.html?...&source=tab4
```

React + antd-mobile 渲染，服务端配置驱动。所以 0.3.2 那套按 DX group 过滤的逻辑根本不会触发
（`DXRecyclerViewAdapter.setData` 在这个页面不调用），热门活动当然还在。

### DOM 实测结构（1280×2772）

```
.adm-pull-to-refresh-content
  ├─ [0] 头部（头像 / 常用驿站）                        h≈115
  └─ [1] 内容容器                                       h≈919
        ├─ [1.0] 顶部横幅（领话费 / 升级领券）
        ├─ [1.1] 裹酱积分 · 超时享 · 红包卡券 · 寄件优惠
        ├─ [1.2] 常用功能
        ├─ [1.3] 我的钱包 · 绿色回收
        ├─ [1.4] 我的订单
        ├─ [1.5] 热门活动                                 h≈254  ← 删
        └─ [1.6] .adm-swiper.adm-swiper-horizontal         h≈84   ← 热门活动下面的广告
```

### 做法

往 UC WebView 注入一段 JS，在 `renderNavigationTabs` 之后的页面里运行：

- 找文字以 `热门活动` 开头的叶子节点，向上走到内容是容器的直接子节点（也就是 `[1.5]` 那一段），
  `display: none`
- 内容容器内命中 `.adm-swiper-horizontal` 的节点（`[1.6]` 那条横幅广告）一并 `display: none`
- 挂 `MutationObserver`（childList + subtree，120ms 防抖），Tab 来回切、下拉刷新、React 重新
  commit 都会重新套一遍，不会长回来

**为什么用 `display:none` 而不是 `remove()`**：页面是 React 渲染的，直接从 DOM 删节点会让
React 在后续 commit 时找不到它管理的节点而抛错/白屏。`display:none` 既塌陷布局，又保持
virtual DOM 完整。这个取舍是在真机上验证过的。

配置：

```properties
mineH5=true
mineH5Titles=热门活动
mineH5Selectors=.adm-swiper-horizontal
```

### 顺带留了个 DOM 探针

`webProbe=true` 会往 UC WebView 注入结构探测脚本，把页面区块树（层级 / class / 位置 / 文字）
打到日志（tag `FuckCainiao`）。下次「我的」又改版，先开探针 dump 一遍，再改
`mineH5Titles` / `mineH5Selectors` 就行，不用重新逆向。

## 0.3.2 做了什么

### 「我的」页面按 group 精确净化

「我的」整页是 DX 动态渲染的一个 JSONArray，每个元素是一个 group（`group_id` / `group_type` /
`group_title` + `template` / `materialContentMapper`），运营位全在服务端下发，代码里既没有
"热门活动" 字符串也没有固定类名，所以只能按 group 字段过滤：

- `mineRemoveTitles=热门活动`：`group_title` 含该词就整组删（标题可能嵌在
  `materialContentMapper` / `template` 里，所以同时做字段匹配和原始 JSON 兜底匹配）
- `mineRemoveGroups=`：按 `group_id` 精确删，填菜鸟下发的真实 id
- `mineRemoveTypes=ad,banner,promotion,promo,ads,advert`：`group_type` 按分隔符切 token 精确匹配

`group_type` 特意没有用子串匹配——`head` 结尾也是 `ad`，子串匹配会把页头整组砍掉，这个坑在
0.3.2 开发时踩过。另外 `entertainment`（休闲娱乐）和 `bottom_place_holder`（底部 banner）
继续沿用原来的规则。

### 分组结构 dump

第一次渲染「我的」时会把这些内容写到：

```
/sdcard/Android/data/com.cainiao.wireless/files/mine_page.json
```

同时往日志（tag `FuckCainiao`）打一行 `id=… type=… title=… template=…` 清单。如果某个运营位
标题不在 `mineRemoveTitles` 里、类型也不带 ad/banner，就从这份 dump 里找到它的 `group_id`，
填进 `mineRemoveGroups` 即可精确删除。dump 开关：`mineDump=true

# H5 页面净化（我的 = page.cainiao.com/cn-app-web/profile）
mineH5=true
mineH5Titles=热门活动
mineH5Selectors=.adm-swiper-horizontal`。

## 0.3.1 做了什么

### 恢复「我的」Tab，Tab 过滤改成按 key

菜鸟的底部 Tab 不是写死在布局里的：`NavigationView.renderNavigationTabs(scene)` 每次从
`NavigationTabDefaultConfig` / 服务端配置取 key 列表（`homepage`、`hudong`、`im`、`personal_center_h5`、
`personal_center`、`all_packagelist`、`cainiao_score` …），再动态 `addView` 到 `ll_navigation_tab_layout`。

旧版（以及 0.3.0）是 `getChildAt(1..n) → GONE`，纯按下标砍——菜鸟一换顺序就砍错，还把「我的」一起砍了。
现在改成 hook `renderNavigationTabs` 之后按 key 过滤：

- 保留 token：`home`（= `homepage*`）、`mine`（= `personal_center*` / `mine` / `my`）、`im`、`hudong`、`score`，也可以直接写菜鸟原始 key
- 默认 `navTabs=home,mine`：首页 + 我的
- 每次导航重建（`refreshNavigation*`）都会重新应用，不会刷新之后又变回去
- 认不出「我的」的 key 时退回“保留最后一个 Tab”，不会两头都砍掉
- 旧配置里的 `navTabs=hide` 按新默认（首页 + 我的）解释

## 0.3.0 做了什么

### 1. 修复「上滑之后页面不对」（主要变更）

菜鸟 v9 首页是两层嵌套滚动：

```
CNNestedScrollParent2Layout
  ├── mParentRecyclerView   首页包裹列表
  └── mNestedItemView       推荐流条目 CNRecommendView（作为列表 footer）
        └── mChildRecyclerView  推荐流内部列表
```

上滑时父容器在 `onNestedPreScroll()` 里手动做父子接力。旧版模块用
`CNRecommendView.initView -> visibility = GONE` 把推荐流藏掉，但视图仍然挂在列表 footer 上，
`isAttachedToWindow()` 依旧为 true，接力逻辑照常执行 —— 于是一段上滑手势被**看不见的子列表**
全部消费掉（`consumed[1] = dy`），表现为：滑到推荐流位置后列表不动 / 卡住 / 回弹 / 留一片空白占位。

现在的做法是让 `CNRecommendSection` 回到 App 自己就有的「没有推荐流视图」分支：

- `CNRecommendSection.setMCNRecommendView(view)` → 强制传 `null`
- 于是 `onCreateViewHolder()` 走 `new View(context)`（0 高度占位），`getRealViewGroup()` 也返回一个从未 attach 的 View
- `onNestedPreScroll()` 里 `mNestedItemView.isAttachedToWindow()` 直接为 false，整段接力逻辑被跳过
- 列表用自己的嵌套滚动，滚到包裹列表底部自然停下：没有空白，也没有被吃掉的手势

另外加了两道兜底：`HomePageRecycleAdapter.setFooterView` 不再注入 footer；
`CNNestedScrollParent2Layout.setNestedItemView` 会过滤掉不可见的视图。

### 2. 容错与可维护性

- 每个 feature 独立 `try/catch`。旧版是一条大函数串到底，任何一个 `loadClass` 失败都会让后面所有
  hook 静默失效；现在单个类改名只会让对应 feature 掉线，其它照常工作。
- hook 统一等 `Application.onCreate` 之后再装：此时进程上下文可用，配置文件读得到。
- 日志同时写 logcat（tag `FuckCainiao`）和 LSPosed 日志，安装结果可在「关于」弹窗里直接看到。

### 3. 其它修复

- 「我的」页面注入「关于 FuckCainiao」时不再用 `data[size - 4]` 硬算位置（条目数变化会
  IndexOutOfBounds 导致整页渲染失败），改成倒序查找「退出登录」项并插在它前面。
- 「关于」弹窗改为拦截 `startActivity`（`result = null`），不再需要 `finish()` 掉当前页面。
  弹窗里额外显示各 feature 的安装状态和当前配置，出问题截图即可定位。
- 启动页、物流详情广告位、时间轴角标、底部悬浮 banner 等原有行为保留。

## 在 LSPosed 里安装

模块已提交到 LSPosed 官方模块仓库：

```
https://modules.lsposed.org/module/io.github.chqchshj.fuckcainiao/
```

对应的仓库是 `Xposed-Modules-Repo/io.github.chqchshj.fuckcainiao`（该仓库只放 `SUMMARY` / `README.md` /
`SOURCE_URL` 和发布产物，不放源码）。在 LSPosed 管理器里点「仓库」搜索 `FuckCainiao` 即可安装，
或者直接下本仓库 Release 里的 APK。

发版规则（仓库同步脚本认的格式）：

- Release tag：`[versionCode]-[versionName]`，例如 `1-1.0.0`
- Release 必须带 APK 资产，命名 `FuckCainiao_release_v<versionName>.apk`
- 同步在 3 个工作日内生效

发一个新版本：

```bash
./gradlew assembleRelease
cp app/build/outputs/apk/release/app-release.apk /tmp/FuckCainiao_release_v<版本号>.apk
gh release create "<versionCode>-<versionName>" \
  -R Xposed-Modules-Repo/io.github.chqchshj.fuckcainiao \
  --title "<versionName>" --notes-file <更新说明> \
  /tmp/FuckCainiao_release_v<版本号>.apk
```

**注意**：模块的显示名取自这个仓库的 description，而 `maintain` 权限改不了它（REST API 直接 404），
必须在浏览器里手动改：仓库页右上 About ⚙ → Description。改了之后才会出现在 LSPosed 的模块列表里。

## 配置

模块没有界面，配置写在菜鸟的可写目录，改完**强制停止菜鸟**再打开即可生效：

```
/sdcard/Android/data/com.cainiao.wireless/files/fuckcainiao.conf
```

首次运行会自动写入一份带注释的默认配置：

```properties
# 调试日志
log=true

# 猜你喜欢：off=彻底移除（默认，推荐）/ hide=旧版 GONE（有上滑死区，仅用于对照）/ keep=保留
feeds=off

# 首页顶部：first=只留第一条 / clean=只删运营位保留功能图标 / keep=不动
header=first

# CubeX 页面：first / keep
sections=first

# 底部导航：按 key 过滤，逗号分隔
#   home,mine = 首页 + 我的（默认）
#   home      = 只留首页（旧版行为）
#   keep      = 全部保留
navTabs=home,mine

# 底部悬浮 banner：hide / keep
floatBanner=hide

# 「我的」页面净化 + 关于入口
mine=true

# 整组删掉的 group 标题关键词
mineRemoveTitles=热门活动

# 整组删掉的 group_id（逗号分隔）
mineRemoveGroups=

# group_type 命中这些 token 就删
mineRemoveTypes=ad,banner,promotion,promo,ads,advert

# 把「我的」页 group 结构 dump 到 files/mine_page.json
mineDump=true

# H5 页面净化（我的 = page.cainiao.com/cn-app-web/profile）
mineH5=true
mineH5Titles=热门活动
mineH5Selectors=.adm-swiper-horizontal

# 物流详情广告位
ads=true

# 启动页 / 开屏
splash=true
```

想对比旧版行为，把 `feeds=hide` 即可复现「上滑卡住」，用来确认问题确实来自那处。

## 构建

只要求一个 **JDK 21**（AGP 9 的要求），不再需要单独装 JDK 11：

```bash
export ANDROID_HOME=/path/to/android-sdk   # 需要 platform android-36 + build-tools 36.0.0
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

发布签名在 `signing/fuckcainiao-release.jks`，口令写在 `keystore.properties`（公开密钥，仅用于本模块；
缺失时自动退回 debug 签名，方便别人直接编译）。证书 SHA-256：`62:24:0E:...:EB:C9`。

## 仓库结构

```
app/src/main/java/io/github/duzhaokun123/fuckcainiao/
├── XposedInit.kt          入口：Application.onCreate 之后统一装 hook
├── AboutEntry.kt          「我的 → 关于 FuckCainiao」弹窗（含 hook 状态与配置）
├── core/
│   ├── Cfg.kt             运行配置（fuckcainiao.conf）
│   ├── Hooks.kt           feature 级容错与安装结果统计
│   └── Logx.kt            日志（logcat + LSPosed）
└── features/
    ├── HomeTabs.kt        底部导航（按 key 过滤，保留 首页/我的）
    ├── Feeds.kt           首页猜你喜欢（摘掉 footer，修上滑死区）
    ├── Header.kt          首页顶部区域
    ├── PackageList.kt     包裹列表 / 时间轴 / 悬浮 banner
    ├── Sections.kt        CubeX 页面数据
    ├── Mine.kt            DX 页面 group 过滤（其它 CubeX 页仍生效）
    ├── H5Clean.kt         H5 页面净化脚本注入（「我的」= profile 页）
    ├── Logistics.kt       物流详情广告位
    ├── Splash.kt          启动页 / 开屏
    └── WebProbe.kt        H5 结构探针（webProbe=true 才装，调试用）
tools/check_targets.py     反编译产物上的 hook 目标校验
.github/workflows/build.yml CI：assembleRelease + 产物上传
```

仓库里**不存**样本 APK 和反编译产物（`samples/` 已 gitignore），它们按下面流程随时可重建。

## 维护一套流程

菜鸟改版后按这个顺序走一遍即可，不需要重新摸索：

```bash
# 1. 取当前版本 APK（手机已连 adb 时最省事，拿到的一定是用户在用的版本）
adb shell pm path com.cainiao.wireless
adb pull /data/app/.../base.apk samples/cainiao_<version>.apk

# 2. 反编译
JAVA_OPTS="-Xmx10g" jadx -j 8 --no-res -d samples/src_<version> samples/cainiao_<version>.apk

# 3. 校验 hook 目标是否还在
python3 tools/check_targets.py samples/src_<version>/sources

# 4. 新建样本后，把新目标补进 tools/check_targets.py 的 TARGETS
```

已经变过的位置怎么继续查：

```bash
# 看模块在真机上装了哪些 hook、哪些没挂上
adb logcat -s FuckCainiao:*

# 看 Native 页面结构（当前页所有控件 + resource-id）
adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml

# 看 H5 页面结构（「我的」这类 WindVane 页面）
#   配置里 webProbe=true → 日志里会打 webOutline: {...}（区块树 / class / 位置 / 文字）
#   再按结果改 mineH5Titles / mineH5Selectors
```

真机调试时最有用的一条：`adb logcat -s FuckCainiao:*` 会打印
`install done: N/M` 和每个 feature 的 ✔/✘，直接看出是哪个类改名了。

## 致谢

- 上游作者 [duzhaokun123](https://github.com/duzhaokun123)
- [EzXHelper](https://github.com/KyuubiRan/EzXHelper)
- [jadx](https://github.com/skylot/jadx)
