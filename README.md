# nilbooru

danbooru.donmai.us 的 Android 客户端（Kotlin + Jetpack Compose + Material 3 Expressive）。

- 瀑布流：最新 / 热门 / 我的收藏，无限分页、下拉刷新
- 搜索：标签补全、多标签、分级筛选
- 查看器：横滑翻页、子采样缩放、共享元素转场、查看/下载原图
- 详情：标签分类、点标签搜索、分享
- 账号：用户名 + API key 登录、收藏
- 视频（Media3）、GIF；ugoira 显示静态图
- 更新：启动检查 GitHub Release，局内提示后调系统安装器

版本：`versionName = 1.0.<CI run>`，`versionCode = CI run`。
推送 `main` 后 GitHub Actions 跑单测、签名打包并发布 Release（资产 `nilbooru.apk`）。
