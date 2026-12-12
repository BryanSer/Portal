# 同梦桌游室 · 门户与游戏架构评估

> 本文记录合并前的实验和当时的建议。当前源码、构建命令与域名配置见[仓库首页](../README.md)。

2026-12-12 · Nana `e5103cb` · 同房异梦（页面名「同梦」）`cb0ed6c`

**建议根域做静态门户，两个游戏各自发布，共享 Skiko 和一份中文并集字体。** 如果继续一起维护这两款游戏，值得做 monorepo。先把资源共享和域名迁移各自验证，再调整 Git 仓库。三件事可以独立上线、独立回滚。

[打开本地门户原型](../apps/portal/index.html) · [查看测速记录](benchmarks.csv) · [生成并集字体的脚本](../tools/build_union_font.py)

原型沿用游戏的暖色纸张风格，名字暂用「同梦桌游室」。本地预览跳往两个项目 README 公布的地址。代码在 `samedream.app` 上运行时会启用候选新地址 `dream.samedream.app` 和旧链接兼容逻辑。**需要先完成子域绑定及数据迁移准备，再把首页接到根域。** 本次未部署、未修改 DNS，也未改动两个游戏仓库。

## 1. 为什么值得共享

两个项目都是 Kotlin 2.1.20、Ktor 3.1.2，采用四个 Gradle 模块。游戏规则由本游戏的 Wasm 客户端、JVM 服务端和 Cloudflare Worker 使用。Worker 通过 Kotlin/JS 调用规则引擎。当前 Nana 的 Compose 是 1.9.3，同梦是 1.8.0。

我将同梦已提交的源码导出到临时目录，仅把 Compose 调到 1.9.3，离线执行 `:composeApp:wasmJsBrowserDistribution`。生产构建成功，Skiko 由 0.9.4 换成与 Nana 一致的 0.9.22-2 产物。两个渲染器的 SHA-256 都是 `09ee5d3dcae24a6c90a811999dcc1287e8a669e2deed14e23c7ebd2068e8f73d`，原始大小 8,405,319 字节。**这份文件可以真正共用。** 两份应用 Wasm 仍然不同，需要分别下载。

| 本地生产文件，未压缩 | Nana 现版 | 同梦现版 | 同梦对齐后 |
|---|---:|---:|---:|
| Skiko 渲染器 | 8.02 MiB | 8.01 MiB | 8.02 MiB |
| 应用 Wasm | 4.12 MiB | 4.32 MiB | 4.71 MiB |
| JS 入口 | 0.57 MiB | 0.54 MiB | 0.57 MiB |
| 现有中文字体 | 0.61 MiB | 0.52 MiB | 0.52 MiB |

### 从 Nana 进入同梦，浏览器实际下载了什么

在本机用独立 HTTPS 子域模拟两个游戏和公共资源站，跑真实客户端，用本地响应代替后端请求。每组从空缓存开始，先访问 Nana 大厅，再进入同梦大厅。下表只计第二次导航。Chrome 158，模拟下行 10 Mbps、延迟 40 ms，Brotli 质量 5。每组跑三次，时间为从开始导航到 JS、两份 Wasm、字体中最后一项响应结束的中位数。

| 对照组 | 同梦新增传输量 | 资源到齐 | 命中浏览器缓存 |
|---|---:|---:|---|
| 现有发布目录 `baseline` | 4.29 MiB | 3.81 秒 | 无 |
| 仅对齐版本，各自域名加载 `aligned` | 4.35 MiB | 3.79 秒 | 无 |
| 同一 URL 加载 Skiko `shared` | 1.50 MiB | 1.36 秒 | 渲染器 |
| **再加中文并集字体** `sharedfont` | **1.17 MiB** | **1.09 秒** | **渲染器、字体** |

