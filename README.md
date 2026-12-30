# 拾音

「拾音」是一个在 Windows 电脑上本地运行的音乐竞猜小游戏：听一段，猜一首。电脑当服务器，手机和电脑在同一个局域网（同一 Wi-Fi 或同一路由器的网线）就能一起玩。
题库就是你自己的 `music/` 文件夹，游戏本身不接任何在线音乐接口、不做音频识别、不需要数据库。

- 后端：Java 17+ + Spring Boot 3.5.16 + Maven（本机已用 Microsoft OpenJDK 25.0.5.1 实测通过；3.5.16 是 3.5.x 当前最新稳定版）
- 前端：原生 HTML / CSS / JS + `<audio>`，无框架、无构建步骤
- 数据：题库是磁盘上的音频文件；最高分按「板块 + 玩法 + 难度」存 `data/highscores.json`
- 玩法：猜歌名 / 猜歌手 / 猜年代 / 接歌词；难度：普通 / 困难
- 普通难度不限播放时长、按用时计分；困难难度只播前 10 秒，到点自动暂停并锁定，答对得单题满分
- 接歌词：每首歌有三种唱法——前奏结束后唱开头两句，或从两种副歌起点之一唱两句——每次抽到随机选一种；唱完两句自动暂停并锁定（两种难度都是），输入下一句歌词；同一首歌再抽到会换一种，需要同名的 `.lrc` 歌词文件
- 总分 100 分：单题满分 = 100 ÷ 题数；已取消「继续听」和额外扣分
- 访问：电脑 `http://localhost:8080`，手机 `http://电脑IP:8080`

---

## 一、第一次使用（照着做就行）

### 1. 装 JDK 17 或更高版本

需要 JDK（不是 JRE）。**这台电脑已经装好 Microsoft OpenJDK 25.0.5.1，可以直接跳到第 2 步**；其他电脑二选一：

- Microsoft OpenJDK 17：<https://learn.microsoft.com/java/openjdk/download>
- Eclipse Temurin 17：<https://adoptium.net/temurin/releases/?version=17>

安装完成后 **新开一个 PowerShell 或 CMD 窗口**，执行：

```powershell
java -version
javac -version
```

两条都应显示 `17.x`。如果提示「不是内部或外部命令」，说明没进 PATH，需要把 JDK 的 `bin` 目录（例如 `C:\Program Files\Microsoft\jdk-17.0.13.11-hotspot\bin`）加到系统环境变量 `Path` 里，再重开窗口。

> JDK 17 / 21 / 25 都可以（本机是 25.0.5.1）；JDK 8 / 11 编译不了 Spring Boot 3。

### 2. 把歌放进 music/

在项目根目录的 `music/` 下建「板块」文件夹，把音频放进去：

```
music/
├─ 华语经典/
│  ├─ 七里香 - 周杰伦.mp3
│  └─ 后来 - 刘若英.mp3
├─ 动漫歌曲/
│  └─ 残酷天使的行动纲领 - 高桥洋子.mp3
└─ 周杰伦/
   └─ 晴天 - 周杰伦.mp3
```

- 文件夹名 = 板块名，文件夹里的音频 = 题目
- 文件名格式：`歌名 - 歌手.mp3`（分隔符是「空格 + 减号 + 空格」）
- 想玩「猜年代」时，文件名再加第三段：`歌名 - 歌手 - 1998.mp3`，支持 `1998` 或 `90s`，会归入 80s/90s/00s/10s/20s
- 支持 **mp3 / wav / m4a / ogg**（手机浏览器对 ogg 支持较差，优先用 mp3）
- 加歌或删歌后，在网页「选题库」页点「刷新」或刷新页面即可，**不用重启程序**

### 2.5 用脚本批量下载歌曲（可选）

项目自带一个歌曲批量下载工具（基于 yt-dlp，自动装好）：

- **准备要下的歌**：编辑根目录的 `歌单.txt`，每行一首，格式 `歌手 - 歌名 - 年份`（`#` 开头的行为注释）。链接也可以直接放一行。
  例：
  ```
  罗大佑 - 恋曲1990 - 1988
  周杰伦 - 双截棍 - 2001
  https://www.bilibili.com/...
  ```
