# 开发、测试与发布

## 构建

需要 JDK 17 和 Android SDK 35。

```
./gradlew assembleDebug
```

有 `keystore.properties` 时，`assembleRelease` 用里面的正式签名；没有时（例如 CI）用调试签名，仅供测试。
正式签名只存在于作者本机，不进仓库。丢了就无法覆盖升级。

## 测试

测试只在 GitHub Actions 上跑，本机只编译。推到 `main` 或开 PR 时触发，只改文档不触发。

| 任务 | 内容 |
|---|---|
| `build` | 合成测试歌曲，单元测试，Lint，打出各种安装包 |
| `server` | 编译 `navidrome-fix` 的服务端，不带网页界面 |
| `emulator` | 启动服务端和模拟器，像用户一样操作界面，再从服务端核对结果 |

- 服务端用哪个分支，由 `ci.yml` 里的 `SERVER_REF` 决定。
- 每一步的截图、日志和服务端日志在产物 `shots` 里，安装包在产物 `apk` 里。
- 压缩过的 release 包会再走一遍主要流程，防止混淆把功能弄坏。
- `scripts/make_music.sh` 用 ffmpeg 合成测试歌曲，不用任何受版权保护的音乐。
- `scripts/ci_server.sh` 启动服务端，灌入歌曲和四周的播放历史。

## 踩过的坑

- **界面测试不能等“空闲”**：播放进度一直在动，界面永远不空闲。`FlowTest` 把等待空闲的上限调到 0.3 秒，改为等具体文字出现。
- **没有弹出键盘时按返回会直接退出应用**，测试里填完输入框不要按返回。
- **测试压缩包时不能用 `getLaunchIntentForPackage`**：安卓 11 起应用互相看不见，返回空。改用 `am start`。
- **屏幕外的内容 UiAutomator 找不到**，即使它已经在列表里。
- **UiAutomator 的选择器会被修改**：同一个选择器设两次包名会报错。
