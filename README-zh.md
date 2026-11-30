# 标签音乐（Android）

一个基于标签的本地音乐播放器，使用 Kotlin 与 Jetpack Compose 构建，
是 [TagMusicPlayer](../TagMusicPlayer)（React Native / Expo）的原生重写版本。

其他语言版本: [English](README.md), [中文](README-zh.md).

## 功能

### 音乐播放
- 播放、暂停、上一首 / 下一首、拖动进度、随机播放、循环模式（不循环 / 列表循环 / 单曲循环）
- 基于 Media3 `MediaSessionService` 的后台播放：媒体通知、锁屏控制、耳机与蓝牙按键，
  拔出耳机自动暂停，正确处理音频焦点
- 播放队列就是你开始播放时所在的列表（标签播放列表，或（筛选后的）歌曲列表）
- 下次启动时恢复上次的播放队列和进度（暂停状态）
- 无法播放的文件会自动跳过并提示

### 音乐库管理
- 通过 MediaStore 扫描设备上的音乐，默认只显示 `Music/` 文件夹
  （可在设置中切换为全部音乐，切换不会丢失任何标签）
- 增量更新：只重新解析新增 / 修改的文件，自动移除已删除的文件；设备上文件变化时自动刷新
- 使用 jaudiotagger 读取标签（MP3、FLAC、OGG、M4A、WAV 等），失败时回退到
  `MediaMetadataRetriever`：标题、艺术家、专辑、封面、歌词（ID3 USLT / SYLT、Vorbis
  `LYRICS` / `UNSYNCEDLYRICS`、MP4 `©lyr`），以及可读取时同名的 `.lrc` 歌词文件
- 按标题、作者、歌词搜索（可多选）；按标题、作者、添加时间、时长排序。搜索框藏在歌曲列表上方：
  在列表顶部下拉（或点击搜索按钮）显示，收起后搜索结果保留
