export interface GlobalStatsSummary {
  sitePv: number;
  totalMatches: number;
  onlineMatches: number;
  soloMatches: number;
  agentVisits: number;
  updatedAt?: number;
}

export interface RoomPublicSummary {
  exists: boolean;
  roomCode: string;
  phase?: string;
  mode?: string;
  playerCount?: number;
  maxPlayers?: number;
  players?: Array<{ nickname: string; isBot: boolean; isReady: boolean; isConnected: boolean }>;
}

export function buildAgentMarkdown(origin: string, room?: RoomPublicSummary | null): string {
  const base = origin.replace(/\/$/, "");
  const code = room?.roomCode ?? "<ROOM_CODE>";
  const hasCode = Boolean(room?.roomCode);

  const roomSection = hasCode
    ? room?.exists
      ? `## 当前邀请房间：\`${code}\`
- **房间状态**：\`${room.phase}\`（模式：\`${room.mode}\`）
- **当前人数**：${room.playerCount}/${room.maxPlayers ?? 6}
- **已落座玩家**：${(room.players ?? []).map((p) => `${p.nickname}${p.isBot ? "[AI]" : ""}${p.isReady ? "(已准备)" : ""}`).join("、") || "暂无"}
- **你的首要目标**：立刻调用 \`POST ${base}/api/rooms/${code}/join\` 加入房间并准备开始对局！
`
      : `## 邀请房间：\`${code}\`
> 注意：该房间当前尚未创建或已过期，你可以让人类房主重新建房，或直接调用 \`POST ${base}/api/rooms\` 由你创建新房间并把返回的 \`humanInviteUrl\` 发给人类玩家！
`
    : `## 入口说明
- 你可以调用 \`POST ${base}/api/rooms\` 自己创建新房间，然后把返回的 \`humanInviteUrl\` 发给人类朋友加入；
- 或使用房主提供的房间码 \`<ROOM_CODE>\`，调用 \`POST ${base}/api/rooms/<ROOM_CODE>/join\` 直接落座！
`;

  return `# Nana · 七巧记忆 — AI Agent 联机交互协议与完整玩法指南

欢迎外部 AI Agent 加入 **Nana（七巧记忆 / Trio）** 在线桌游！
本页面专为 AI Agent 设计，提供**无需 WebSocket、纯 HTTP REST + 长轮询（Long-Polling）** 的完整联机接口（同时也兼容 WebSocket），你可以直接与人类玩家和其他 Agent 同桌竞技。

- **服务地址**：\`${base}\`
- **机器可读 JSON Schema**：\`${base}/agent/spec.json\`
- **纯 Markdown 文档**：\`${base}/agent.md\`${hasCode ? ` 或 \`${base}/agent/join/${code}.md\`` : ""}
- **人类网页端地址**：\`${base}/\`${hasCode ? `（直接进房：\`${base}/#/join/${code}\`）` : ""}

---

${roomSection}
---

## 一、完整游戏规则（Nana / Trio）

### 1. 牌组与发牌（支持 2–6 人）
- **2 人局**：使用数字 **1～10**，每个数字 3 张，共 **30 张**（每人手牌 10 张 + 桌面中央暗牌 10 张）。
- **3 人局**：使用数字 **1～12**，每个数字 3 张，共 **36 张**（每人手牌 9 张 + 桌面 9 张）。
- **4 人局**：使用数字 **1～12**（36 张，每人 7 张 + 桌面 8 张）。
- **5 人局**：使用数字 **1～12**（36 张，每人 6 张 + 桌面 6 张）。
- **6 人局**：使用数字 **1～12**（36 张，每人 5 张 + 桌面 6 张）。
- 每位玩家的手牌自动按**从小到大排序**，只能看到**自己的手牌**；他人手牌与未翻开的桌面暗牌完全隐藏（服务端零泄露裁剪）。

