> [!NOTE]
> 本文是 README 的中文翻译。如与英文版有出入，以英文版 [README.md](README.md) 为准。
>
> Pingogram 应用本身目前尚未提供中文界面。

<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo_full_dark.svg">
  <img src="art/logo_full.svg" alt="Pingogram" width="280">
</picture>

<h3>一款快速、注重隐私的 Android Telegram 客户端，采用 Material 3 Expressive 设计。</h3>

<a href="https://play.google.com/store/apps/details?id=dev.kyralabs.pingogram"><img src="docs/images/google-play-badge.png" height="54" alt="在 Google Play 获取"></a>
<a href="https://github.com/kyra-labs/pingogram-android/releases/latest"><img src="docs/images/github-badge.png" height="54" alt="在 GitHub 获取"></a>
<a href="https://url.cloud.huawei.com/CXKdcPQ1DW"><img src="docs/images/appgallery-badge.png" height="54" alt="前往 AppGallery"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/kyra-labs/pingogram-android"><img src="docs/images/obtainium-badge.png" height="54" alt="在 Obtainium 获取"></a>

<sub><a href="#highlights">核心亮点</a> · <a href="#screenshots">应用截图</a> ·
<a href="#download-and-install">下载与安装</a> · <a href="CHANGELOG.md">更新日志</a> ·
<a href="docs/ROADMAP.md">开发路线图</a> · <a href="https://hosted.weblate.org/engage/pingogram/">参与翻译</a></sub>

<!-- 由 Roborazzi 基准截图生成；如需重新生成，请运行 tools/readme/screenshots.sh -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/hero-dark.webp">
  <img src="docs/screenshots/hero-light.webp" alt="Pingogram 的聊天列表、采用壁纸配色的聊天界面、每位成员拥有独立颜色的群聊，以及设置界面" width="100%">
</picture>

</div>