- **下载**：双击 `download.bat`。脚本会：
  - 自动在「Bilibili / YouTube」搜索该歌，挑最匹配的一条来下载
  - 转成 mp3（192kbps），自动命名为 `歌名 - 歌手 - 年份.mp3` 放进 `music/华语经典/`
  - 已存在的歌自动跳过；单首失败不影响后面继续
- 首次运行会自动安装 yt-dlp（需联网），之后离线也能反复用
- 想输出到别的板块：把 `download.bat` 里的 `music\华语经典` 改成其它路径，或运行 `python download_songs.py --out 目标目录`
- 说明：脚本只在你点「下载」时运行；从视频站抓音频仅供个人学习娱乐，请勿传播或商用

### 2.6 为「接歌词」准备歌词（可选）

「接歌词」需要与音频同名的 `.lrc` 歌词文件（带时间轴），放在音频旁边：

```
music/华语经典/七里香 - 周杰伦.mp3
music/华语经典/七里香 - 周杰伦.lrc
```

- 支持多时间戳、`[offset:…]`、`[mm:ss.xx]` / `[mm:ss.xxx]` 等常见 LRC 写法；`[00:00.00] 作词 : xxx` 这类制作信息行和「男：」这样的演唱者标签会自动忽略
- 没有 `.lrc`（或解析不出可用的连续三句歌词）的歌仍可玩其他玩法，只是不进入「接歌词」题库；板块开局面板会显示「本玩法可用 N 首」
- 项目自带抓取脚本 `fetch_lyrics.py`：按 `music/<板块>/` 下的音频文件名，在网易云音乐搜索同名歌曲（歌名、歌手都要匹配才采纳），把歌词保存为同名 `.lrc`：

  ```powershell
  python fetch_lyrics.py --board 华语经典     # 只处理一个板块（可重复指定；不传则处理全部板块）
  python fetch_lyrics.py --force             # 覆盖已有 .lrc
  python fetch_lyrics.py --limit 5           # 只处理前 N 首（调试用）
  ```

  - 需要联网；已存在的 `.lrc` 默认跳过，中断后重新运行即可续抓；单首失败不影响后面
  - 结果会记在 `tools/dl/歌词抓取日志.txt`，没抓到的歌列在 `tools/dl/歌词未抓到.txt`
  - 抓到的歌词版权归原权利人，仅供本地个人学习娱乐使用
- 也可以自己手动放 `.lrc`（UTF-8 编码，文件名去掉音频扩展名后保持一致），放好后在网页「选题库」页点「刷新」即可，不用重启程序

### 3. 启动

**最简单：双击项目根目录的 `start.cmd`**

它会自动找到本机的 JDK 25、设置好环境变量，并用项目自带的 Maven 启动；
即使系统 PATH 里的 `java` 还指向旧版 25.0.2（已损坏）也不影响。
从 GitHub 克隆下来时没有 `tools/` 目录，`start.cmd` 会自动改用 `mvnw` 下载 Maven。

也可以先打开 PowerShell，再运行：

```powershell
cd E:\deepseek-harness\default-workspace\music-guess
.\start.cmd
```

用 Maven Wrapper（首次会额外下载 Maven）：

```powershell
.\mvnw.cmd spring-boot:run
```

已经装过 Maven 3.9+ 的话：

```powershell
mvn spring-boot:run
```

> **首次启动需要联网**：要下载 Spring Boot 依赖（`start.cmd` 自带 Maven，不用再下 Maven），视网络情况几分钟；之后有本地缓存就很快。慢的话按文末「依赖下载慢」换镜像。
>
> 停止：在启动窗口按 `Ctrl+C`，或直接关掉窗口。

看到类似下面的输出就成功了：

