# Flint

安卓音乐播放器，播放你自己的 [Navidrome](https://github.com/ximo163/navidrome-fix) 服务器里的歌。

- 播放：后台播放、通知栏和耳机控制、随机与循环、同步歌词、边听边存
- 曲库：歌曲、专辑、歌手、标签、收藏、歌单、搜索；可以只看自己的或公共的
- 上传手机里的歌，进自己的个人库或公共库
- 改歌名、歌手、专辑、文件名，别人的收藏不受影响
- 给歌曲加自己的标签，按标签听
- 删除的歌先进回收站，可以恢复
- 播放分析：可能不喜欢的、从没听完的、常跳过的、反复听的，可以勾选后一起移到回收站

需要安卓 8.0 以上，服务端用 [ximo163/navidrome-fix](https://github.com/ximo163/navidrome-fix)。
连官方 Navidrome 也能播放，但上传、标签、回收站和播放分析用不了。

## 开发

需要 JDK 17 和 Android SDK 35，然后：

```
./gradlew assembleDebug
```

测试在 GitHub Actions 上跑：单元测试、Lint，再启动真实的服务端和模拟器把主要功能走一遍。
每次运行的截图在产物 `shots` 里，安装包在产物 `apk` 里。

- 产品规格：[specs/product.md](specs/product.md)
- 架构：[docs/architecture.md](docs/architecture.md)
- 构建、测试与发布：[docs/development.md](docs/development.md)
