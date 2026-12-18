# 局域网分享

## 使用

1. 将设备连到同一个局域网。电脑和手机互传时，在 Windows 上运行 `LanShare-Windows-x64.exe`，选择手机所在的网络地址并开启分享。两台手机互传时，在其中一台手机的 `LanShare-Android.apk` 里开启分享。
2. 另一端用 APK 的「扫一扫」或系统相机扫码。用相机扫码时可直接在浏览器里收发；也可以手动输入连接地址。
3. 连接后双方都能发送和接收。Windows 用「发送文件」或拖入文件，APK 和网页在「发送」中选择文件。保持开启分享的程序运行。

Windows 和 APK 接收的文件都保存在接收设备的「下载 / 局域网分享」。Windows 顶部的文件夹图标打开接收目录，传输记录里的文件夹图标在资源管理器里选中对应文件。APK 可以从传输记录打开已接收文件，也可以打开本次分享中发出的手机原件。网页下载可在浏览器的下载记录里查看。

Windows 右上角「设置」可选择接收方式。默认自动接收；切换至手动接收后，手机新发起的文件在传输记录中显示为待确认请求，点击「接收」后才开始传输，也可以拒绝。接收方式会保存到本地，并在下次启动时继续使用。已存在的待确认请求仍需分别处理。

连接后的「消息」页支持电脑和手机、两台手机之间双向发送纯文本、链接和多行内容。不同发送设备以固定颜色头像、昵称和 IP 区分，同一设备的连续消息自动分组。可在消息页设置昵称，点击复制图标即可复制单条消息。电脑端 Enter 发送，Shift+Enter 换行。消息只保留在本次分享中。

Windows 分享页左侧显示当前连接的设备数量，点击展开可查看设备昵称、连接方式和局域网 IP。连接状态根据设备的定时请求更新，断开后约 11 秒内移除。

手机首页并列显示「扫一扫」和「开启分享」。连接后的顶部状态按钮可查看连接详情和修改昵称，也可以直接点击自己的消息头像修改。消息输入框贴近底部并随文本行数自动扩展。

如果 Windows 防火墙提示允许访问，在可信的专用网络上给程序授权。网页打不开时，检查电脑选中的网络地址，以及路由器有没有隔离同网段设备。VPN 允许应用选择网络时，APK 可以直接通过同一 Wi-Fi 连接电脑。

## 检查更新

Windows 应用窗口和 Android APK 首页均提供「检查更新」，启动后也会检查 GitHub 的最新正式发布。用户确认更新后，程序下载对应平台的安装包并验证发布资源的 SHA-256。Windows 会结束应用并覆盖安装，然后重新打开；需要先结束当前分享。Android 还检查 APK 的包名、版本和签名，再交由系统安装器确认安装。

发布新版本时，GitHub Release 标签使用 `v版本号`，资源使用 `LanShare-Windows-x64-Setup-v版本号.exe` 和 `LanShare-Android-v版本号.apk`，确保资源已经上传并具有 GitHub 提供的 SHA-256 校验值。

## 大文件与中断

- 点击电脑上的「发送文件」会直接读取所选原文件。拖放会在电脑的接收目录内暂存一份。
- 手机上传以 4 MiB 文件块传输。当前分享仍开放时，短暂断网会重试，已经确认的文件块会保留。网页重新打开后可重选同一个文件来继续。
- 下载支持 HTTP Range。APK 交给安卓系统下载服务，网页交给浏览器下载管理器，实际重试行为由各自的下载管理器决定。
- 结束分享会立即停止文件传输并清除暂存文件。手机会显示结束提示，已接收的文件会保留。
- 正式版百分比按实际传输字节数计算。大文件大小以磁盘可用空间及接收端文件系统为准。

## 从源码构建

Windows 和 Android 发布使用 `package.json` 中的同一个版本号。Windows 文件属性和 Android 应用版本都由构建写入。

Windows x64 需要 Node.js 24，以及 Windows 自带的 .NET Framework C# 编译器。执行 `npm ci`，再运行 `node build-windows.cjs`。可在命令末尾附加输出文件路径。构建会下载并校验 Microsoft WebView2 SDK，可通过 `LAN_SHARE_WEBVIEW2_NUPKG` 提供同版本的离线 NuGet 包。桌面端使用系统的 WebView2 运行时在独立窗口显示页面，关闭窗口即结束分享。若系统缺少 WebView2，需要安装微软的 Evergreen 运行时。

Windows 安装版需要 Inno Setup 6.7 或以上版本。将 `INNO_SETUP_ISCC` 设置为 `ISCC.exe` 的路径，然后执行 `npm run build:windows:installer`，可在命令末尾附加输出目录。安装程序使用 LZMA2 压缩，以当前用户身份安装到 `%LOCALAPPDATA%\Programs\LanShare\LanShare.exe`，无需管理员权限。后续版本使用相同的应用标识和安装路径进行覆盖升级。升级前应结束正在进行的分享。可以从 Windows 的已安装应用中卸载，接收目录中的文件会保留。

Windows 数字签名是可选的。启用时，将 `LAN_SHARE_SIGNTOOL` 设置为 Windows SDK 的 `signtool.exe` 路径，将 `LAN_SHARE_SIGN_CERTIFICATE` 设置为当前用户证书存储中的受信任 Authenticode 代码签名证书 SHA-1 指纹。构建会签名文件选择器、桌面窗口、程序 EXE、安装器和卸载器，并使用 RFC 3161 时间戳。当前发布采用未签名构建，首次运行时 Windows 可能显示安全提醒。

Android 需要 JDK 17、Android SDK Platform 35 和 Build-Tools 36.0.0。设置 `JAVA_HOME`，用 PowerShell 运行 `./android/build.ps1 -SdkRoot <SDK路径>`。脚本会下载并校验 ZXing Core 3.5.4，也可以通过 `-ZxingJar` 提供同版本的 JAR。首次构建会生成本地 APK 签名密钥。后续更新已有安装时应使用同一密钥。

二维码生成库为 Project Nayuki 的 MIT 许可实现，许可文字包含在 `web/qr.js`。安卓扫码使用 ZXing Core，采用 Apache License 2.0。