```
============================================================
  拾音 已启动，监听 0.0.0.0:8080
------------------------------------------------------------
  手机浏览器输入下面地址（与电脑在同一个局域网：同一 Wi-Fi、同一路由器或热点）:
    http://192.168.1.5:8080
  本机访问: http://localhost:8080
------------------------------------------------------------
  题库目录: ...\music
  已扫描到: 3 个板块 / 5 首歌
============================================================
```

### 4. 电脑上打开

浏览器访问 <http://localhost:8080>。

### 5. 手机上打开

手机和电脑在 **同一个局域网**（同一 Wi-Fi，或电脑用网线、手机连同一路由器的 Wi-Fi；也可以是同一个热点），在手机浏览器地址栏输入启动日志里的地址，例如：

```
http://192.168.1.5:8080
```

注意要带 `http://` 和端口号，不要只输 IP。打不开请看下面「手机访问与防火墙」。

---

## 二、手机访问与防火墙

### 怎么查电脑的局域网 IP

PowerShell：

```powershell
ipconfig
```

在「无线局域网适配器 WLAN」或「以太网适配器」下找 **IPv4 地址**，例如 `192.168.1.5`。
也可以只列出 IPv4：

```powershell
(Get-NetIPAddress -AddressFamily IPv4).IPAddress
```

### 手机还是打不开？按顺序排查

1. 手机和电脑是不是在同一个局域网（同一 Wi-Fi / 路由器 / 热点；手机用流量是打不开的）。
2. 地址有没有写全：`http://192.168.1.5:8080`。
3. **Windows 防火墙**是否放行了 8080 端口（最常见原因，见下一节）。
4. 电脑当前网络在 Windows 里是不是被标成了「公用网络」——公用网络默认拦截入站，改成「专用网络」或按下面命令放行。
5. 路由器是否开启了「AP 隔离 / 客户端隔离」——开了的话同一 Wi-Fi 的设备互相访问不了，去路由器后台关掉。
6. 电脑 IP 变了（DHCP 重新分配），以启动日志里打印的地址为准。
7. 公司/学校网络可能禁止设备互访，换成手机热点试试。

### Windows 防火墙放行 8080（需要管理员）

以**管理员身份**打开 PowerShell 或 CMD，执行：

```powershell
netsh advfirewall firewall add rule name="MusicGuess 8080" dir=in action=allow protocol=TCP localport=8080
```

删除这条规则：

```powershell
netsh advfirewall firewall delete rule name="MusicGuess 8080"
```

图形界面做法：

1. Windows 安全中心 →「防火墙和网络保护」→「高级设置」
2. 左侧「入站规则」→ 右侧「新建规则」
3. 类型选「端口」→ TCP → 特定本地端口填 `8080`
4. 操作选「允许连接」→ 配置文件勾选「专用」和「公用」→ 命名保存

> 只在自己信任的局域网里放行。不要把 8080 映射到公网，也不要在公共 Wi-Fi 下长期开着。

### 用手机热点 / 电脑热点

**手机开热点，电脑连手机热点：**

1. 手机：设置 → 个人热点 → 打开（建议设密码）
2. 电脑：连上这个热点
3. 电脑上启动游戏，日志会打印新的 `http://172.20.10.x:8080` 或 `http://192.168.43.x:8080`
4. 手机浏览器输入这个地址

> 部分手机的热点会隔离已连接设备，导致手机访问不了电脑。遇到这种情况，改用「电脑开热点」。

**电脑开热点，手机连电脑：**

1. Windows：设置 → 网络和 Internet → 移动热点 → 打开
2. 手机连这个热点
3. 电脑上启动游戏，用日志里的地址访问（一般是 `http://192.168.137.1:8080`）
4. 若仍打不开，同样按上面的防火墙步骤放行 8080

---

## 三、玩法与规则

