# 标签音乐（Android）

一个基于标签的本地音乐播放器，使用 Kotlin 与 Jetpack Compose 构建，
是 [TagMusicPlayer](https://github.com/Linnnnnn42/TagMusicPlayer)（React Native / Expo）的原生重写版本。

其他语言版本: [English](README.md), [中文](README-zh.md).

## 功能

### 音乐播放
- 播放、暂停、上一首 / 下一首、拖动进度、随机播放、循环模式（不循环 / 列表循环 / 单曲循环）
- 基于 Media3 `MediaSessionService` 的后台播放：媒体通知、锁屏控制、耳机与蓝牙按键，
  拔出耳机自动暂停，正确处理音频焦点
- 播放队列就是你开始播放时所在的列表（组合出的歌单，或（筛选后的）歌曲列表）
- 下次启动时恢复上次的播放队列和进度（暂停状态）
- 无法播放的文件会自动跳过并提示

### 音乐库管理
- 通过 MediaStore 扫描设备上的音乐。音乐库范围可选「指定文件夹」（默认 `Music/`，可在按存储设备列出的文件夹树里勾选，
  包含子文件夹，并显示每个文件夹的歌曲数）或「全部音乐」；切换范围不会丢失标签
  （可在设置中切换为全部音乐，切换不会丢失任何标签）
- 增量更新：只重新解析新增 / 修改的文件，自动移除已删除的文件；设备上文件变化时自动刷新
- 使用 jaudiotagger 读取标签（MP3、FLAC、OGG、M4A、WAV 等），失败时回退到
  `MediaMetadataRetriever`：标题、艺术家、专辑、封面、歌词（ID3 USLT / SYLT、Vorbis
  `LYRICS` / `UNSYNCEDLYRICS`、MP4 `©lyr`），以及可读取时同名的 `.lrc` 歌词文件
- 重复的歌曲（在设置里）：列出音乐库里不止一份的歌，基本确定重复的和可能是不同版本的分开显示；可以试听比较，
  把多余的移到系统回收站，它们的标签和播放记录会转给留下的那首（Android 11 及以上）
- 在歌曲页、组合页和预设里，长按歌曲进入多选，可以一起贴标签或删除。多选时可以继续搜索或改筛选，已选的歌不会丢；
  “全选”选中列表里显示的歌
- 左滑歌曲打开它的面板：标签、匹配、编辑和删除
- 删除的歌曲会移到系统回收站，它的标签和播放记录会一起删除（Android 11 及以上）
- 按标题、艺术家、歌词搜索（可多选）；按标题、艺术家、添加时间、时长排序。搜索框藏在歌曲列表上方：
  在列表顶部下拉（或点击搜索按钮）显示，收起后搜索结果保留。用空格隔开的几个词要全部找到（每个词在任一所选范围里即可）；
  加上引号（`"…"`、`“…”`、`「…」`）的是精确搜索：标题完全相同、某位艺术家完全相同，或歌词里的一个完整词，两种写法可以混用
- 在全屏播放器里点艺术家，就会搜索这位艺术家的歌；多位艺术家（用 `/`、`、`、`;`、`feat.` 等分隔）时，点哪位就是哪位
- 艺术家名分割（在设置里，或在歌曲面板里点艺术家名）：通用规则拆错时，可以指定一个带分隔符的名字是一位还是几位。
  按名字记住，对所有歌生效，只保存在应用里
- 在全屏播放器里长按一句歌词（“大爆炸”）：这句歌词和翻译会用系统自带的 ICU 分词拆成词语，点选后可以在所有歌词中搜索，或复制。
  相邻选中的词合成一个短语，不相邻的分开搜索、要求全部出现
- 安装了 [Lyrico](https://github.com/Replica0110/Lyrico) 时，可以在歌曲面板，或在全屏播放器上滑后，用它编辑歌曲的标签、歌词和封面
  （[外部编辑](https://replica0110.github.io/Lyrico/guide/external-edit.html)）。系统会先请求允许修改该文件；
  Lyrico 保存后会重新读取这首歌
- 评论：装了支持评论的插件时，在全屏播放器上滑，可以看歌曲匹配到的平台上的评论，包括点赞数和回复；只能看，不会存下来

### 标签
- 点击 **+** 新建标签（可直接设为分组标签）。向左滑动单个标签可设置层级、重命名或删除；
  长按标签（或点击多选按钮）进入多选，可批量删除。删除需确认，并可撤销；标签名会校验
  （不能为空、不能包含表情符号、少于 25 个字符、不区分大小写不可重复）
- **嵌套标签**：标签可以包含其他标签，比如把*粤语*、*闽南语*、*国语*放在*中文*下面。
  一个标签可以有多个上级，但不能（间接）包含它自己。子标签的歌曲也会计入它的所有上级标签。
  标签页里每个顶层标签是一张卡片，里面是它的文件夹树（带连接线，点文件夹可折叠）；
  通过左滑菜单里的“层级”操作选择上级标签和子标签，或直接新建子标签
- **分组标签**（“层级”面板中的“仅作分组”开关）只用来归类子标签，比如*中文*、*英文*上面的*按语言*：
  它不能直接添加到歌曲上，但仍可在组合页使用，代表它的所有子标签
- “移动到文件夹”：把一个标签（包括子标签）的歌曲文件移到 `Music/` 里的一个文件夹，标签和播放次数保留，
  最近一次移动可以撤销（Android 11 及以上）
- 每个标签行右侧轮流展示该标签下随机歌曲的封面（最多三张，同一专辑只取一张，每次启动重新抽取）
- 在全屏播放器中为正在播放的歌曲添加 / 移除标签，或在任意列表中左滑歌曲编辑标签。
  两处都可以点“新建标签”新建一个标签并立即加到这首歌上，全屏播放器里的对话框会采用封面配色；
  歌曲通过子标签间接拥有的标签会特别标出
- 多选歌曲后一起改标签：每个标签会显示是全部、部分还是没有歌带着，没点过的保持原样，改完可以撤销
- 应用自带标签下面的「艺术家」列出曲库里的所有艺术家，可以搜索，按歌曲数量或 A 到 Z 排序。
  艺术家是从歌曲里自动整理的，不算你的标签：不能加到歌曲上，也不会告诉 Tagi
- 同一位艺术家的几个名字可以归到一起（艺术家面板里的「别名…」），比如把 *Lo Ta-You* 归到*罗大佑*下面：
  所有地方都显示选中的名字，搜索、排序、组合、预设和查找重复都把它们当成一位，音乐文件不会改动。
  艺术家页最上面的「可能是同一位」按*罗大佑 (Lo Ta-You)* 这样的写法一组一组列出来，可以合并或忽略，不会自动合并
- **组合页**：用标签组合出歌单。标签筛选面板藏在歌单上方：下拉列表（或点击筛选按钮）显示，
  上推或滚动列表即收起。每个标签循环切换 *未使用 → 包含 → 限定 → 排除*（长按未使用的标签直接限定，长按其他标签复原）：
  带有任一“包含”标签（或）、带有全部“限定”标签（且）、且不带任何“排除”标签（非）的歌曲组成歌单，
  子标签的歌曲也算在内。包含*中文*、排除*粤语*即可得到其余所有中文歌；包含*日语*和*粤语*、限定*流行*
  即可得到其中的流行歌。只有“限定”标签时从整个曲库中筛选。筛选状态会被保存。
  组合和预设里也可以选艺术家（列表里能搜索），和标签一样组合，比如包含一位艺术家、排除*现场版*

### AI 标签助手
可选功能，使用你自己的 [DeepSeek](https://platform.deepseek.com) API Key（在设置中填写，只保存在本机）。
从标签页的 ✨ 按钮打开，或在歌曲的标签面板中点“AI 推荐”。
- **为歌曲选标签**：范围可选这首歌、正在播放的歌曲，或像组合页那样用标签和艺术家的包含、限定、排除来选
  （默认是还没有标签的歌曲）。AI 会收到你的标签树
  （包括上级关系和分组），为每首歌挑选标签。逐首预览结果（新增的标签会标出，移除的会划掉），
  再选择合并到现有标签或覆盖现有标签，应用后可撤销。歌曲分小批发送并显示进度；没有得到回答的歌曲
  可以单独重试，已得到的结果不会丢失
- **播放时推荐**：歌曲播放 10 秒后，AI 在后台为它挑选标签（默认只为没有标签的歌曲，两项都可以关闭）。
  在全屏播放器的标签页里以虚线标签显示，可以逐个贴上、全部贴上或重新推荐。结果会一直保留到标签库变化，
  重播同一首歌不会重复请求
- **整理标签库**：用自己的话说想怎么整理，或选一个快捷要求（从零建立标签体系、补充缺少的标签、
  合并重复标签、整理分组和层级、删掉没用的标签、拆分含义太杂的标签）。AI 会提出新建、改名、删除、合并、
  移动、拆分等修改并说明理由（拆分时可以逐首调整歌曲分到哪个新标签，原标签可保留为分组或删除），
  这些修改会先在标签库上校验（重名、找不到的标签、会形成循环的层级都会被剔除）。勾选要保留的修改
  （依赖于未勾选修改的会被跳过），也可以用一句话让 AI 修改方案，然后一次性应用，撤销会还原整个标签库。
  搭建完标签体系后，可以直接让 AI 接着为所有歌曲选标签
- **按标签找歌**：选「只贴勾选的」并勾选标签（或在标签页点标签，再点「让 AI 找适合的歌」），AI 会参考已经贴了它们的歌
  和它们在标签树里的位置，遍历所选歌曲里还没有这些标签的，找出适合的，确认后一次性贴上
- **按任务设置思考强度**：播放时推荐、批量选标签、整理标签库、按标签找歌各自选快速 / 均衡 / 深入，
  默认分别是均衡、快速、深入、快速；AI 相关设置都在设置里的「AI 标签助手」二级页面
- **Tagi**：助手的吉祥物，一个带表情的小标签，会思考、欢呼，没有 API Key 时打瞌睡，还会告诉你它在做什么
  （“翻唱片架中…”）。形象在设置里选：外形有颜文字（默认）和像素，动作有流畅（默认）和复古逐帧，可以任意搭配
- 在设置中选择模型（DeepSeek Flash 能看封面，V4 Pro 能力更强但不能看封面）、各任务的思考强度（见上），
  以及两项功能各自发送哪些歌曲信息（标题、艺术家、专辑、歌词、封面、已有标签）。
  贴了「不给 Tagi 看」标签的歌单独设置，默认什么都不发送。
  请求使用 DeepSeek 的 JSON Output 模式

### 收听统计
- 在本机记录每一次收听（包括后台和锁屏播放）：开始时间、实际播放时长和歌曲长度。
  歌曲（长于 30 秒）播放满一半或满 4 分钟即计为一次播放。“歌曲”页可以按播放次数排序，以后也可用于个性化推荐

### 用户界面
- 悬浮在底部标签栏上方的迷你播放器，显示当前同步歌词和进度；点击或上滑打开全屏播放器，长按在列表里定位到正在播放的歌曲（在歌曲页就地定位，否则去组合页；不在那里时默认直接去歌曲页定位，也可在设置里改为先提示）。
- 魅族 Flyme 状态栏歌词：播放时在状态栏显示正在唱的那句（设置里有开关，只在支持的设备上出现）。
- 通知栏和锁屏的上一首 / 播放 / 下一首使用与 App 一致的圆角图标（设置里有开关；在 Flyme 等显示 App 自带图标的系统上生效）。
  双语歌词默认显示原文，也可在设置中改为译文或两者
- 全屏播放器根据专辑封面取色（Palette），显示当前歌词；可切换到随播放滚动的歌词视图，
  当前行居中、上下边缘渐隐（点击某行跳转到该位置）。左滑进入这首歌的标签页：封面、标题和播放键
  跟随手指平滑地移到顶部的紧凑栏，其余空间显示 AI 推荐和按分组排列的全部标签。右滑进入播放队列：按实际播放顺序（随机播放时为打乱后的顺序）列出，打开时定位到当前歌曲，点击即可播放。
  上滑进入这首歌的评论页，上方是匹配和 Lyrico；横屏时评论占据封面的位置，旁边仍是播放控制。
  下拉或按返回键关闭。播放页不显示状态栏，从屏幕顶部边缘下滑可临时显示
- 禅模式运行时，全屏播放器右上角的小圆环显示当前阶段的进度；点一下弹出和禅模式页相同的控制面板（剩余时间、暂停、跳过、结束、音乐、屏幕常亮）。在设置里可以改为套在挖孔屏的摄像头上，也可以调整大小和粗细；还可以选择开始专注后打开播放页，而不是禅模式页
- 双击各页顶部的标题区域可回到列表顶部
- 支持 LRC 同步歌词，包括共用时间戳的多行歌词和 `[offset:]`。逐字歌词（增强 LRC 的 `<mm:ss.xx>`
  或行内时间标签）在全屏播放器中逐字点亮。共用时间戳的几行中，中日韩原文下的拉丁字母行会自动识别为注音
  （罗马音、粤拼、拼音），显示在原文上方；其余为译文
- 启动页居中显示 Logo，跟随系统深浅色；之后直接进入主界面，首次启动也不等扫描，歌曲边读边出现（歌曲页显示进度）
- 整个 App 的主题色：默认跟随正在播放的歌曲（默认按 Material 算法取封面主色调的柔和配色，也可选与播放页一致的配色：只用播放页上出现的颜色，鲜艳的保留原色，播放页只有淡色或黑白时同样用淡色调或灰色；换歌时渐变；封面颜色很淡时用低饱和的淡色调，黑白封面用灰色配色；没有封面时用后备颜色），也可选固定颜色（8 种）或跟随系统壁纸（Android 12+）；播放页保持自己的封面取色。
- 设置页（歌曲页右上角齿轮）：音乐库范围、重新扫描、重复的歌曲、艺术家名分割；外观（跟随系统 / 浅色 / 深色、主题色、预设显示方式、应用语言）；播放与歌词（播放页歌词、悬浮播放器、通知栏、忽略电池优化）；AI 标签助手；插件；备份与恢复、恢复默认设置（曲库、标签和 API Key 保留）；关于（版本、源代码、许可证、开源库及其许可证原文）
- 插件（在设置里）：运行为 [MusicFree](https://github.com/maotoumao/MusicFree) 编写的插件，用来查找音乐信息，不用来播放或下载。
  TagTunes 不自带也不推荐任何插件：从链接、文件或订阅源（插件列表）添加，需要时再同步或更新。每个插件都会显示它能做什么、
  访问过哪些网站，并在独立的进程里运行，接触不到你的音乐和应用数据。默认只用 https 连接，可以改为允许 http
- 把歌曲和平台上的歌对应起来（设置 → 插件 → 匹配歌曲，或在播放页、歌曲面板里匹配单首歌）：用 MusicFree 下载的歌直接从文件里识别，
  其余的用排在最前面的插件搜索，再比较歌名、艺术家、时长和版本。结果由你确认，只保存在应用里，不会写进音乐文件。
  为一个平台粘贴过一次歌曲链接后，就能打开或分享在它上面匹配的歌的网页
- 导入歌单（设置 → 插件）：粘贴链接，预览确认后，给歌单里你已有的歌贴上你选的标签，之后随时可以更新
- 中英文界面，支持 Android 13+ 的应用语言设置；支持浅色 / 深色主题
  （魅族 Flyme 上请关闭系统对第三方应用的强制深色，否则系统会在应用自带的深色主题之上再做一次反色）

## 技术栈

| 方面 | 库 |
| --- | --- |
| 界面 | Jetpack Compose、Material 3 |
| 数据库 | Room（歌曲、标签、歌曲–标签关联表，级联删除） |
| 偏好设置 | DataStore |
| 播放 | Media3 ExoPlayer + MediaSession |
| 标签 / 元数据 | jaudiotagger、MediaMetadataRetriever |
| 封面取色 | AndroidX Palette |
| 图片加载 | Coil 3 |
| AI 标签助手 | DeepSeek Chat Completions（JSON 模式），基于 `HttpURLConnection` + `org.json` |
| 插件 | 隔离进程里的 QuickJS（quickjs-kt）、OkHttp |

```
app/src/main/java/io/github/linnnnnn42/tagtunesa/
├── data/          Room 实体与 DAO、仓库、MediaStore 扫描、元数据读取、DeepSeek 客户端与提示词（data/ai）
├── domain/        纯 Kotlin 逻辑：LRC 解析、标签筛选、名称校验、搜索、封面取色、把 AI 建议对应到标签树
├── playback/      PlaybackService（MediaSessionService）与 PlayerController（MediaController）
├── plugins/       插件：保存、同步和更新，插件引擎和联网；在隔离进程里运行的部分在 plugins/script
└── ui/            ViewModel、各页面、迷你 / 全屏播放器、公共组件、主题
```

`domain` 包和 AI 提示词 / 回答解析有 JVM 单元测试：`./gradlew testDebugUnitTest`。

## 构建

需要 Android Studio（或 JDK 17+ 以及安装了 API 36 平台的 Android SDK）。

```shell
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk（已混淆压缩）
./gradlew installDebug         # 安装到已连接的设备
```

配置了正式签名时，Release 包用正式密钥签名。签名信息写在项目根目录的 `keystore.properties`
（它和密钥库文件都已加入 `.gitignore`），或者用同名的环境变量提供：

```properties
SIGNING_STORE_FILE=/path/to/tagtunes-release.jks
SIGNING_STORE_PASSWORD=...
SIGNING_KEY_ALIAS=tagtunes
SIGNING_KEY_PASSWORD=...
```

没有配置时会退回 debug 密钥，`assembleRelease` 仍然能打出可直接安装的包（Gradle 会给出警告）；
正式发布的 APK 一律使用正式密钥签名。

最低支持 Android 8.0（API 26）。

## 参与开发

这是一个个人项目，暂时不接受贡献（Pull Request）。欢迎在遵守 [GPL-3.0](#许可证) 的前提下 fork。

### 开发约定

提交信息遵循 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/v1.0.0/) 规范
（`<type>(<scope>): <description>`，例如 `feat(tags): add tag filter`）。克隆后执行一次下面的命令启用检查钩子：

```shell
git config core.hooksPath .githooks
```

图标：没有特殊理由时统一使用实心的 Material 图标（`Icons.Rounded.*`；需要随从右到左布局翻转的图标用
`Icons.AutoMirrored.Rounded.*`）。

每次推送到 `main` 和每个 Pull Request 都会运行 [CI](.github/workflows/ci.yml)：检查提交信息（与钩子相同的规则），
运行单元测试和 Android lint，构建 APK。lint 的任何警告都会让 CI 失败：要么修掉，要么在误报处用
`tools:ignore` / `@Suppress` 忽略并写明原因。本地可以先跑一遍：

```shell
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

修改数据库时：提高 `AppDatabase` 的版本号，加上对应的升级（Room 能自动推断的用 `AutoMigration`），并提交 Room
导出到 `app/schemas` 的新结构文件。[MigrationTest](app/src/test/java/io/github/linnnnnn42/tagtunesa/data/db/MigrationTest.kt)
会把以往每个版本的数据库连同数据升级上来；缺少升级或者升级丢了数据，测试都会失败。数据库丢失意味着用户给歌曲打的标签全部丢失。

依赖和 GitHub Actions 的更新由 [Dependabot](.github/dependabot.yml) 每周以 Pull Request 提出，次版本和修订号的更新
合并成一个，提交信息同样遵循 Conventional Commits（`build(deps): …`、`ci(deps): …`）。用「Rebase and merge」合并，
保持 `main` 的历史是一条直线。

### 发版

版本号遵循[语义化版本](https://semver.org/lang/zh-CN/spec/v2.0.0.html)，根据上次发版以来的提交决定：

| 提交 | 版本号 |
|---|---|
| 不兼容的改动（`!` 或 `BREAKING CHANGE:`）：数据或设置无法迁移、提高最低 Android 版本、移除功能 | 主版本，1.4.2 → 2.0.0 |
| `feat` | 次版本，1.4.2 → 1.5.0 |
| 只有 `fix` / `perf` | 修订号，1.4.2 → 1.4.3 |

`docs`、`refactor`、`chore` 等提交单独存在时不发版。

发版步骤：

1. 修改 `app/build.gradle.kts` 中的 `appVersion`；`versionCode` 由它算出
   （主版本 × 10000 + 次版本 × 100 + 修订号，1.2.3 即 10203）。
2. 在 [CHANGELOG.md](CHANGELOG.md) 和中文版 [CHANGELOG-zh.md](CHANGELOG-zh.md) 中各加上这个版本的一节，写明日期；
   Release 说明由两者拼成，英文在前。
3. 以 `chore(release): 1.2.3` 提交，打标签 `v1.2.3`，一起推送：
   `git push origin main v1.2.3`。

推送标签会触发[发版工作流](.github/workflows/release.yml)：检查标签与 `appVersion` 一致，运行单元测试，
用正式密钥打包，然后发布 GitHub Release「TagTunes 1.2.3」，附上 `TagTunes-1.2.3.apk`，并以中英文更新日志中
这个版本的一节作为说明。仓库需要配置这些 Secrets：

| Secret | 内容 |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | 密钥库文件的 base64 编码 |
| `SIGNING_STORE_PASSWORD` | 密钥库密码 |
| `SIGNING_KEY_ALIAS` | 密钥别名 |
| `SIGNING_KEY_PASSWORD` | 密钥密码 |

请把密钥库和密码妥善备份：Android 只允许用同一个密钥签名的 APK 升级应用，密钥丢失后，用户只能卸载
（标签随之丢失）再安装新密钥签名的版本。

## 致谢

本项目用到了下面这些库，它们各自遵循自己的许可证。版权声明和许可证原文在 [licenses](licenses) 里，
应用内也可以在设置 → 关于 → 开源库里查看。

| 库 | 用途 | 许可证 |
|---|---|---|
| [Media3](https://developer.android.com/media/media3) | 播放与媒体会话 | Apache-2.0 |
| [jaudiotagger](https://bitbucket.org/ijabz/jaudiotagger) | 读取音频标签 | LGPL-2.1-or-later |
| [Coil](https://coil-kt.github.io/coil/) | 图片加载 | Apache-2.0 |
| [Jetpack Compose](https://developer.android.com/compose)、[Room](https://developer.android.com/training/data-storage/room)、[DataStore](https://developer.android.com/topic/libraries/architecture/datastore)、[Palette](https://developer.android.com/develop/ui/views/graphics/palette-colors) 等 AndroidX 库 | 界面、数据库、设置、封面取色 | Apache-2.0 |
| [MaterialKolor 的 Material Color Utilities](https://github.com/jordond/materialkolor) | 从封面生成主题色 | Apache-2.0、MIT |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | 并发 | Apache-2.0 |
| [Kotlin 标准库](https://kotlinlang.org/) | Kotlin 语言自带的库 | Apache-2.0、BSD-3-Clause |
| [Guava](https://github.com/google/guava) | Media3 用到 | Apache-2.0 |
| [quickjs-kt](https://github.com/dokar3/quickjs-kt) | 运行插件 | Apache-2.0 |
| [QuickJS](https://bellard.org/quickjs/)、[c-vector](https://github.com/eteran/c-vector) | quickjs-kt 内含 | MIT |
| [OkHttp](https://square.github.io/okhttp/) | 插件联网 | Apache-2.0 |
| [Public Suffix List](https://publicsuffix.org/) | OkHttp 内含 | MPL-2.0 |
| [cheerio](https://cheerio.js.org/) 及其依赖 | 供插件使用 | MIT、BSD-2-Clause、ISC |
| [crypto-js](https://github.com/brix/crypto-js)、[Day.js](https://day.js.org/)、[he](https://github.com/mathiasbynens/he) | 供插件使用 | MIT |
| [qs](https://github.com/ljharb/qs) 及其依赖 | 供插件使用 | BSD-3-Clause、MIT |
| [big-integer](https://github.com/peterolson/BigInteger.js) | 供插件使用 | Unlicense |
| [Okio](https://square.github.io/okio/) | Coil、DataStore 和 OkHttp 用到 | Apache-2.0 |
| [Accompanist Drawable Painter](https://google.github.io/accompanist/) | Coil 用到 | Apache-2.0 |
| [Protocol Buffers](https://protobuf.dev/) | DataStore 内含 | BSD-3-Clause |
| [Noto Sans CJK](https://github.com/notofonts/noto-cjk)（字体） | Tagi 的颜文字表情 | OFL-1.1 |
| [思源宋体 Source Han Serif](https://github.com/adobe-fonts/source-han-serif)（字体） | 禅模式九九消寒图的文字 | OFL-1.1 |

jaudiotagger 未经修改，直接使用 Maven Central 上发布的版本，源码可从上面的链接获取。

Tagi 的颜文字用 TagiFace 字体绘制。它是 Noto Sans CJK SC Bold 的子集，只保留了颜文字用到的几个字符，并改了名，
版权归 © 2014-2021 Adobe (http://www.adobe.com/)。它仍遵循 SIL Open Font License 1.1，许可证全文见
[licenses/OFL-TagiFace.txt](licenses/OFL-TagiFace.txt)，字体文件内也附有一份；
[tools/tagi_face_font.py](tools/tagi_face_font.py) 可以从原字体重新生成它。

禅模式九九消寒图的九个字用 TagiXiaohan 字体的轮廓绘制。它是思源宋体 TW SemiBold（Source Han Serif TW SemiBold）
的子集，只保留了这九个字，并改了名，版权归 © 2017-2024 Adobe (http://www.adobe.com/)，保留字体名 'Source'。
它仍遵循 SIL Open Font License 1.1，许可证全文见
[licenses/OFL-TagiXiaohan.txt](licenses/OFL-TagiXiaohan.txt)，字体文件内也附有一份。
字体放在 [tools](tools) 里，不打包进应用：[tools/xiaohan_font.py](tools/xiaohan_font.py) 可以从原字体重新生成它，
[tools/xiaohan_strokes.py](tools/xiaohan_strokes.py) 把它的轮廓写进应用的代码。

## 许可证

Copyright (C) 2025-2026 Linnnnnn42

本程序是自由软件：你可以依据自由软件基金会发布的 GNU 通用公共许可证（GPL）第 3 版，
或（由你选择）任何更新的版本，重新分发和/或修改本程序。

发布本程序是希望它有用，但不提供任何担保，甚至不包括对适销性或特定用途适用性的默示担保。
详情参见 GNU 通用公共许可证。

你应该已随本程序收到一份 GNU 通用公共许可证的副本（见 [LICENSE](LICENSE)）；如果没有，请访问
<https://www.gnu.org/licenses/>。以上为中文说明，具有法律效力的是 [LICENSE](LICENSE) 中的英文原文。