- 安装了 [Lyrico](https://github.com/Replica0110/Lyrico) 时，可以在歌曲面板中用它编辑歌曲的标签、歌词和封面（在设置中打开后，全屏播放器里也有这个按钮）
  （[外部编辑](https://replica0110.github.io/Lyrico/guide/external-edit.html)）。系统会先请求允许修改该文件；
  Lyrico 保存后会重新读取这首歌

### 标签
- 点击 **+** 新建标签（可直接设为分组标签）。向左滑动单个标签可设置层级、重命名或删除；
  长按标签（或点击多选按钮）进入多选，可批量删除。删除需确认，并可撤销；标签名会校验
  （不能为空、不能包含表情符号、少于 25 个字符、不区分大小写不可重复）
- **嵌套标签**：标签可以包含其他标签，比如把*粤语*、*闽南语*、*国语*放在*中文*下面。
  一个标签可以有多个上级，但不能（间接）包含它自己。子标签的歌曲也会计入它的所有上级标签。
  标签页里每个顶层标签是一张卡片，里面是它的文件夹树（带连接线，点文件夹可折叠）；
  通过左滑菜单里的“层级”操作选择上级标签和子标签，或直接新建子标签
- **分组标签**（“层级”面板中的“仅作分组”开关）只用来归类子标签，比如*中文*、*英文*上面的*按语言*：
  它不能直接添加到歌曲上，但仍可在正在播放页筛选，代表它的所有子标签
- 每个标签行右侧轮流展示该标签下最常听歌曲的封面（最多三张）
- 在全屏播放器中为正在播放的歌曲添加 / 移除标签，或在任意列表中长按（或左滑）歌曲编辑标签。
  两处都可以点“新建标签”新建一个标签并立即加到这首歌上，全屏播放器里的对话框会采用封面配色；
  歌曲通过子标签间接拥有的标签会特别标出
- **正在播放页**：用标签组成播放列表。标签筛选面板藏在歌单上方：下拉列表（或点击筛选按钮）显示，
  上推或滚动列表即收起。每个标签循环切换 *未使用 → 包含 → 排除*；
  带有任一“包含”标签、且不带任何“排除”标签的歌曲组成播放列表，子标签的歌曲也算在内
  （包含*中文*、排除*粤语*即可得到其余所有中文歌）。筛选状态会被保存。

### AI 标签助手
可选功能，使用你自己的 [DeepSeek](https://platform.deepseek.com) API Key（在设置中填写，只保存在本机）。
从标签页的 ✨ 按钮打开，或在歌曲的标签面板中点“AI 推荐”。
- **为歌曲选标签**：范围可选这首歌、正在播放的歌曲、还没有标签的歌曲或所有歌曲。AI 会收到你的标签树
  （包括上级关系和分组），为每首歌挑选标签。逐首预览结果（新增的标签会标出，移除的会划掉），
  再选择合并到现有标签或覆盖现有标签，应用后可撤销。歌曲分小批发送并显示进度；没有得到回答的歌曲
  可以单独重试，已得到的结果不会丢失
- **推荐新标签**：AI 浏览整个音乐库，给出一套完整的标签体系（适合刚开始使用，包含分组标签），
  或为已有的体系补充几个缺少的标签。每个标签都带有它在树中的位置（可以有多个上级）、是否为分组和推荐理由。
  勾选要创建的标签即可；搭建完标签体系后，可以直接让 AI 接着为所有歌曲选标签
- 在设置中选择模型（DeepSeek Flash 能看封面，V4 Pro 能力更强但不能看封面）、响应速度
  （不思考、简单思考或仔细思考），以及两项功能各自发送哪些歌曲信息（标题、作者、专辑、歌词、封面、已有标签）。
  请求使用 DeepSeek 的 JSON Output 模式

### 收听统计
- 在本机记录每一次收听（包括后台和锁屏播放）：开始时间、实际播放时长和歌曲长度。
  歌曲（长于 30 秒）播放满一半或满 4 分钟即计为一次播放。上面的标签封面基于这些数据，以后也可用于个性化推荐

### 用户界面
- 悬浮在底部标签栏上方的迷你播放器，显示当前同步歌词和进度；点击或上滑打开全屏播放器。
  双语歌词可选择显示原文、译文或两者（在设置中切换）
- 全屏播放器根据专辑封面取色（Palette），显示当前歌词；可切换到随播放滚动的歌词视图，
  当前行居中、上下边缘渐隐（点击某行跳转到该位置）。标签区默认收起，上滑或点击小箭头展开；
  下拉或按返回键关闭
- 双击各页顶部的标题区域可回到列表顶部
- 支持 LRC 同步歌词，包括共用时间戳的多行歌词和 `[offset:]`。逐字歌词（增强 LRC 的 `<mm:ss.xx>`
  或行内时间标签）在全屏播放器中逐字点亮。共用时间戳的几行中，中日韩原文下的拉丁字母行会自动识别为注音
  （罗马音、粤拼、拼音），显示在原文上方；其余为译文
- 首次启动时显示扫描进度的动画启动屏
- 设置页（歌曲页右上角齿轮）：音乐库范围、重新扫描、主题（跟随系统 / 浅色 / 深色）、播放页歌词（逐字高亮、注音）、悬浮播放器歌词、AI 标签助手、全屏播放器中的 Lyrico 按钮、应用语言、版本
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

```
app/src/main/java/io/github/linnnnnn42/tagtunesa/
├── data/          Room 实体与 DAO、仓库、MediaStore 扫描、元数据读取、DeepSeek 客户端与提示词（data/ai）
├── domain/        纯 Kotlin 逻辑：LRC 解析、标签筛选、名称校验、搜索、封面取色、把 AI 建议对应到标签树
├── playback/      PlaybackService（MediaSessionService）与 PlayerController（MediaController）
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

Release 包使用 debug 密钥签名以便直接安装；发布前请在 `app/build.gradle.kts` 中配置自己的 `signingConfig`。

最低支持 Android 8.0（API 26）。

## 参与开发

提交信息遵循 [Conventional Commits](https://www.conventionalcommits.org/zh-hans/v1.0.0/) 规范
（`<type>(<scope>): <description>`，例如 `feat(tags): add tag filter`）。克隆后执行一次下面的命令启用检查钩子：

```shell
git config core.hooksPath .githooks
```

图标：没有特殊理由时统一使用实心的 Material 图标（`Icons.Rounded.*`；需要随从右到左布局翻转的图标用
`Icons.AutoMirrored.Rounded.*`）。