- 首页先选玩法（猜歌名 / 猜歌手 / 猜年代 / 接歌词），在底部选难度（普通 / 困难），再点「选择题库」；点板块后在弹层选题数 5 / 10 / 20 / 自定义并开始
- 首页右上角「?」按钮打开玩法规则；规则浮层可关闭，手机端内容可滚动
- 一局内随机抽题，不重复
- 两种难度：
  - **普通**：不限播放时长，可反复暂停 / 继续播放；答对按用时计分
  - **困难**：猜歌名、猜歌手、猜年代只播前 10 秒；到点自动暂停、停声并锁定，不能再播放；答对得单题满分，答错 / 跳过 0 分
  - **接歌词**（两种难度相同）：每首歌随机选三种唱段里的一种——前奏后唱开头两句（答第三句），或从两种副歌起点之一唱两句（答下一句）——唱到下一句的时间戳自动暂停并锁定，不能再往后听；普通按用时计分，困难答对得单题满分
- 游戏屏用中央的大圆形按钮播放 / 暂停；下方进度条显示当前音频位置，不能拖动。进度条在暂停时停住，困难模式到点后停在满格
- 右上角显示本题累计听题用时；进度条下方左侧显示当前音频已播时间，右侧显示总时长（普通为歌曲时长，困难为 10 秒上限）。计时在暂停时停住，继续播放后接着累计
- 游戏过程中不显示分数；单题得分只在答题反馈及结果页展示
- 游戏屏不再提供「继续听」；暂停后没有额外扣分
- 猜歌名 / 猜歌手：播放后暂停，输入答案再点「提交」；猜年代在播放或暂停时点选年代即可提交
- 接歌词：每首歌固定有三种出题唱段，每次抽到这首歌等概率随机选一种——
  1. **开头型**：前奏结束后从第一句真正开唱的歌词起播（跳过歌首的作词/制作信息、ISRC 编码行），屏幕显示第 1、2 句，唱到第 3 句时间戳自动暂停，玩家接第 3 句；
  2. **副歌甲**：可用副歌候选（重复出现的副歌、重复单句附近、无重复时取中部窗口）里开始最早的一段，且歌词文字与开头型不同；
  3. **副歌乙**：可用副歌候选里开始最晚的一段，且歌词文字与前两种都不同。
  唱完两句后自动暂停并锁定（不能继续往后听，防止剧透）；输入紧接的下一句歌词再点「提交」，揭晓后显示这句歌词、歌名、歌手。歌一开头就是副歌的歌曲，两个副歌候选会跳过与开头型同词的窗口；极少数整首只有两种不同歌词窗口的歌曲（如《情人》《姐妹》），第三候选退而取同一段副歌在歌里更靠后的一遍（提示词相同、播放区间不同），保证仍能从三种里随机
- 判定：**只比答案本身**；猜歌名 / 猜歌手分别只比歌名 / 歌手，歌手只展示不参与歌名判定；忽略空格、大小写、全角 / 半角、简繁差异
- 接歌词判定更宽松：忽略空格、标点、大小写、全角 / 半角、简繁差异；答出答案的一部分（至少 3 个字）或有一两个字的笔误（编辑距离 ≤ 2 且答案不少于 5 个字）也算对
- 猜歌手的歌手字段支持 `/`、`、`、`&`、`,`、`，`、`feat.`、`ft.` 分隔，答对其中任意一位算对
- 跳过需二次确认：第一次点「跳过」只进入确认态（按钮变红并显示「再点一次确认跳过」，3 秒内不再点会自动恢复）；再次点击才真正跳过，随后立即停止播放、本题 0 分并显示正确答案。同样不会自动跳转，需点「下一题」继续，最后一题按钮为「查看结果」
- 计分（总分 100 分；单题得分展示保留 2 位小数，总分四舍五入到整数）：

  - **单题满分 = 100 ÷ 本局题数**，内部高精度计算，不提前四舍五入
  - 普通难度：单题得分 = 单题满分 × 时间分 / 100。答对时 3 秒内时间分 100；之后每多 1 个整数秒扣 1 分，最低 0 分；答错或跳过 0 分
  - 困难难度：答对得单题满分，答错 / 跳过 0 分，不看用时
  - 总分：各题得分高精度累加后四舍五入到整数

  > 例：5 题时单题满分 20 分；某题 4.9 秒答对，时间分 99 → 该题 19.8 分。