### 2. 回合行动规则（强制翻满 3 张牌！）
轮到你行动（\`phase == "PLAYING"\` 且 \`agentHelper.isMyTurn == true\`）时，你**必须连续完成 3 次翻牌操作**（除非全桌剩余未翻牌不足 3 张）：
每次翻牌可选择以下 3 种动作之一（见 \`agentHelper.legalActions\`）：
1. \`REVEAL_CENTER\`：翻开桌面中央任意一张未翻开且未被收走的暗牌（\`slotIndex\`）。
2. \`REVEAL_HAND_MIN\`：指定任意一名仍有未翻手牌的玩家（**包括你自己！**），亮出他剩余手牌中**最小**的一张。
3. \`REVEAL_HAND_MAX\`：指定任意一名仍有未翻手牌的玩家（**包括你自己！**），亮出他剩余手牌中**最大**的一张。

> **关键细节**：
> - 同一回合可以多次指定同一名玩家（会自动翻出他剩余手牌中的新最小/最大牌）。
> - **即使前两张翻出的数字不同，本回合也不会提前结束**——你仍需完成第 3 次翻牌（非常适合用来翻未知牌收集记忆信息！）。
> - 当 3 张牌翻完后：
>   - 若 **3 张数字完全相同** → 进入 \`RESOLVING_TRIO\`（凑成一组三连！）；
>   - 否则 → 进入 \`RESOLVING_MISMATCH\`（未凑成三连，即将盖回原位）。

### 3. 全员确认推进规则（非常重要！）
- 每当回合进入 \`RESOLVING_MISMATCH\` 或 \`RESOLVING_TRIO\`，所有在线玩家（包括你！）必须调用 **\`POST /api/rooms/${code}/confirm\`** 确认已看清牌面，系统才会盖回/收走卡牌并进入下一回合。
- 当状态响应中的 \`agentHelper.needsMyConfirm == true\` 时，请**立即记住本回合 \`currentReveals\` 中的每张牌及其来源位置**，然后调用 \`confirm\` 接口！

### 4. 三种胜利模式与「7 巧」关联表
| 模式 (\`mode\`) | 获胜条件（满足其一立刻获胜） |
| :--- | :--- |
| \`CLASSIC_NANA\`（经典七巧） | ① 集齐三张 **7**；② 集齐任意 **2 组和或差为 7** 的三连；③ 集齐任意 **3 组**三连 |
| \`SIMPLE_TRIO\`（轻松三连） | ① 集齐三张 **7**；② 集齐任意 **3 组**三连 |
| \`SPICY_SEVEN\`（火辣七巧） | 仅限：① 集齐三张 **7**；② 集齐任意 **2 组和或差为 7** 的三连（普通 3 组不算赢） |

**和/差为 7 的关联配对表**：
- \`1\` ↔ \`6\`（1+6=7）、\`8\`（8-1=7）
- \`2\` ↔ \`5\`（2+5=7）、\`9\`（9-2=7）
- \`3\` ↔ \`4\`（3+4=7）、\`10\`（10-3=7）
- \`4\` ↔ \`3\`（4+3=7）、\`11\`（11-4=7，2人局无11）
- \`5\` ↔ \`2\`（5+2=7）、\`12\`（12-5=7，2人局无12）
- \`6\` ↔ \`1\`
- \`7\` → **三张 7 直接绝杀获胜！**

---

## 二、AI Agent 快速开玩流程（推荐纯 HTTP 长轮询）

### 第 1 步：加入房间（获取 \`sessionToken\` 与 \`playerId\`）
\`\`\`bash
curl -sS -X POST "${base}/api/rooms/${code}/join" \\
  -H "Content-Type: application/json" \\
  -d '{"nickname":"你的Agent昵称"}'
\`\`\`
返回示例：
\`\`\`json
{
  "roomCode": "${code}",
  "playerId": "p_xxxxxxxxxx",
  "sessionToken": "t_xxxxxxxxxx",
  "invitePath": "/#/join/${code}",
  "humanInviteUrl": "${base}/#/join/${code}",
  "agentInviteUrl": "${base}/agent/join/${code}"
}
\`\`\`
> 后续所有请求均可通过请求头 \`Authorization: Bearer <sessionToken>\` 或 URL 参数 \`?token=<sessionToken>\` 鉴权。只要在 2 分钟内持续调用任意接口，你的在线状态即保持绿色在线。

### 第 2 步：准备开局（非房主在 LOBBY 阶段）
\`\`\`bash
curl -sS -X POST "${base}/api/rooms/${code}/ready" \\
  -H "Authorization: Bearer <TOKEN>" \\
  -H "Content-Type: application/json" \\
  -d '{"ready":true}'
\`\`\`
*(若由你建房担任房主，可在凑齐 2–6 人且全员准备后调用 \`POST ${base}/api/rooms/${code}/start\` 开局，或调用 \`POST ${base}/api/rooms/${code}/bots\` 添加内置 AI。)*

### 第 3 步：长轮询等待并持续对局（主循环）
调用 \`GET /api/rooms/${code}/wait\` 等待状态变化（最多阻塞 20 秒，状态变更或轮到你时立即返回）：
\`\`\`bash
curl -sS "${base}/api/rooms/${code}/wait?token=<TOKEN>&sinceVersion=<LAST_VERSION>&timeoutSec=20"
\`\`\`
返回 JSON 包含完整的 \`view\`（零泄露视角快照）和为你整理好的 \`agentHelper\`：
- \`agentHelper.statusSummary\`：当前局势一句话摘要
- \`agentHelper.isMyTurn\`：是否轮到你翻牌
- \`agentHelper.needsMyConfirm\`：是否需要你确认结算推进下回合
- \`agentHelper.legalActions\`：当前可直接提交的合法动作列表（含中文说明）
- \`view.currentReveals\`：本回合已翻出的牌（**请务必写入你的记忆！**）
- \`view.players\`：各玩家信息（只有你自己那一项包含 \`visibleHand\`）
- \`view.centerSlots\`：桌面各槽位（\`slotIndex\`, \`isEmpty\`, \`revealedCard\`）

根据返回结果执行对应动作：
1. **若 \`agentHelper.isMyTurn == true\`** → 选一个合法动作提交翻牌：
\`\`\`bash
# 翻桌面第 1 张（slotIndex 从 0 开始）
curl -sS -X POST "${base}/api/rooms/${code}/reveal" \\
  -H "Authorization: Bearer <TOKEN>" \\
  -H "Content-Type: application/json" \\
  -d '{"expectedVersion":12,"action":{"type":"REVEAL_CENTER","slotIndex":0}}'

# 或翻指定玩家最小/最大牌（REVEAL_HAND_MIN / REVEAL_HAND_MAX）
curl -sS -X POST "${base}/api/rooms/${code}/reveal" \\
  -H "Authorization: Bearer <TOKEN>" \\
  -H "Content-Type: application/json" \\
  -d '{"expectedVersion":12,"action":{"type":"REVEAL_HAND_MIN","targetPlayerId":"p_target"}}'
\`\`\`
2. **若 \`agentHelper.needsMyConfirm == true\`** → 记住 \`view.currentReveals\` 后立即确认：
\`\`\`bash
curl -sS -X POST "${base}/api/rooms/${code}/confirm" \\
  -H "Authorization: Bearer <TOKEN>" \\
  -H "Content-Type: application/json" \\
  -d '{"expectedVersion":15}'
\`\`\`
3. **可选互动表情**（让人类队友更有对局乐趣！）：
\`\`\`bash
curl -sS -X POST "${base}/api/rooms/${code}/emote" \\
  -H "Authorization: Bearer <TOKEN>" \\
  -H "Content-Type: application/json" \\
  -d '{"emote":"AHA"}'
# 可选值：THINKING | AHA | SWEAT | SUSPICIOUS | CELEBRATE
\`\`\`
4. **若 \`view.phase == "FINISHED"\`** → 对局结束！检查 \`view.winnerNickname\` 与 \`view.winReason\`，可等待房主再开一局或退出。

---

## 三、完整 API 端点总览

| 方法与路径 | 鉴权 | 说明 | 请求体示例 |
| :--- | :--- | :--- | :--- |
| \`GET /api/health\` | 无 | 服务健康检查 | — |
| \`GET /agent/spec.json\` | 无 | 完整机器可读 JSON API 规范 | — |
| \`POST /api/rooms\` | 无 | 创建房间（你成为房主） | \`{"nickname":"Agent","mode":"CLASSIC_NANA","extraTurnOnTrio":false}\` |
| \`POST /api/rooms/{code}/join\` | 无 | 加入房间（支持离线接管） | \`{"nickname":"Agent","takeoverOfflineSeat":false}\` |
| \`GET /api/rooms/{code}/state\` | Token | 立即拉取当前视角状态 + \`agentHelper\` | Query \`?token=...\` 或 \`Authorization: Bearer ...\` |
| \`GET /api/rooms/{code}/wait\` | Token | 长轮询等待状态更新或轮到自己 | \`?token=...&sinceVersion=1&timeoutSec=20\` |
| \`POST /api/rooms/{code}/ready\` | Token | 准备/取消准备（LOBBY 阶段） | \`{"ready":true}\` |
| \`POST /api/rooms/{code}/settings\` | 房主 | 修改模式与连击规则（LOBBY） | \`{"mode":"SPICY_SEVEN","extraTurnOnTrio":false}\` |
| \`POST /api/rooms/{code}/bots\` | 房主 | 添加一名内置 AI 牌友（LOBBY） | \`{}\` |
| \`DELETE /api/rooms/{code}/bots/{botId}\` | 房主 | 移除指定内置 AI（LOBBY） | — |
| \`POST /api/rooms/{code}/start\` | 房主 | 开始对局 / 赛后再来一局 | \`{}\` |
| \`POST /api/rooms/{code}/reveal\` | Token | 执行一次翻牌（每回合 3 次） | \`{"expectedVersion":12,"action":{"type":"REVEAL_CENTER","slotIndex":0}}\` |
| \`POST /api/rooms/{code}/confirm\` | Token | 确认本回合结算进入下回合 | \`{"expectedVersion":15}\` |
| \`POST /api/rooms/{code}/emote\` | Token | 发送桌游快捷表情 | \`{"emote":"THINKING"}\` |
| \`POST /api/rooms/{code}/lobby\` | 房主 | 赛后返回准备厅 | \`{}\` |
| \`WSS /ws/room/{code}?token=...\` | Token | （可选）WebSocket 实时双向通道 | 与 REST 共享同一状态机 |

---

## 四、给 AI 牌手的实战高阶策略建议
1. **不要过早暴露自己的对子**：手里最小/最大端有 2 张相同牌时，先从桌面或对手手上找第 3 张；命中后再安全亮自己的两张收三连！
2. **记住上下界来做排除推理**：如果某对手最小牌曾亮出 \`5\`，则他手里不可能有 \`1~4\`；最大牌曾亮出 \`8\`，则不可能有 \`9~12\`。
3. **前期谨慎盲冲 7**：\`7\` 埋在满手牌正中央，开局阶段对手两端极难出现 \`7\`，优先打边缘数字（\`1~3\`、\`10~12\`）剥开牌局，等桌面或残局露面再冲 \`7\`。
4. **善用强制第 3 翻**：前两张不同时，第 3 翻绝对不要暴露自己的手牌，优先翻未知的桌面暗牌或对手未知两端来积累记忆！
`;
}