- 选择最后一行。切换时四项资源少传 **72.8%**。两个游戏都打开一次，合计从 8.61 MiB 减至 5.44 MiB，约省 36.8%。反向从同梦进入 Nana 另测一次，新增 1.07 MiB，两个共享文件同样命中。
- 对只玩同梦的首次访客，这四项反而从 4.29 MiB 增到约 4.37 MiB。收益主要来自玩第二款，以及游戏升级后继续沿用同一份渲染器。门户只加载 HTML 和两幅原创 SVG，合计约 18.5 KiB 原始大小，不自动下载游戏或字体。
- 上述数据来自本地实验，未测线上 CDN、联机与完整可操作时间。浏览器还需初始化 Wasm 和 Compose。实验中的共享 URL 由本地服务器改写，生产应在打包时生成。Chrome 已实测，移动 Safari 和微信内置浏览器要分别回归。浏览器还会按站点划分缓存，[Chrome 的缓存分区说明](https://developer.chrome.com/blog/http-cache-partitioning/)解释了为何同一 HTTPS 站点下的子域可以复用相同 URL。

### 资源如何发布

1. 由同一份版本清单锁定工具链。试构建提示 Kotlin/Wasm 编译器 2.1.20 和标准库 2.1.21 不一致，正式升级前要统一解析后的版本，并检查同梦的拖拽、文字布局和关卡工坊。
2. 公共资源站只托管公开静态文件，例如 `https://assets.samedream.app/skiko/<sha256>.wasm` 和 `/fonts/zh-<sha256>.ttf`。先上传资源，再发布引用它的游戏，保留旧版本供回滚。两款游戏无需同一天升级。
3. 构建时从同一清单生成 HTML preload、Webpack 里的 Skiko URL 及 Compose 字体路径。保持应用 Wasm 和游戏图片在各自站内。仅修改 preload 会造成实际加载器继续取旧 URL。Nana 已有 [resourcePathMapping](https://github.com/BryanSer/Portal/blob/e5103cbdfed1dfea3df2c100901a7dfce5106cda/composeApp/src/wasmJsMain/kotlin/app/samedream/nana/web/Main.kt)，可作为字体映射的起点。
4. 对公开哈希文件启用一年 `immutable`、匿名跨域读取和正确的 [Wasm MIME 类型](https://developer.mozilla.org/en-US/docs/WebAssembly/Reference/JavaScript_interface/instantiateStreaming_static)。预加载与实际请求的 URL、CORS 模式、凭据设置需一致，参见 [MDN preload](https://developer.mozilla.org/en-US/docs/Web/HTML/Reference/Attributes/rel/preload)。HTML 每次重新验证。检查实际响应头，[Cloudflare 静态资源头规则](https://developers.cloudflare.com/workers/static-assets/headers/)只作用于静态响应。
5. 中文字体采用两个游戏现用字符集的并集。两个字库分别含 1,220、1,996 个码位，交集 1,120，并集 **2,096**。用 Noto Sans SC、字重 500 生成后为 571,936 字节，已核对原有码位全部保留。字重沿用同梦，Nana 的显示会有变化。新增文案先刷新各自字符集，再更新并集。昵称、用户自制文本仍可能用到集合外的字，需要单独检查回退显示。

在当前桌面目录结构下，可用本机的 Fontconfig 和 HarfBuzz 复现字体实验。脚本只写指定输出目录，不覆盖游戏原文件。

```sh
python3 tools/build_union_font.py /tmp/NotoSansSC-VF.ttf --out ./out/fonts/zh.ttf
```

## 2. 门户和域名如何切换

| 方案 | 主要好处 | 代价与适用场景 |
|---|---|---|
| **根域门户，游戏分子域** | Nana 不动。同梦现有 API、WS、Agent 根路径继续工作。支持各自部署与回滚 | 需要迁移同梦浏览器数据和兼容旧链接。建议作为长期布局 |
| 门户先放 `play.samedream.app` | 两个游戏、旧链接和浏览器数据原地保留，照样可以共享资源 | 需要多记一个入口。适合迁移功能未就绪时先开放门户 |
| 根域下 `/dream/` 与 `/nana/` | 同梦本地数据留在原域，公共文件可以同源加载 | Nana 原有存储仍需处理。两边都要改 API、WS、Agent、分享链接、资源路径和路由回退，收益有限 |
| 单一 Compose 应用内切换 | 有机会保留已启动的渲染器 | 首次进入就可能加载两套逻辑。发布、回滚、异常和内存相互影响，目前不建议 |

**目标地址**

| 地址 | 职责 |
|---|---|
| `samedream.app` | 轻量门户、旧链接兼容 |
| `dream.samedream.app` | 同梦，沿用 `samedream-web` Worker 和原有房间、关卡目录 |
| `nana.samedream.app` | Nana，保留 `nana-web` 和现有房间 |
| `assets.samedream.app` | 仅托管可长期缓存的公共静态资源 |

同梦[配置](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/deploy/cloudflare-web/cloudflare.config.ts)支持逗号分隔多个域名。本机配置为 `samedream-web` 绑定 `samedream.app`，Nana 的[配置](https://github.com/BryanSer/Portal/blob/e5103cbdfed1dfea3df2c100901a7dfce5106cda/deploy/cloudflare-web/cloudflare.config.ts)固定使用 `nana.samedream.app`。按当前 Workers 架构，使用 [Cloudflare Custom Domains](https://developers.cloudflare.com/workers/configuration/routing/custom-domains/) 可自动配置 DNS 和证书，通常无需另找 IP 或手填 A 记录。切换前核对线上现有绑定和同名记录。

### 建议的迁移顺序

1. **先加新域。** 给原同梦 Worker 增加 `dream.samedream.app`，暂留旧域。保持原 Worker、`ROOMS`、`CATALOG`、Durable Object 类和命名空间。用新旧地址交叉加入同一测试房，核对社区关卡与统计。切换域名无需重建数据。如以后更换 Worker 再按 [Durable Object 迁移说明](https://developers.cloudflare.com/durable-objects/reference/durable-objects-migrations/)单独处理。
2. **保留旧站数据入口。** 同梦[工坊存储](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/composeApp/src/commonMain/kotlin/app/samedream/ui/studio/LevelStudioState.kt)有草稿、自制关卡和社区编辑权限，另有[教程标记](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/composeApp/src/commonMain/kotlin/app/samedream/ui/session/GameSessionController.kt)。[localStorage 按 origin 隔离](https://developer.mozilla.org/en-US/docs/Web/API/Window/localStorage)，新域无法直接读取。根域保留迁移页，让旧用户在原设备上确认迁移，校验接收成功后再提示完成。已有新草稿时保留两份供选择，原数据不删。用旧关卡可继续编辑作为验收条件。门户原型没有实现这套数据迁移。
3. **再切门户。** 根域的 `/#/join/…`、`/#/level/…`、`/#/import?d=…` 对应[同梦入口代码](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/composeApp/src/wasmJsMain/kotlin/app/samedream/web/Main.kt)。[片段不会发给服务器](https://developer.mozilla.org/en-US/docs/Web/URI/Reference/Fragment)，需由门户脚本保留完整片段并转到固定的同梦域名。普通根路径才显示选游戏页。原型已在模拟域名中验证这三类跳转。
4. **给旧客户端留兼容期。** 让旧 `/agent`、`/agent/*`、`/api/*`、`/ws/*` 继续由原同梦 Worker 处理。可先在原 Custom Domain 前增加门户 Worker Route，只接管门户和迁移页，其余透传。避免 SPA 回退把接口或 WebSocket 请求变成网页。同步更新 README、[Agent CLI 默认域名](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/skills/samedream-player/scripts/samedream_agent.py)和分享入口。按旧请求量决定兼容期，长期保留人类邀请转发。
5. **分开回滚。** 根域路由异常就撤掉门户 Route，让原同梦首页恢复。共享资源异常就将受影响的游戏回滚到此前独立打包版本。保留新子域和旧静态文件，避免已经发出的新邀请失效。

## 3. 是否需要 monorepo

**建议做轻量 monorepo，继续独立构建和发布。** 单纯为跳转或缓存，无需先迁仓。如果两个项目必须保留独立的开源发布与维护节奏，也可以共用一份有版本的构建工具和资源清单，保留两个仓库。当前两款游戏已出现同类修改分开维护的成本。

- [Nana 发布脚本](https://github.com/BryanSer/Portal/blob/e5103cbdfed1dfea3df2c100901a7dfce5106cda/deploy/cloudflare-web/build-and-sync.sh)和[同梦发布脚本](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/build-and-sync.sh)都生成缓存头、preload 和进度预算。Nana 还给字体加版本。同梦 README 建议的 [Gradle 同步任务](https://github.com/BryanSer/Portal/blob/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff/build.gradle.kts)只复制产物，可能跳过优化。优先统一生产构建入口。
- 两边都有剪贴板、链接生成、本地存储、网络连接及 20 秒心跳。可共享连接生命周期、错误处理和浏览器工具。Nana 的单机 AI、同梦的关卡求解与工坊、对局协议、房间存储均由各游戏维护。现有两个 `shared-core` 各自在本游戏的多端之间共享。
- 两款游戏的统计口径和存储位置不同。Nana 的统计在房间对象中，同梦在关卡目录中。以后门户要汇总时先统一字段含义，门户浏览不计入游戏访问量。

建议目录如下，第一步让两个现有 Gradle 工程原样放入同一个 Git 仓库，保留各自构建根和历史。公共工具稳定之后，再评估统一 Gradle 多项目构建。

```text
apps/portal/           静态门户与旧链接兼容
games/nana/            composeApp、shared-core、shared-protocol、server、deploy
games/dream/           同样的四个模块和独立部署配置
platform/              浏览器工具、连接管理、少量 Worker 公共逻辑
tooling/               版本约束、公共资源清单、字体、缓存与发布检查
```

迁仓时保持两个 Worker 引用的 `nana-shared-core.mjs`、`samedream-shared-core.mjs` 名称和 Compose 资源路径稳定。保留原公开仓库的 Agent Skill 安装入口或安排过渡。门户改动只发布门户，游戏改动只测试和发布对应游戏。公共库改动同时测试两款游戏，各自选择发布版本。

**推荐落地顺序**为独立验证公共资源 → 新域并行和数据迁移 → 根域门户 → 迁仓和共享模块。每一步都可单独验收。首轮以跨游戏时渲染器和字体不重复传输、老房间可加入、旧关卡可继续编辑作为验收条件。