- 结果页：总分、每题对错或「跳过」、每题用时、单题得分、正确答案；可以「再来一局」或「换板块」
- 右上角可开关音效（用 Web Audio 合成，不需要音频文件）

### 最高分

每个板块的每种「玩法 + 难度」组合分别记录历史最高分，保存在：

```
data/highscores.json
```

删掉这个文件就等于清空最高分。写入采用「临时文件 + 原子替换」，程序异常退出不会写坏；万一文件损坏，启动时会自动备份成 `highscores.json.broken-时间戳` 并重建。

> 旧版本按模式记录的成绩会在首次启动时自动迁移并先备份为 `highscores.json.bak`：`normal` → 猜歌名 / 普通，`preview10` 或 `preview15` → 猜歌名 / 困难，`guess-singer` → 猜歌手 / 普通，`guess-era` → 猜年代 / 普通；旧版满分 `题数 × 100` 会按百分比换算成 100 分制（`total` 统一为 100），已经是 100 分制的记录不会重复换算。

> 对局过程只存在内存里，中途关掉程序这一局就没了（已保存的最高分不受影响）。

---

## 四、项目结构

```
music-guess/
├─ pom.xml
├─ start.cmd                            ← 双击启动（自动找 JDK，使用自带 Maven）
├─ fetch_lyrics.py                      ← 歌词抓取脚本（按歌名 + 歌手搜索并保存同名 .lrc）
├─ download.bat                         ← 双击批量下载歌曲（读歌单.txt）
├─ download_songs.py                    ← 下载脚本本体（download.bat 会调用）
├─ 歌单.txt                             ← 下载清单：每行「歌手 - 歌名 - 年份」
├─ mvnw / mvnw.cmd / .mvn/wrapper/     ← Maven Wrapper，没装 Maven 也能跑
├─ tools/apache-maven-3.9.16/          ← 本地自带 Maven（不提交到 Git）
├─ README.md
├─ music/                              ← 题库（自己放歌）
│  ├─ 华语经典/
│  ├─ 动漫歌曲/
│  ├─ 周杰伦/
│  └─ 使用说明.txt
├─ data/highscores.json                ← 首次得分后自动生成
└─ src/
   ├─ main/java/com/guesssong/
   │  ├─ GuessSongApplication.java
   │  ├─ config/        AppProperties / WebConfig / LanAddressReporter
│  ├─ catalog/       Song / Board / MusicScanner / MusicLibrary / EraBucket / EraParser / LyricLine / LrcParser / ChorusFinder / LyricsClip
│  ├─ game/          GameService / GameSession / Question / GameMode / AnswerKind / ScoreCalculator / TitleMatcher / ArtistMatcher / LyricMatcher
   │  ├─ score/         HighScore / HighScoreStore
   │  └─ web/           ApiController / ApiExceptionHandler / ApiExceptions
   ├─ main/resources/
   │  ├─ application.yml
   │  └─ static/        index.html / css / js / manifest.json / icons
   └─ test/java/com/guesssong/          ← 单元测试 + 接口集成测试
```

## 五、接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/boards` | 板块列表（含歌曲数 `count`、可用于各玩法的 `singerCount` / `eraCount` / `lyricCount`、各玩法 × 难度的最高分） |
| POST | `/api/games` | 开一局：`{boardId, count, gameplay, difficulty}`；gameplay 为 guess-name / guess-singer / guess-era / guess-lyric，difficulty 为 normal / hard；返回音频地址与每题限播秒数（困难 10 秒，普通 0 不限）。guess-lyric 每题还带 `hintLines`（已唱的两句提示）、`playStartSeconds`（提示起点）、`pauseAtSeconds`（锁定位置）；同一首歌每次开局会从三种唱段（开头型 + 两种副歌起点）里随机选一种，所以这几个值每次可能不同 |
| POST | `/api/games/{gameId}/answer` | 提交答案：`{index, answer, elapsedMs}` |
| POST | `/api/games/{gameId}/skip` | 跳过：`{index}` |
| POST | `/api/games/{gameId}/finish` | 结算并写最高分 |
| GET | `/music/**` | 音频（支持 Range，可拖动进度） |