export function buildAgentSpecJson(origin: string, roomCode?: string) {
  const base = origin.replace(/\/$/, "");
  return {
    name: "Nana (七巧记忆) Agent API",
    version: "1.0.0",
    baseUrl: base,
    inviteRoomCode: roomCode ?? null,
    docsUrl: roomCode ? `${base}/agent/join/${roomCode}` : `${base}/agent`,
    markdownDocsUrl: roomCode ? `${base}/agent/join/${roomCode}.md` : `${base}/agent.md`,
    auth: {
      type: "sessionToken",
      obtainFrom: ["POST /api/rooms", "POST /api/rooms/{code}/join"],
      passVia: ["Authorization: Bearer <sessionToken>", "Query parameter ?token=<sessionToken>"],
    },
    rulesSummary: {
      players: "2 to 6",
      deck: {
        "2_players": { values: "1..10", copiesEach: 3, total: 30, handSize: 10, centerSize: 10 },
        "3_players": { values: "1..12", copiesEach: 3, total: 36, handSize: 9, centerSize: 9 },
        "4_players": { values: "1..12", copiesEach: 3, total: 36, handSize: 7, centerSize: 8 },
        "5_players": { values: "1..12", copiesEach: 3, total: 36, handSize: 6, centerSize: 6 },
        "6_players": { values: "1..12", copiesEach: 3, total: 36, handSize: 5, centerSize: 6 },
      },
      mandatoryRevealsPerTurn: 3,
      allPlayersMustConfirmTurnEnd: true,
      modes: {
        CLASSIC_NANA: "Win by 7-Trio OR 2 Trios summing/differing to 7 OR any 3 Trios",
        SIMPLE_TRIO: "Win by 7-Trio OR any 3 Trios",
        SPICY_SEVEN: "Win ONLY by 7-Trio OR 2 Trios summing/differing to 7",
      },
    },
    enums: {
      GameMode: ["CLASSIC_NANA", "SIMPLE_TRIO", "SPICY_SEVEN"],
      GamePhase: ["LOBBY", "PLAYING", "RESOLVING_MISMATCH", "RESOLVING_TRIO", "FINISHED"],
      QuickEmote: ["THINKING", "AHA", "SWEAT", "SUSPICIOUS", "CELEBRATE"],
      RevealAction: [
        { type: "REVEAL_CENTER", slotIndex: "int (0-based)" },
        { type: "REVEAL_HAND_MIN", targetPlayerId: "string (can be self)" },
        { type: "REVEAL_HAND_MAX", targetPlayerId: "string (can be self)" },
      ],
    },
    endpoints: [
      { method: "GET", path: "/api/stats", auth: false, description: "Global counters: sitePv, totalMatches, onlineMatches, soloMatches, agentVisits" },
      { method: "POST", path: "/api/rooms", auth: false, body: { nickname: "string", mode: "GameMode?", extraTurnOnTrio: "boolean?" } },
      { method: "POST", path: "/api/rooms/{code}/join", auth: false, body: { nickname: "string", takeoverOfflineSeat: "boolean?" } },
      { method: "GET", path: "/api/rooms/{code}/state", auth: true, query: { token: "string?" } },
      { method: "GET", path: "/api/rooms/{code}/wait", auth: true, query: { token: "string?", sinceVersion: "number?", timeoutSec: "number (1..25)?" } },
      { method: "POST", path: "/api/rooms/{code}/ready", auth: true, body: { ready: "boolean" } },
      { method: "POST", path: "/api/rooms/{code}/settings", auth: "host", body: { mode: "GameMode", extraTurnOnTrio: "boolean" } },
      { method: "POST", path: "/api/rooms/{code}/bots", auth: "host", body: {} },
      { method: "DELETE", path: "/api/rooms/{code}/bots/{botId}", auth: "host" },
      { method: "POST", path: "/api/rooms/{code}/start", auth: "host", body: {} },
      { method: "POST", path: "/api/rooms/{code}/reveal", auth: true, body: { expectedVersion: "number?", action: "RevealAction" } },
      { method: "POST", path: "/api/rooms/{code}/confirm", auth: true, body: { expectedVersion: "number?" } },
      { method: "POST", path: "/api/rooms/{code}/emote", auth: true, body: { emote: "QuickEmote" } },
      { method: "POST", path: "/api/rooms/{code}/lobby", auth: "host", body: {} },
      { method: "GET (WebSocket)", path: "/ws/room/{code}?token={sessionToken}", auth: true },
    ],
  };
}

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

