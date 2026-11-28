# FuckCainiao

菜鸟（`com.cainiao.wireless`）界面净化 Xposed 模块。

本仓库是 [duzhaokun123/FuckCainiao](https://github.com/duzhaokun123/FuckCainiao) 的维护分支（fork）。
上游从 0.2.1（菜鸟 8.10.825）之后没有继续跟进，这里按当前菜鸟版本重新对齐并修掉了若干布局问题。

- 当前版本：**0.3.2**（versionCode 12）
- 对齐样本：菜鸟 **8.10.904**（versionCode 445）
- 最低 Android：24；作用域：`com.cainiao.wireless`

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
填进 `mineRemoveGroups` 即可精确删除。dump 开关：`mineDump=true`。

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

签名用 debug key（`signingConfig = debug`），自用足够；要发布请自己换 keystore。

## 适配新版菜鸟

菜鸟每次改版最容易变的是类名。仓库里带了一个校验脚本：

```bash
# 1. 拉样本（APKPure 搜索 com.cainiao.wireless 即可）
# 2. 反编译
JAVA_OPTS="-Xmx10g" jadx -j 8 --no-res -d samples/cainiao_src samples/<apk>
# 3. 核对 hook 目标
python3 tools/check_targets.py samples/cainiao_src/sources
```

输出里 `MISS` 的项就是这版菜鸟已经找不到的类/方法，按名字在反编译结果里搜新的实现即可。
新增 hook 目标时同步更新 `tools/check_targets.py` 里的 `TARGETS`。

## 致谢

- 上游作者 [duzhaokun123](https://github.com/duzhaokun123)
- [EzXHelper](https://github.com/KyuubiRan/EzXHelper)
- [jadx](https://github.com/skylot/jadx)