---

## 六、常见问题

**Q：`java -version` 报「不是内部或外部命令」/ 版本不是 17**
装 JDK 17 后要把 `bin` 目录加进 `Path`，并重新打开终端。注意 `java -version` 是 JDK 还是 JRE：`javac -version` 也要能用。

**Q：启动报 `Port 8080 was already in use`**
换端口：

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"
```

然后手机访问地址也改成 `:8081`。

**Q：手机能打开页面，但点了播放没声音**
先看手机媒体音量、是否静音；再确认音频格式（优先 mp3，Safari 不支持 ogg）；iOS 必须由用户点击触发播放，本游戏已经按这个限制实现。电脑上音量也要打开。

**Q：网页能开，但板块是空的**
`music/` 下要有「子文件夹 + 音频文件」；文件名不能是隐藏文件；扩展名必须是 mp3/wav/m4a/ogg。放好后在「选题库」页点「刷新」。

**Q：改了歌名/换了歌，页面还是旧的**
点「选题库」页的「刷新」（或刷新浏览器）；音频文件如果被同名替换，浏览器可能缓存，强制刷新（Ctrl+F5）即可。

**Q：最高分没更新**
只有超过历史最高分才会写入；同一局重复结算会被拒绝。数据在 `data/highscores.json`。

**Q：mvnw 下载慢 / 下载失败**
`.\mvnw.cmd` 第一次会从 Maven Central 下载 Maven 3.9.16。网络慢时，可以编辑 `.mvn/wrapper/maven-wrapper.properties`，把 `distributionUrl` 换成国内镜像上的同一个 zip；或者干脆自己装一个 Maven 3.9+，用 `mvn spring-boot:run`。

**Q：依赖下载慢**
在 `C:\Users\你的用户名\.m2\settings.xml` 里加阿里云镜像（没有这个文件就新建）：

```xml
<settings>
  <mirrors>
    <mirror>
      <id>aliyunmaven</id>
      <mirrorOf>*</mirrorOf>
      <name>阿里云公共仓库</name>
      <url>https://maven.aliyun.com/repository/public</url>
    </mirror>
  </mirrors>
</settings>
```

**Q：双击 start.cmd 闪退 / 提示 Java not found**
说明没找到可用的 JDK。先确认 `C:\Program Files\Microsoft\jdk-25.0.5.103-hotspot\bin\java.exe` 存在；不在此路径就在 PowerShell 里运行 `.\start.cmd`，能看到完整报错。

**Q：系统里 `java -version` 仍然崩溃**
这台机器 PATH 上的 `java.exe` 还是 Oracle 旧版 25.0.2 的快捷方式，指向已不存在的 D 盘。`start.cmd` 会自动改用 25.0.5.1，不影响游戏；想彻底修好，可以卸载旧的「Java(TM) SE Development Kit 25.0.2」或重装 JDK 后修 PATH。

**Q：控制台里的中文是乱码**
Windows 终端默认 GBK 编码导致显示乱码，不影响浏览器和接口。想看清楚可以执行 `chcp 65001` 切到 UTF-8 再启动。

**Q：手机浏览器「添加到主屏幕」**
`manifest.json` 已经配好。http 访问时部分浏览器不弹安装提示，可以在 Chrome 菜单里选「添加到主屏幕」；要完整 PWA 安装体验需要 HTTPS。

**Q：可以公网访问吗**
不建议。项目默认监听 `0.0.0.0:8080`，只应在本机/家庭局域网使用；不要做端口映射到公网。

---

## 七、说明与边界

- 游戏运行时不下音乐、不接任何在线音乐或流媒体接口、不做音频识别、不处理 DRM 加密音频；`download_songs.py` / `fetch_lyrics.py` 只在你自己运行时联网
- 题库音频请自行准备，注意版权
- 不引入数据库、没有用户系统；最高分是全屋共用的一份 JSON
- 所有前端资源用相对路径，不写死 `localhost`
