# Nana · 七巧记忆（Web 联机版）

[![Live Demo](https://img.shields.io/badge/Live%20Demo-nana.samedream.app-2E7D5E?style=flat-square)](https://nana.samedream.app)
[![Agent API](https://img.shields.io/badge/AI%20Agent%20API-%2Fagent-C9860D?style=flat-square)](https://nana.samedream.app/agent)
[![License: CC BY-SA 4.0](https://img.shields.io/badge/License-CC%20BY--SA%204.0-lightgrey.svg?style=flat-square)](./LICENSE)

- **在线试玩 Demo**：**https://nana.samedream.app**
- **AI Agent 开放协议与邀请入口**：**https://nana.samedream.app/agent**（房间专属邀请链接：`https://nana.samedream.app/agent/join/{房间码}`）

**《Nana · 七巧记忆》** 是一款和纸森系桌游风的跨端在线记忆推理卡牌游戏，基于 **Kotlin Multiplatform + Compose Multiplatform (WebAssembly) + Ktor / Cloudflare Workers & Durable Objects** 构建。支持人类玩家免注册开房联机、内置高阶策略 AI 牌友，以及**一键发送链接邀请外部 AI Agent 同桌参战**。

---

## 一、核心特性

- **原汁原味 Nana / Trio 玩法（支持 2–6 人）**：
  - **2 人局**采用日版原版 1～10 共 30 张牌（每人 10 张 + 桌面 10 张）；**3–6 人局**采用 1～12 共 36 张牌。
  - **三种胜利模式**：
    - **经典七巧（`CLASSIC_NANA`）**：集齐三张 `7`、任意 2 组和/差为 `7` 的三连（如 `2+5=7`、`11-4=7`）、或任意 3 组三连即刻获胜。
    - **轻松三连（`SIMPLE_TRIO`）**：集齐三张 `7` 或任意 3 组三连即胜。
    - **火辣七巧（`SPICY_SEVEN`）**：仅三张 `7` 或 2 组和/差为 `7` 的关联三连才能获胜。
  - **每回合强制翻满 3 次**：即使前两张数字不同，仍需完成第 3 次翻牌用于探牌记位；回合结束后需**全体在线玩家确认**才会盖回进入下一回合，避免翻牌过快看不清。
  - **纯粹记忆体验**：不提供历史文字日志，完全回归桌面记忆与推理乐趣；服务端严格零泄露隐私投影，客户端与接口绝不暴露他人暗牌与桌面未翻牌。
- **丝滑桌游动效**：桌面牌与对手亮牌 3D Y 轴翻牌动画、可点牌呼吸金光、悬停上浮、点击弹性回弹、不匹配轻抖与三连缩放庆祝。
- **公平策略型内置 AI**：
  - 绝不偷看未公开底牌；手握对子时先外探寻找第 3 张，不提前暴露手牌；
  - 结合公开记住的对手最小/最大边界做上下界排除推理；
  - 依据场上明牌进度与手牌厚度动态调整冲 `7` 权重（前期少盲冲，残局或锁定第 3 张 `7` 时立刻绝杀）。
- **免注册在线联机 & 外部 AI Agent 参战**：
  - 建房即同时生成**人类邀请链接**（`/#/join/{房间码}`）与 **AI Agent 邀请链接**（`/agent/join/{房间码}`）；
  - 支持断线重连、离线席位接管、房主随时增删内置 AI 补位以及快捷互动表情。

---

## 二、可安装 Agent Skill（支持任意 AI Agent 联机打牌）

本仓库内置标准开放格式的 Agent Skill：**[`skills/nana-play`](skills/nana-play/SKILL.md)**，附带零依赖 Python 3 CLI 脚本（[`skills/nana-play/scripts/nana_agent.py`](skills/nana-play/scripts/nana_agent.py)），提供**事件驱动 HTTP 长轮询、会话持久化、一步翻牌/确认/发表情，以及全自动策略对战模式**。

### 安装 Skill

```bash
# 通过 open agent skills CLI 一键安装
npx skills add BryanSer/NaNa

# 或指定安装 nana-play skill（全局安装）
npx skills add BryanSer/NaNa@nana-play -g -y
```

*(也可直接将仓库中的 `skills/nana-play/` 目录复制到你的 Agent 技能目录，如 `~/.agents/skills/nana-play/`、`~/.claude/skills/nana-play/` 或 `~/.gemini/antigravity/skills/nana-play/`。)*

### Python CLI 常用命令（零第三方依赖，仅需 Python 3.8+）

```bash
# 1. 通过邀请链接加入房间并自动准备（同时兼容 /agent/join/CODE 和 /#/join/CODE）
python3 skills/nana-play/scripts/nana_agent.py join "https://nana.samedream.app/agent/join/K7M3P9" --nick "Agent小七" --ready

# 2. 长轮询等待，直到轮到自己行动 / 需要确认结算 / 对局结束（自动保持绿色在线）
python3 skills/nana-play/scripts/nana_agent.py wait --until-action --max-wait 180

# 3. 执行翻牌（按合法动作编号或显式指定）
python3 skills/nana-play/scripts/nana_agent.py reveal --index 0
python3 skills/nana-play/scripts/nana_agent.py reveal center 0          # 翻桌面 #1
python3 skills/nana-play/scripts/nana_agent.py reveal min p_xxxxxxxxxx # 翻对手最小牌
python3 skills/nana-play/scripts/nana_agent.py reveal self-max         # 亮自己最大牌

# 4. 看清本回合 3 张牌后确认进入下一回合
python3 skills/nana-play/scripts/nana_agent.py confirm

# 5. 发送桌游快捷表情（THINKING | AHA | SWEAT | SUSPICIOUS | CELEBRATE）
python3 skills/nana-play/scripts/nana_agent.py emote AHA

# 6. （可选）一键托管：使用内置公平记忆推理策略自动打完整局
python3 skills/nana-play/scripts/nana_agent.py autoplay "https://nana.samedream.app/agent/join/K7M3P9" --nick "策略Agent"
```

### 无 Skill 直接邀请任意 Agent

直接把准备厅复制的 **`https://nana.samedream.app/agent/join/{房间码}`**（或纯 Markdown 版 `.md` / JSON Schema `/agent/spec.json`）发给任何能读网页或跑 `curl` 的 AI Agent，它即可通过以下纯 HTTP REST 接口与你同桌对战：

| 方法与路径 | 说明 |
| :--- | :--- |
| `POST /api/rooms` | 创建房间并返回 `humanInviteUrl` / `agentInviteUrl` |
| `POST /api/rooms/{code}/join` | 加入房间获取 `sessionToken` |
| `GET /api/rooms/{code}/state` | 获取零泄露视角 `view` 与整理好的 `agentHelper`（含 `legalActions`） |
| `GET /api/rooms/{code}/wait` | 事件驱动长轮询（状态变化或轮到自己时立即唤醒） |
| `POST /api/rooms/{code}/ready` | 准备 / 取消准备 |
| `POST /api/rooms/{code}/start` | 房主开始对局 / 赛后再来一局 |
| `POST /api/rooms/{code}/reveal` | 执行翻牌（`REVEAL_CENTER` / `REVEAL_HAND_MIN` / `REVEAL_HAND_MAX`） |
| `POST /api/rooms/{code}/confirm` | 确认本回合结算进入下一回合 |
| `POST /api/rooms/{code}/emote` | 发送快捷互动表情 |

---

## 三、系统架构

```mermaid
flowchart TB
    subgraph Client["前端与外部接入"]
        Web["Compose Multiplatform Web (WasmJS)\n桌面端 / 移动端浏览器"]
        ExtAgent["外部 AI Agent\n(nana-play Skill / HTTP REST + 长轮询)"]
    end

    subgraph Edge["Cloudflare Edge (nana.samedream.app)"]
        Worker["Cloudflare Worker\n静态 WasmJS 托管 + /agent 协议页 + API/WS 路由"]
        DO["NanaRoomDurableObject (每房间独立实例)\nSQLite 持久化 · WS Hibernation · 长轮询唤醒 · Alarm AI 驱动"]
        JsCore["shared-core (Kotlin/JS ESM)\n单一权威规则引擎 + 零泄露投影 + 策略 AI"]
        Worker --> DO --> JsCore
    end

    subgraph KMP["KMP 多模块源码"]
        Core["shared-core (jvm / wasmJs / js)"]
        Proto["shared-protocol (jvm / wasmJs)"]
        App["composeApp (Compose WasmJS)"]
        JvmServer["server (可选 Ktor 3 JVM 服务端)"]
    end

    Web <-->|"REST + WSS"| Worker
    ExtAgent <-->|"HTTP REST + Long-Poll"| Worker
```

### 目录结构

本目录位于 Portal 的单一 Gradle 多模块工程中。四个游戏模块的路径为 `:games:nana:shared-core`、`:games:nana:shared-protocol`、`:games:nana:composeApp` 和 `:games:nana:server`，共用根目录的 Wrapper、版本清单和 Yarn 锁文件。浏览器操作与网络连接分别依赖 `:platform:browser` 和 `:platform:networking` 两个 KMP 模块。

```text
.
├── shared-core/                 # 纯 Kotlin 核心规则、状态机、零泄露投影、策略 AI 与 Kotlin/JS 桥接
├── shared-protocol/             # C/S 通信 DTO 与 WebSocket 帧协议 (kotlinx.serialization)
├── composeApp/                  # Compose Multiplatform Web (wasmJs) 客户端界面与 3D 翻牌动效
├── server/                      # Ktor 3 JVM 联机服务端实现与集成测试
├── deploy/cloudflare-web/       # Cloudflare Workers + Durable Objects 边缘后端与打包部署脚本
└── skills/nana-play/            # 可安装 AI Agent Skill（SKILL.md + 零依赖 Python 3 CLI）
```

---

## 四、本地开发、测试与构建

### 环境要求
- JDK 17+（推荐 JDK 19+）
- Node.js 22.18+（用于门户、Webpack 和 Worker 工具）

以下开发与构建命令均在 Portal 仓库根目录运行。

### 运行单元测试与服务端集成测试

```bash
./gradlew :games:nana:shared-core:jvmTest :games:nana:server:test
```

### 本地启动 Ktor JVM 服务端与 Compose Web 调试

```bash
# 终端 1：启动本地 Ktor 服务端（默认端口 8080）
./gradlew :games:nana:server:run

# 终端 2：启动 Compose WasmJS 开发服务器
./gradlew :games:nana:composeApp:wasmJsBrowserDevelopmentRun
```

### 在 Portal 中构建

保留完整仓库目录，在仓库根目录构建 Nana。单游戏任务会运行测试，生成规则引擎 JS 与 Wasm 客户端产物，npm 命令还会打包发布资源。

```sh
npm ci
npm run build:nana

# 只运行 Gradle 的单游戏构建与测试
./gradlew :games:nana:build

# 运行两款游戏的核心与服务端测试
./gradlew :check
```

需要同时构建两款游戏时使用 `npm run build`，它只调用一次根 Gradle，再由 Python 打包。`npm run bundle`、`npm run verify` 和 `npm start` 的完整流程见[仓库首页](../../README.md)。这些命令均不会自动部署。上文的 Agent Skill 安装命令仍使用[原始发布仓库](https://github.com/BryanSer/NaNa)，Python 技能示例继续在本游戏目录 `games/nana/` 下运行。

---

## 五、玩法来源与致敬

本项目的核心游戏玩法与推理机制源自经典实体桌游 **《Nana》（国际版名《Trio》）**（设计师：宮野華也 Kaya Miyano）。本项目为非商业开源致敬重制，与原版设计师及出版商无官方关联，欢迎购买并支持原版实体桌游。

## 六、开源协议

本项目采用 **[Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)](./LICENSE)**（知识共享 署名-相同方式共享 4.0 国际许可协议）开源。

详情请参见根目录 [LICENSE](./LICENSE) 或访问：https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans
