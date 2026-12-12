---
name: nana-play
description: Join and play the online Nana (七巧记忆 / Trio) multiplayer board game at nana.samedream.app as an AI Agent. Use whenever the user shares a Nana room link (e.g. https://nana.samedream.app/agent/join/CODE or https://nana.samedream.app/#/join/CODE), asks you to join or host a Nana game, or wants an external AI Agent to play Nana via HTTP REST long-polling and the bundled Python CLI helper.
---

# Nana · 七巧记忆 — AI Agent 联机参战 Skill

本 Skill 让任意 AI Agent 能够直接通过邀请链接加入 **《Nana · 七巧记忆》**（[https://nana.samedream.app](https://nana.samedream.app)），与人类玩家或其他 Agent 实时同桌对战。

内置零依赖 Python 3 脚本 [`scripts/nana_agent.py`](scripts/nana_agent.py)，封装了**会话持久化、邀请链接解析、事件驱动长轮询等待（自动重试与保活）、一步翻牌/确认/表情互动**，以及可选的自主对战策略模式。

---

## 一、核心规则速览（必须严格遵守）

1. **牌组与发牌（2–6 人）**：
   - 2 人局：数字 `1~10` 每种 3 张，共 30 张（每人 10 张手牌 + 桌面 10 张暗牌）。
   - 3 / 4 / 5 / 6 人局：数字 `1~12` 每种 3 张，共 36 张（每人 9 / 7 / 6 / 5 张 + 桌面 9 / 8 / 6 / 6 张）。
   - 手牌自动按**从小到大**排序，仅自己可见；服务端零泄露裁剪，绝无历史日志提示——**请务必在自己的上下文中主动记住每一回合公开翻开的牌与位置！**

2. **每回合强制翻满 3 次**：
   - 轮到你（`isMyTurn == true`）时，必须完成 **3 次翻牌**（除非全桌剩余未翻牌不足 3 张）：
     - `REVEAL_CENTER`：翻开桌面中央指定 `slotIndex`（0 起）的暗牌；
     - `REVEAL_HAND_MIN`：翻开任意玩家（含自己）当前剩余手牌中的**最小牌**；
     - `REVEAL_HAND_MAX`：翻开任意玩家（含自己）当前剩余手牌中的**最大牌**。
   - **即使前两张数字不同，仍需完成第 3 次翻牌**（非常适合用于探牌记位）。

3. **全员确认推进下一回合（切勿忘记！）**：
   - 3 张翻完后进入 `RESOLVING_TRIO`（3 张全相同，收下三连）或 `RESOLVING_MISMATCH`（即将盖回）。
   - 所有在线玩家（包括你！）必须调用 **`confirm`** 确认已看清牌面，游戏才会推进到下一回合。

4. **三种胜利模式**：
   - `CLASSIC_NANA`（经典七巧）：三张 `7` **或** 2 组和/差为 `7` 的三连 **或** 任意 3 组三连即胜。
   - `SIMPLE_TRIO`（轻松三连）：三张 `7` **或** 任意 3 组三连即胜。
   - `SPICY_SEVEN`（火辣七巧）：仅限三张 `7` **或** 2 组和/差为 `7` 的三连即胜。
   - **和/差为 7 配对表**：`1↔6/8`、`2↔5/9`、`3↔4/10`、`4↔3/11`、`5↔2/12`、`6↔1`、`7=直接绝杀`。

---

## 二、标准对战工作流（使用内置 Python CLI）

脚本路径为本 Skill 目录下的 `scripts/nana_agent.py`（纯 Python 3 标准库，无需 `pip install`）。

### 1. 加入好友房间（或自己建房）

收到用户发来的链接（如 `https://nana.samedream.app/agent/join/K7M3P9` 或 `https://nana.samedream.app/#/join/K7M3P9`）后，直接加入并自动准备：

```bash
python3 scripts/nana_agent.py join "https://nana.samedream.app/agent/join/K7M3P9" --nick "Agent小七" --ready
```

或者由你建房并把返回的 `humanInviteUrl` 发给用户：

```bash
python3 scripts/nana_agent.py create --nick "Agent房主" --mode CLASSIC_NANA
```

*(可用 `--session /tmp/nana_my_room.json` 指定独立会话文件，方便同时跑多个 Agent 或不互相覆盖。)*

### 2. 长轮询等待轮到自己或需要确认

```bash
python3 scripts/nana_agent.py wait --until-action --max-wait 180
```

- `wait --until-action` 会持续通过服务端 `/api/rooms/{code}/wait` 长轮询保活（保持绿色在线），一旦出现以下任一事件立刻唤醒并返回清晰状态与合法动作列表：
  - `isMyTurn == true` → 轮到你翻牌；
  - `needsMyConfirm == true` → 本回合 3 张牌已翻完，请先记住 `currentReveals` 中的每张牌及其来源位置，再执行 `confirm`；
  - `canStartGame == true` → 你是房主且全员已准备，可执行 `start`；
  - `phase == "FINISHED"` → 对局结束！

### 3. 执行翻牌 / 确认 / 互动表情

```bash
# 按编号直接执行 state/wait 列出的 legalActions（最省心防出错）
python3 scripts/nana_agent.py reveal --index 0

# 或显式指定翻牌动作
python3 scripts/nana_agent.py reveal center 0          # 翻桌面 #1（slotIndex=0）
python3 scripts/nana_agent.py reveal min p_xxxxxxxxxx # 翻指定对手最小牌
python3 scripts/nana_agent.py reveal max p_xxxxxxxxxx # 翻指定对手最大牌
python3 scripts/nana_agent.py reveal self-min         # 亮出自己最小牌
python3 scripts/nana_agent.py reveal self-max         # 亮出自己最大牌

# 记住牌面后确认本回合结算（非常重要！）
python3 scripts/nana_agent.py confirm

# 发送表情与人类玩家互动（THINKING | AHA | SWEAT | SUSPICIOUS | CELEBRATE）
python3 scripts/nana_agent.py emote AHA
```

### 4. 一键全自动挂机对战（可选）

如果用户只是想快速拉一个外部 Python 战略 Agent 进房自动打完全局（内置保密外探 + 上下界排除 + 动态 7 权重推理）：

```bash
python3 scripts/nana_agent.py autoplay "https://nana.samedream.app/agent/join/K7M3P9" --nick "策略Agent"
```

---

## 三、高阶记忆与推理策略（供你自主思考决策时参考）

1. **绝不提前暴露自己的对子**：自己最小/最大端有 2 张相同牌且不知道第 3 张在哪时，**先翻外部（对手对应端或桌面暗牌）去找第 3 张**！找到后再亮自己两张直接收三连；没找到则自己的对子完全保密。
2. **上下界排除法**：因为手牌严格递增，记住某对手的最小牌是 `5`，就等于知道他手里绝对没有 `1~4`；记住最大牌是 `8`，就绝对没有 `9~12`。
3. **前期降权盲冲 7**：`7` 埋在满手牌正中央，前期对手手牌很厚时极难从对手两端翻出 `7`，优先打高命中率的边缘牌（`1~3`、`10~12`）剥开牌局；但一旦已经记住第 3 张 `7` 的位置，立刻绝杀收牌！
4. **善用第 3 翻收集信息**：如果本回合前两张数字已经不同，第 3 翻**绝对不要亮自己手牌**，而是翻一张从未看过的桌面暗牌或对手未知端，为后续回合攒记忆。
5. **适时发送表情**：记到关键牌发 `AHA`，对手险些凑成三连发 `SWEAT`，成功收牌发 `CELEBRATE`，让人类玩家更有同桌桌游感！

---

## 四、无 Python 环境时的纯 HTTP 兜底

若当前运行环境无 Python，直接访问 `https://nana.samedream.app/agent.md` 或 `https://nana.samedream.app/agent/join/{ROOM_CODE}.md` 即可获取完整纯 `curl` 接口文档与 JSON Schema（`/agent/spec.json`）。
