# nilbooru

danbooru.donmai.us 的 Android 客户端（Kotlin / Jetpack Compose）。

- 首页瀑布流：最新 / 热门（order:rank）/ 我的收藏（登录后），无限分页、下拉刷新
- 搜索：标签补全（分类色点 + 帖子数）、多标签叠加、分级筛选（全部/g/s/q/e）
- 清晰度分工：瀑布流 sample（缺档退 720/360/180）、查看器 full（缺档退 sample/original）、
  点「查看原图」或下载才用 original
- 查看器：Telephoto 子采样、sample 占位、共享元素转场（sharedElement hero）、
  横滑翻页、双击/捏合缩放；mp4/webm 用 Media3 播放，gif 动图播放，
  ugoira（zip）暂只显示静态样本
- 详情：标签按画师/作品/角色/普通/元标签分类着色，点标签即搜索；
  下载原图到相册（Pictures/nilbooru），分享/复制原帖链接
- 登录：设置里填 Danbooru 用户名 + API key（只存本机），登录后可收藏/取消收藏
- 设置：清图片缓存、自动检查更新开关、检查更新
- 界面：浅色 iOS 风格（foundation 自建组件：大标题、分段控件、底部标签栏、分组列表、sheet）
  （Shizuku 自动更新，授权一次后静默安装，无 Shizuku 时回退系统安装器）

标签保持英文原文：Danbooru 没有中文标签接口。

构建走 GitHub Actions（`.github/workflows/build.yml`）：先跑 JVM 单元测试，
再用仓库 Secrets（`qianming`/`mima`）签名打包、发布 Release。
本地无 Gradle wrapper，CI 用 setup-gradle 9.9.4。
Release 标签沿用 compare-<N>（与 versionCode 同步），
资产同时放 nilbooru.apk 与 nilbooru-compare.apk（兼容旧版自动更新直链）。
