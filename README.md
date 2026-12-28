# nilbooru

booru 客户端（规划中）。当前仓库内容是图片查看器三引擎数据对比原型：
Telephoto / ZoomImage / Landscapist，本地合成测试图，程序注入同一套触摸操作，
测首帧、变清晰时间、锐度、帧时间、内存峰值；手动模式判手感。

构建走 GitHub Actions（`.github/workflows/build.yml`）：CI 生成测试图、
用仓库 Secrets（`qianming`/`mima`）签名、发布 Release。
本地无 Gradle wrapper，CI 用 setup-gradle 9.9.4。