Pingogram 是一款面向 Android 的开源 Telegram 客户端，使用 Kotlin 和 Jetpack Compose 从头编写，并基于 Telegram 官方客户端库 [TDLib](https://github.com/tdlib/td) 构建。
使用你的 Telegram 账号登录，即可保留所有聊天记录；改变的是承载这些聊天内容的应用本身。没有数据分析、广告或跟踪器。

> [!NOTE]
> Pingogram 是一个独立项目，**与 Telegram 没有任何隶属关系**。它使用 Telegram 官方客户端库，并遵循 [Telegram API 服务条款](https://core.telegram.org/api/terms)。

<a id="highlights"></a>
## 核心亮点

<table>
  <tr>
    <td width="50%" valign="top">
      <b>Material 3 Expressive</b><br>
      使用 Google Sans Flex、富有表现力的形状、弹簧动效和动态取色；布局能够适配手机、平板和折叠屏设备。
    </td>
    <td width="50%" valign="top">
      <b>采用壁纸的配色</b><br>
      聊天界面会从当前壁纸中提取颜色；启用“聊天壁纸配色”后，整个应用也会采用相应配色，并同时支持浅色和深色模式。
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>未读整理与提及和回复</b><br>
      “未读整理”会逐个带你浏览未读聊天，让你选择回复、标记为已读或跳过；“提及和回复”则汇总群组中提及你或回复你的消息。
    </td>
    <td width="50%" valign="top">
      <b>从设计上保障隐私</b><br>
      书签、提醒、笔记和自定义名称都保存在你的手机上；备份使用你的密码加密。请参阅<a href="PRIVACY.md">哪些数据会离开你的手机</a>。
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>通话</b><br>
      支持端到端加密的语音和视频通话，来电提示方式与普通电话相同；还支持带视频的群组语音聊天和直播。
    </td>
    <td width="50%" valign="top">
      <b>以速度为先</b><br>
      每次发布前，都会在真实手机上测量启动、滚动和打开聊天的性能，并对照<a href="docs/PERFORMANCE.md">性能预算</a>进行检查。
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>迷你应用</b><br>
      <i>2.7 版本新增。</i>启用后，可以通过机器人的按钮、菜单和链接打开机器人自己的应用。只有在你允许时，你的电话号码、位置和文件才会发送给机器人。
    </td>
    <td width="50%" valign="top">
      <b>UnifiedPush 统一推送</b><br>
      <i>2.7 版本新增。</i>即使没有 Google 服务，也能通过 ntfy 等推送应用唤醒 Pingogram 并接收新消息，而不必一直保持连接。
    </td>
  </tr>
</table>

<details>
<summary><b>全部功能</b></summary>

#### 聊天与聊天列表

- 文件夹以标签页形式呈现，可通过手指滑动切换；置顶聊天会分组显示在顶部；支持未读、提及和回应徽标、正在输入和在线状态、草稿、归档、滑动归档或标记为已读，以及带悬浮工具栏的多选操作。
- **未读整理**会逐个带你处理未读聊天；**提及和回复**会汇总提及你或回复你的消息。
- **待回复**会列出对方最后发来消息、而你已经好几天没有回复的私人聊天；**清理建议**会推荐你数月未打开、可以静音、归档或退出的聊天。这两项功能都不会自动执行操作。
- 可以为群组、频道、机器人以及非联系人的用户设置仅保存在本机的自定义名称和私人备注。
- 聊天列表上方显示动态消息（Stories）：可以观看、回应、分享和发布动态；个人资料页还会显示自己动态的观看者及动态相册。
- 可以搜索聊天、联系人、公开聊天和频道中的内容，以及消息；搜索结果会优先显示你最常联系的人。

#### 对话

- 分页加载聊天记录，并从第一条未读消息处打开；支持格式化文本、回复、转发、链接预览和回应；支持照片和相册、视频、GIF 和可在聊天中播放的视频贴纸、贴纸、语音和圆形视频消息、音乐、文件、投票、位置和联系人；还提供全屏媒体查看器。
- 可以分别为账号（浅色和深色模式独立设置）或单个聊天设置壁纸，支持照片、图案和纯色；聊天界面会采用壁纸的配色，顶部栏带有模糊效果，消息输入框则以悬浮方式呈现。
- 支持格式化编辑、静默发送和定时发送、同步草稿及快捷文本片段（输入 `/` 和名称即可调用）；可以回复、编辑、置顶、回应、转发、选择、举报和保存消息；可以附加照片、视频、文件、位置、联系人和投票；可以录制语音消息；还提供表情符号和贴纸面板，使用 Telegram Premium 时也可使用自己的表情包。
- 语音消息支持 1.5 倍或 2 倍速播放，并可跳过静音片段；“朗读”功能可以使用手机上的语音朗读帖子；消息中的日期和地址可在手机上识别，并提供“添加到日历”和“在地图中打开”操作。
- 群组和频道支持彩色显示（每位成员使用自己的颜色，并显示角色标签）、丰富的频道帖子、评论串、论坛话题，以及带有自毁计时器的私密聊天。你不想看到的词语可以通过静音词设置，让相关群组消息折叠显示。
- 支持机器人命令菜单、内联按钮、键盘、内联机器人（例如 `@gif cats`）、启动功能和迷你应用。

#### 通话与通知

- 支持端到端加密的语音和视频通话，并可通过四个表情符号进行验证；来电提示方式与普通电话相同，锁屏时也会响铃；还可配合耳机、汽车和手表使用。
- 支持画中画、屏幕共享、带视频的群组语音聊天、直播，以及通过链接加入群组通话。
- 每个聊天都可单独设置通知，并支持直接回复和标记为已读；可以按聊天类型设置通知选项和例外规则，还提供通知测试，以及每日安静摘要，汇总未读聊天、提及和提醒。

#### 设置、隐私与数据

- 支持账号和个人资料管理、隐私设置、屏蔽用户、活跃会话、两步验证，以及通过指纹或面部识别解锁的应用密码锁；隐私屏幕会先模糊消息，轻触后才显示内容。
- 外观设置：跟随系统、浅色或深色主题、AMOLED 纯黑模式、对比度、使用手机或聊天壁纸的颜色，或从 14 种配色主题中选择；还可调整消息文字大小、气泡圆角，以及紧凑或详细的聊天标题栏。
- 可以备份和恢复 Pingogram 仅保存在本机的数据（设置、书签、提醒、关键词提醒、快捷文本片段，以及聊天的备注和自定义名称）；备份可手动进行，也可自动执行，并使用你的密码加密。
- 每个账号都可以设置代理，支持通过链接或二维码添加；提供速度测试，并可切换到可用的代理。
- 提供数据与存储、语言，以及“发送反馈或报告错误”功能；该功能会生成一份报告，由你自行检查并分享。
- 只有在使用需要相应权限的功能时才会请求权限，并会事先说明原因：通知、麦克风、发送位置、联系人（仅在你启用联系人同步时）和相机。

#### Android 系统集成

- 手机上采用悬浮导航栏；较大屏幕上采用导航栏和列表-详情布局；支持边缘到边缘显示、预测性返回，以及在 200% 字体大小和 TalkBack 下正常使用的布局。
- Telegram 链接（`tg://`、`t.me` 等）会在 Pingogram 中打开；支持用于登录、加入群组和打开个人资料的二维码；可以从其他应用分享内容到 Pingogram；还提供最近聊天小组件和应用快捷方式。
- 支持通过电话号码登录（涵盖所有验证码类型）、两步验证、二维码登录，以及注册新账号。

**暂未支持：** 游戏和支付。尚待实现的内容请查看[开发路线图](docs/ROADMAP.md)。

</details>

<a id="screenshots"></a>
## 应用截图

<table>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/chats-dark.png">
        <img src="docs/screenshots/chats-light.png" alt="带有文件夹标签、置顶聊天、未读数量和提及提示的聊天列表" width="300">
      </picture>
      <br><sub>聊天与文件夹</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/chat-dark.png">
        <img src="docs/screenshots/chat-light.png" alt="群聊界面，包含置顶消息、转发的帖子、链接预览和回应，每位成员都有自己的颜色" width="300">
      </picture>
      <br><sub>每位成员使用独立颜色的群聊</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/wallpaper-chat-dark.png">
        <img src="docs/screenshots/wallpaper-chat-light.png" alt="聊天气泡、栏位和消息输入框均采用暖色壁纸配色的对话界面" width="300">
      </picture>
      <br><sub>采用壁纸配色的聊天界面</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/channel-dark.png">
        <img src="docs/screenshots/channel-light.png" alt="包含帖子、未读分隔线和一组文件的频道界面" width="300">
      </picture>
      <br><sub>频道与文件</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/search-dark.png">
        <img src="docs/screenshots/search-light.png" alt="搜索界面，包含聊天、频道、应用和联系人标签页，以及在聊天、联系人和消息中找到的结果" width="300">
      </picture>
      <br><sub>搜索聊天与消息</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/appearance-dark.png">
        <img src="docs/screenshots/appearance-light.png" alt="外观设置：实时预览、浅色和深色模式、AMOLED 纯黑、配色主题和对比度" width="300">
      </picture>
      <br><sub>主题与对比度</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/contacts-dark.png">
        <img src="docs/screenshots/contacts-light.png" alt="联系人界面，显示当前在线的联系人和按字母排列的分组" width="300">
      </picture>
      <br><sub>联系人与在线状态</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/settings-dark.png">
        <img src="docs/screenshots/settings-light.png" alt="设置界面：个人资料、提醒、专注模式、关键词提醒、备份与恢复、外观和聊天" width="300">
      </picture>
      <br><sub>设置与个人资料</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/wallpaper-dark.png">
        <img src="docs/screenshots/wallpaper-light.png" alt="壁纸页面：对话的大尺寸预览，支持浅色或深色主题" width="300">
      </picture>
      <br><sub>带实时预览的壁纸</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/welcome-dark.png">
        <img src="docs/screenshots/welcome-light.png" alt="欢迎界面" width="300">
      </picture>
      <br><sub>欢迎界面</sub>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/tablet-dark.png">
        <img src="docs/screenshots/tablet-light.png" alt="平板上并排显示的聊天列表和对话界面" width="100%">
      </picture>
      <br><sub>在平板和折叠屏设备上并排显示聊天列表与对话</sub>
    </td>
  </tr>
</table>

<sub>截图来自应用的截图测试，使用示例数据和品牌配色；在 Android 12 及更高版本上，应用默认会从手机壁纸中提取颜色。截图会根据你的 GitHub 浅色或深色主题进行切换。</sub>

<a id="download-and-install"></a>
## 下载与安装

Pingogram 需要 Android 8.0 或更高版本，并且可以与其他 Telegram 应用同时安装。

| 获取渠道 | Pingogram 关闭时如何接收新消息 |
|---|---|
| **[Google Play](https://play.google.com/store/apps/details?id=dev.kyralabs.pingogram)**<br>适用于支持 Google Play 服务的手机 | 使用与其他应用相同的 Google 推送服务，无需额外设置 |
| **[GitHub](https://github.com/kyra-labs/pingogram-android/releases/latest)，普通 APK**<br>适用于没有 Google 服务的设备 | 前往“设置” → “通知” → **通过 UnifiedPush 推送**，并搭配 [ntfy](https://ntfy.sh) 等推送应用使用；也可以选择**保持连接** |
| **[GitHub](https://github.com/kyra-labs/pingogram-android/releases/latest)，`-gms` APK**<br>适用于安装了 Google Play 服务、但从应用商店以外渠道安装的手机 | 使用与其他应用相同的 Google 推送服务，无需额外设置 |
| **[AppGallery](https://url.cloud.huawei.com/CXKdcPQ1DW)**<br>适用于华为手机 | 普通版本：使用 UnifiedPush 或保持连接 |
| **[Obtainium](https://github.com/ImranR98/Obtainium)**<br>直接从 GitHub 获取更新 | 由 APK 筛选规则选择对应版本：`arm64-v8a\.apk$` 为普通版，`arm64-v8a-gms\.apk$` 为支持 Google 推送的版本 |

- 普通 APK 和 `-gms` APK 是同一个应用的不同构建版本；两者可以互相替换，并会保留你的数据。
- 如果不确定手机使用的 ABI，请选择 `-universal.apk`，并使用 `SHA256SUMS.txt` 校验文件。
- 除印度外，AppGallery 在其提供服务的所有国家和地区均提供 Pingogram。

## 翻译

Pingogram 使用 [Hosted Weblate](https://hosted.weblate.org/engage/pingogram/) 进行翻译。应用完成 80% 的翻译后，该语言才会随应用发布；[docs/TRANSLATING.md](docs/TRANSLATING.md) 介绍了如何参与翻译。

## 构建

```bash
cp secrets.properties.example secrets.properties   # 添加从 my.telegram.org 获取的 api_id / api_hash
./gradlew assembleFossDebug                        # APK 输出在 app/build/outputs/apk/foss/debug/
./gradlew check                                    # 运行 ktlint、detekt、lint、单元测试和截图测试
```

环境要求：JDK 17 或更高版本、包含 platform 37（compileSdk）的 Android SDK，以及最新版稳定版 Android Studio。
`secrets.properties` 已加入 Git 忽略列表；如果文件缺失或格式错误，构建过程会显示明确提示并停止。
TDLib AAR 文件从此仓库的 `tdlib-*` 发布版本下载，并使用固定的 SHA-256 值进行校验（参见 [docs/TDLIB.md](docs/TDLIB.md)）。

<details>
<summary><b>文档</b></summary>

| 文档 | 内容 |
|---|---|
| [REQUIREMENTS.md](REQUIREMENTS.md) | 项目范围、合规性、功能需求与非功能需求 |
| [docs/ROADMAP.md](docs/ROADMAP.md) | 开发里程碑 |
| [CHANGELOG.md](CHANGELOG.md) | 各版本的更新内容 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 模块、分层与数据流 |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | Material 3 Expressive 设计规范 |
| [docs/TDLIB.md](docs/TDLIB.md) | TDLib 的构建与封装 |
| [docs/PERFORMANCE.md](docs/PERFORMANCE.md) | 性能预算与优化规则 |
| [docs/TESTING.md](docs/TESTING.md) | 测试策略 |
| [docs/RELEASE.md](docs/RELEASE.md) | 版本管理、签名与发布 |
| [docs/OWNER_SETUP.md](docs/OWNER_SETUP.md) | 维护者设置检查清单 |
| [CLAUDE.md](CLAUDE.md) | AI 辅助开发规则 |

</details>

## 参与贡献

请参阅 [CONTRIBUTING.md](CONTRIBUTING.md) 和[行为准则](CODE_OF_CONDUCT.md)。提交的 commit 必须附带签署声明（DCO）。
安全问题请按照 [SECURITY.md](SECURITY.md) 中的说明进行报告。

## 支持 Pingogram

Pingogram 完全免费，也没有自己的广告。如果你喜欢它，可以[请我喝杯咖啡](https://buymeacoffee.com/kyralabs)。这不会解锁任何功能：每个人用到的都是同一个应用。如果你希望自己的名字出现在这里，请在留言中说明。

<a href="https://buymeacoffee.com/kyralabs"><img src="docs/images/buy-me-a-coffee.png" height="48" alt="请我喝杯咖啡"></a>

## 致谢

Pingogram 建立在许多优秀项目的成果之上，谨向以下项目和贡献者致谢：

- [TDLib](https://github.com/tdlib/td)：Telegram 数据库库，由 Aliaksei Levin 和 Arseny Smirnov 开发，采用 Boost Software License 1.0。
- [NTgCalls](https://github.com/pytgcalls/ntgcalls)：通话引擎，由 Laky-64 和 NTgCalls 贡献者开发，采用 LGPL-3.0；其第三方代码（WebRTC、Boost、FFmpeg、Opus 等）遵循其各自的许可证，详见 [THIRD_PARTY_NOTICES](https://github.com/pytgcalls/ntgcalls/blob/master/THIRD_PARTY_NOTICES.md)。
- [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex)：由 Google 提供，采用 SIL Open Font License 1.1。
- [Material Symbols](https://fonts.google.com/icons)：由 Google 提供，采用 Apache License 2.0。
- [Material Color Utilities](https://github.com/material-foundation/material-color-utilities)：由 Google 提供；其中的 harmonize、CAM16 和 HCT 代码、Celebi 量化器、Score、色调调色板以及 SchemeContent 的动态配色已移植到 Kotlin，采用 Apache License 2.0。
- [Unicode emoji data](https://www.unicode.org/emoji/)：由 Unicode, Inc. 提供，采用 Unicode License v3。
- 应用使用的其他所有库（Kotlin、AndroidX、Jetpack Compose、Media3 等）的许可证，均可在应用的“设置” → “关于” → “开源许可证”中查看；该列表根据应用依赖项自动生成。
- 应用商店徽章和咖啡按钮：参见 [docs/images/CREDITS.md](docs/images/CREDITS.md)。
- 感谢 [Hosted Weblate](https://hosted.weblate.org/engage/pingogram/) 上的翻译贡献者：odbsalt 和 Rafael（巴西葡萄牙语）、Gamerplayhdn（俄语，进行中），以及所有参与翻译的人。

## 许可证

GPL-3.0-or-later——详见 [LICENSE](LICENSE)。此外，项目还附带一项额外许可，允许 Pingogram 与 Google Play 服务及 Firebase 库组合使用；`gms` 构建版本使用这些库提供推送通知功能（参见 [LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)）。上文列出的各组件仍保留其各自的许可证。

“Telegram”是 Telegram FZ-LLC 的商标；Pingogram 是独立项目，与 Telegram 没有隶属关系。
Google Play 和 Google Play 徽标是 Google LLC 的商标。HUAWEI 和 AppGallery 是 Huawei Technologies Co., Ltd. 的商标；GitHub 是 GitHub, Inc. 的商标；Google Sans Flex 和 Material Symbols 是 Google 的商标。