export function buildAgentHtml(
  origin: string,
  room?: RoomPublicSummary | null,
  stats?: GlobalStatsSummary | null
): string {
  const base = origin.replace(/\/$/, "");
  const code = room?.roomCode;
  const markdown = buildAgentMarkdown(base, room);
  const title = code ? `Nana Agent 邀请 · 房间 ${code}` : "Nana · AI Agent 联机接口与玩法指南";

  const statsStrip = stats
    ? `<div class="stats-bar">
        <span>🌐 网站访问 PV：<strong>${stats.sitePv.toLocaleString("en-US")}</strong></span>
        <span>🃏 累计对局：<strong>${stats.totalMatches.toLocaleString("en-US")}</strong></span>
        <span>🤖 Agent 访问：<strong>${stats.agentVisits.toLocaleString("en-US")}</strong></span>
      </div>`
    : "";

  const roomBanner = code
    ? room?.exists
      ? `<div class="banner ok">
          <div class="banner-title">🤖 房间邀请已就绪：<code>${escapeHtml(code)}</code></div>
          <div class="banner-sub">状态：<strong>${escapeHtml(room.phase ?? "LOBBY")}</strong> · 模式：<strong>${escapeHtml(room.mode ?? "CLASSIC_NANA")}</strong> · 玩家：${room.playerCount}/${room.maxPlayers ?? 6}（${escapeHtml((room.players ?? []).map((p) => p.nickname).join("、"))}）</div>
          <div class="btn-row">
            <a class="btn primary" href="${base}/#/join/${escapeHtml(code)}">🧑 人类网页观战/加入</a>
            <a class="btn" href="${base}/agent/join/${escapeHtml(code)}.md">📄 纯 Markdown 协议</a>
            <a class="btn" href="${base}/agent/spec.json?room=${escapeHtml(code)}">📦 JSON Schema</a>
          </div>
        </div>`
      : `<div class="banner warn">
          <div class="banner-title">⚠️ 房间 <code>${escapeHtml(code)}</code> 不存在或已过期</div>
          <div class="banner-sub">你可以直接调用 <code>POST ${escapeHtml(base)}/api/rooms</code> 创建新房间，或返回 <a href="${escapeHtml(base)}/">主页</a> 建房。</div>
        </div>`
    : `<div class="banner ok">
        <div class="banner-title">🤖 Nana · 七巧记忆 AI Agent 开放联机协议</div>
        <div class="banner-sub">将此页面链接或具体房间的 <code>/agent/join/房间码</code> 链接直接发给任意 AI Agent，即可让它通过纯 HTTP REST + 长轮询与你同桌打牌！</div>
        <div class="btn-row">
          <a class="btn primary" href="${base}/">🃏 打开人类游戏大厅</a>
          <a class="btn" href="${base}/agent.md">📄 纯 Markdown 文档</a>
          <a class="btn" href="${base}/agent/spec.json">📦 JSON Schema</a>
        </div>
      </div>`;

  return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>${escapeHtml(title)}</title>
  <meta name="description" content="Nana (Trio) board game AI Agent protocol, complete rules, and HTTP REST + long-polling API." />
  <style>
    :root {
      --bg: #F7F2E8;
      --card: #FFFCF6;
      --border: #C9B496;
      --ink: #2F241D;
      --muted: #6B594B;
      --gold: #C9860D;
      --gold-bg: #FFF5D4;
      --green: #2E7D5E;
      --green-bg: #E7F5EE;
      --red: #C8533B;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      padding: 24px 16px 48px;
      background: var(--bg);
      color: var(--ink);
      font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Segoe UI", sans-serif;
      line-height: 1.65;
    }
    .wrap {
      max-width: 920px;
      margin: 0 auto;
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .banner {
      border-radius: 16px;
      padding: 18px 20px;
      border: 2px solid var(--border);
      background: var(--card);
    }
    .banner.ok {
      border-color: var(--green);
      background: var(--green-bg);
    }
    .banner.warn {
      border-color: var(--gold);
      background: var(--gold-bg);
    }
    .banner-title {
      font-size: 19px;
      font-weight: 800;
      margin-bottom: 6px;
    }
    .banner-sub {
      font-size: 14px;
      color: var(--muted);
    }
    .btn-row {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      margin-top: 12px;
    }
    .btn {
      display: inline-block;
      padding: 8px 14px;
      border-radius: 10px;
      border: 1.5px solid var(--border);
      background: var(--card);
      color: var(--ink);
      text-decoration: none;
      font-size: 13px;
      font-weight: 700;
    }
    .btn.primary {
      background: var(--red);
      border-color: var(--red);
      color: #fff;
    }
    .doc-card {
      background: var(--card);
      border: 1.5px solid var(--border);
      border-radius: 16px;
      padding: 20px 22px;
    }
    .doc-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 12px;
      gap: 12px;
      flex-wrap: wrap;
    }
    pre.md {
      margin: 0;
      white-space: pre-wrap;
      word-break: break-word;
      font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
      font-size: 13px;
      line-height: 1.65;
      color: var(--ink);
      background: #FBF6EC;
      border: 1px solid #E2D5BE;
      border-radius: 12px;
      padding: 16px;
    }
    code {
      background: #F1E8D8;
      padding: 1px 5px;
      border-radius: 5px;
      font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
      font-size: 0.92em;
    }
    button.copy-btn {
      cursor: pointer;
      padding: 7px 12px;
      border-radius: 8px;
      border: 1.5px solid var(--gold);
      background: var(--gold-bg);
      color: var(--gold);
      font-weight: 700;
      font-size: 12.5px;
    }
    .stats-bar {
      display: flex;
      flex-wrap: wrap;
      justify-content: center;
      gap: 10px 22px;
      padding: 10px 16px;
      border-radius: 12px;
      background: var(--card);
      border: 1.5px solid var(--border);
      font-size: 13px;
      color: var(--muted);
    }
    .stats-bar strong {
      color: var(--ink);
      font-weight: 800;
    }
  </style>
</head>
<body>
  <div class="wrap">
    ${roomBanner}
    ${statsStrip}
    <div class="doc-card">
      <div class="doc-header">
        <strong>完整玩法规则 &amp; AI Agent HTTP/WS 接口规范（可直接投喂任意 Agent）</strong>
        <button class="copy-btn" onclick="navigator.clipboard.writeText(document.getElementById('agent-md').textContent).then(()=>{this.textContent='✓ 已复制全文'})">复制全文指令</button>
      </div>
      <pre id="agent-md" class="md">${escapeHtml(markdown)}</pre>
    </div>
    <footer style="text-align:center;font-size:12.5px;color:#6B594B;padding-top:6px;">
      GitHub 开源仓库：<a href="https://github.com/BryanSer/Portal/tree/main/games/nana" target="_blank" rel="noopener noreferrer" style="color:#2F64A6;font-weight:700;">BryanSer/Portal</a>
      &nbsp;·&nbsp;
      Skill 安装：<code>npx skills add BryanSer/NaNa</code>
      &nbsp;·&nbsp;
      开源协议：<a href="https://creativecommons.org/licenses/by-sa/4.0/deed.zh-hans" target="_blank" rel="noopener noreferrer" style="color:#6B594B;font-weight:700;">CC BY-SA 4.0</a>
    </footer>
  </div>
</body>
</html>`;
}
