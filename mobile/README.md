# 楼下猫屋 · 安卓与后端

## 直接体验

[下载安卓体验 APK](https://github.com/wzc1092/pidan-cat-relay-demo/releases/download/v1.2.0/CatRelay-1.2.0-demo.apk) 后打开「楼下猫屋·体验」。在「附近」点「进入体验」，账号 **demo**、密码 **catrelay** 已填好，无需邀请码。Android 8.0 及以上可安装。包名 `cn.catrelay.demo`，可与原联机版同时使用。

1. 打开「树荫下的小屋」#10364，点「我来接力」，记录一次换水。在照料日历和「我的」里查看记录与积分。
2. 点「已经做好了，直接建档」，看完或跳过摆放指南，选择「使用示例猫窝图」或自己拍照，填写名称和小区，点「已放好，保存到本机」。
3. 在「接力」选择新猫窝模拟配对，再点「模拟碰一下」，核对名称和编号。也可以取消配对或者换一只猫窝试试。
4. 退出账号后，本机资料仍在。清除体验 App 的存储会删除这份本机体验数据。

体验 APK 没有互联网、定位和 NFC 权限。不连接线上猫窝，不写实体卡。两台手机的体验资料相互独立。同一设备上使用同一个公开账号的人能看到该设备的体验资料，请使用示例内容。需要跨手机照料、地图或实卡时构建下文的联机版。

## 从源码启动网页和数据库

在仓库的 `mobile` 目录运行，推荐 Python 3.12。安装依赖时需要网络。有现成环境可直接运行最后一行。

```sh
python -m venv .venv
# Windows PowerShell
.\.venv\Scripts\Activate.ps1
# macOS 或 Linux 改用 source .venv/bin/activate
python -m pip install -r requirements.txt
python demo.py
```

打开终端打印的 127.0.0.1 链接，点「进入体验」。它会预填同样的默认账号。每次启动创建空的临时 SQLite 数据库，通过正常注册接口创建一位演示成员。仅本机访问，正常退出时删除本次临时数据库。它和手机里的体验资料分别存储。

[联机服务与阿里云部署](../docs/SERVER.md)说明正式启动入口、数据库、地图和网址配置。正式服务不导入演示账号。

## 从源码构建安卓

项目使用 JDK 21、Android SDK 35、Build Tools 35.0.0、Gradle 8.11.1、Android Gradle Plugin 8.9.2。设置 JAVA_HOME 和 ANDROID_HOME，进入 `mobile/android`。首次使用 Gradle Wrapper 需要联网下载工具和依赖。Windows 用 `.\gradlew.bat`，其他平台用 `./gradlew`。

```sh
./gradlew assembleDebug
```

默认构建本机体验版，不用腾讯地图密钥和服务器。产物在 `build/outputs/apk/debug/`。自行调试签名与发布签名不同，建议用模拟器或独立测试设备，避免覆盖要保留资料的应用。

联机版和并装版共用正式接口，需要设置 `CATRELAY_HOST` 为自己的 HTTPS 主机名，不带协议或路径。可选 `CATRELAY_TENCENT_KEY` 仅用于对应包名和签名的腾讯地图 Android SDK 授权。可用 `CATRELAY_MAP_AAR` 指向本地腾讯 SDK 5.6.3 AAR，缺省按 Gradle 配置下载。

| 版本 | 构建参数 | 使用范围 |
|---|---|---|
| demo | 默认 | 本机体验，内置虚拟贴片 |
| connected | `-Pedition=connected` | 正式联机和系统网址唤起，包名 cn.catrelay.pilot |
| parallel | `-Pedition=parallel` | 独立账号会话和前台实卡测试，不抢系统网址入口，包名 cn.catrelay.pilot.nfctest |

例子为 `./gradlew -Pedition=connected assembleDebug`。发布使用 `assembleRelease` 和维护者自己的签名流程。不要将签名文件、口令或后台登录凭证放入仓库。

## 同步制作页

模型和装配原稿统一放在 `mobile/android/assets/make/`。从仓库根目录先运行 `python mobile/build_kit.py`，再运行 `node build-demo.mjs`。前者生成网页的制作包、实拍图和附册，后者将它们内嵌到可离线打开的单文件网页。

## 验证

- 从 `mobile` 执行 `powershell.exe -NoProfile -File check.ps1`。脚本会依次编译 Java 规则测试、运行控制器与会话模拟、连接本机 Flask 临时数据库做往返验证，再运行 Python 单元测试。加 `-Web` 可在本机 Playwright 和 Chrome 环境运行浏览器检查。可指定 `-Python` 传入已有 Python 路径。
- 仅核对默认账号隔离，可运行 `python -B -m unittest discover -s tests -p test_local_demo.py -v`。实际浏览器检查为 `python -B tests/demo_browser.py`。
- 安卓体验数据层的 JVM 检查在 `android/hardware-tests/DemoChecks.java`。先构建默认 demo，在 Android 目录使用 JDK 编译该文件、`demo/cn/catrelay/pilot/DemoStore.java` 和生成的 `build/generated/source/buildConfig/debug/cn/catrelay/pilot/BuildConfig.java`，类路径加入 Maven Central 的 `org.json:json:20250517`。运行 `cn.catrelay.pilot.DemoChecks`。
- App 的实卡流程与离线模拟分开记录，详见[安卓 NFC 说明](../docs/ANDROID-NFC.md)。
