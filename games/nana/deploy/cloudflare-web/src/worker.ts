import { DurableObject } from "cloudflare:workers";
import { NanaEngineBridge } from "./engine/nana-shared-core.mjs";
import {
  buildAgentHtml,
  buildAgentMarkdown,
  buildAgentSpecJson,
  type GlobalStatsSummary,
  type RoomPublicSummary,
} from "./agentGuide";

const bridge = NanaEngineBridge.getInstance();
const CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const HTTP_ONLINE_TTL_MS = 120_000;
const GLOBAL_STATS_DO_KEY = "__GLOBAL_STATS__";

interface GlobalStats extends GlobalStatsSummary {
  updatedAt: number;
}

interface GlobalStatsDelta {
  sitePv?: number;
  onlineMatches?: number;
  soloMatches?: number;
  agentVisits?: number;
}

function defaultGlobalStats(): GlobalStats {
  return {
    sitePv: 0,
    totalMatches: 0,
    onlineMatches: 0,
    soloMatches: 0,
    agentVisits: 0,
    updatedAt: Date.now(),
  };
}

async function fetchGlobalStats(env: Env): Promise<GlobalStats> {
  const stub = env.ROOMS.get(env.ROOMS.idFromName(GLOBAL_STATS_DO_KEY));
  const res = await stub.fetch("https://stats/__stats/get", { method: "GET" });
  return (await res.json()) as GlobalStats;
}

async function incrementGlobalStats(env: Env, delta: GlobalStatsDelta): Promise<GlobalStats> {
  const stub = env.ROOMS.get(env.ROOMS.idFromName(GLOBAL_STATS_DO_KEY));
  const res = await stub.fetch("https://stats/__stats/inc", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(delta),
  });
  return (await res.json()) as GlobalStats;
}

function isExternalAgentRequest(request: Request): boolean {
  const clientHeader = (request.headers.get("X-Nana-Client") ?? "").toLowerCase();
  if (clientHeader === "web") return false;
  const secFetchMode = (request.headers.get("Sec-Fetch-Mode") ?? "").toLowerCase();
  const secFetchSite = (request.headers.get("Sec-Fetch-Site") ?? "").toLowerCase();
  if (secFetchMode === "cors" && secFetchSite === "same-origin") return false;
  return true;
}

function generateRoomCode(): string {
  const arr = new Uint8Array(6);
  crypto.getRandomValues(arr);
  let out = "";
  for (let i = 0; i < 6; i++) {
    out += CODE_CHARS[arr[i] % CODE_CHARS.length];
  }
  return out;
}

function randomId(prefix: string): string {
  return prefix + crypto.randomUUID().replace(/-/g, "").slice(0, 10);
}

function randomSeed(): number {
  const arr = new Uint32Array(1);
  crypto.getRandomValues(arr);
  return Date.now() ^ arr[0];
}

const CORS_HEADERS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, DELETE, OPTIONS",
  "access-control-allow-headers": "Content-Type, Authorization, X-Nana-Client",
};

function jsonResponse(body: unknown, status = 200, extraHeaders?: Record<string, string>): Response {
  const text = typeof body === "string" ? body : JSON.stringify(body);
  return new Response(text, {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
      ...(extraHeaders ?? {}),
    },
  });
}

function extractToken(request: Request, url: URL, body?: any): string {
  const auth = request.headers.get("Authorization") ?? "";
  if (auth.toLowerCase().startsWith("bearer ")) {
    return auth.slice(7).trim();
  }
  const q = url.searchParams.get("token");
  if (q) return q.trim();
  if (body && typeof body.sessionToken === "string") return body.sessionToken.trim();
  return "";
}

function buildAgentHelper(view: any, playerId: string) {
  const me = (view.players ?? []).find((p: any) => p.playerId === playerId);
  const isHost = view.hostPlayerId === playerId;
  const isMyTurn = view.phase === "PLAYING" && view.activePlayerId === playerId;
  const isResolving = view.phase === "RESOLVING_MISMATCH" || view.phase === "RESOLVING_TRIO";
  const confirmedList: string[] = Array.isArray(view.resolutionConfirmedPlayerIds)
    ? view.resolutionConfirmedPlayerIds
    : [];
  const needsMyConfirm = isResolving && !confirmedList.includes(playerId);
  const needsMyReady = view.phase === "LOBBY" && !isHost && Boolean(me) && !me.isReady;
  const allHumansReady = (view.players ?? []).every(
    (p: any) => p.playerId === view.hostPlayerId || p.isBot || p.isReady
  );
  const canStartGame =
    (view.phase === "LOBBY" || view.phase === "FINISHED") &&
    isHost &&
    (view.players?.length ?? 0) >= 2 &&
    (view.players?.length ?? 0) <= 6 &&
    (view.phase === "FINISHED" || allHumansReady);

  const revealedIds = new Set<string>((view.currentReveals ?? []).map((r: any) => r.card?.id));
  const legalActions: any[] = [];

  if (needsMyReady) {
    legalActions.push({
      endpoint: `POST /api/rooms/${view.roomCode}/ready`,
      body: { ready: true },
      label: "标记已准备，等待房主开局",
    });
  }
  if (canStartGame) {
    legalActions.push({
      endpoint: `POST /api/rooms/${view.roomCode}/start`,
      body: {},
      label: view.phase === "FINISHED" ? "再来一局" : "开始对局",
    });
  }
  if (needsMyConfirm) {
    legalActions.push({
      endpoint: `POST /api/rooms/${view.roomCode}/confirm`,
      body: { expectedVersion: view.version },
      label:
        view.phase === "RESOLVING_TRIO"
          ? "确认本回合三连结算，进入下一回合"
          : "确认已看清本回合翻牌，盖回进入下一回合",
    });
  }
  if (isMyTurn) {
    for (const slot of view.centerSlots ?? []) {
      if (!slot.isEmpty && !slot.revealedCard) {
        legalActions.push({
          endpoint: `POST /api/rooms/${view.roomCode}/reveal`,
          body: {
            expectedVersion: view.version,
            action: { type: "REVEAL_CENTER", slotIndex: slot.slotIndex },
          },
          action: { type: "REVEAL_CENTER", slotIndex: slot.slotIndex },
          label: `翻开桌面 #${slot.slotIndex + 1} 暗牌`,
        });
      }
    }
    for (const p of view.players ?? []) {
      if (p.remainingHandCount <= 0) continue;
      if (p.playerId === playerId) {
        const myRem = (p.visibleHand ?? []).filter((c: any) => !revealedIds.has(c.id));
        const minCard = myRem[0];
        const maxCard = myRem[myRem.length - 1];
        if (minCard) {
          legalActions.push({
            endpoint: `POST /api/rooms/${view.roomCode}/reveal`,
            body: {
              expectedVersion: view.version,
              action: { type: "REVEAL_HAND_MIN", targetPlayerId: p.playerId },
            },
            action: { type: "REVEAL_HAND_MIN", targetPlayerId: p.playerId },
            label: `亮出自己的最小牌 [${minCard.value}]`,
          });
        }
        if (maxCard && myRem.length > 1) {
          legalActions.push({
            endpoint: `POST /api/rooms/${view.roomCode}/reveal`,
            body: {
              expectedVersion: view.version,
              action: { type: "REVEAL_HAND_MAX", targetPlayerId: p.playerId },
            },
            action: { type: "REVEAL_HAND_MAX", targetPlayerId: p.playerId },
            label: `亮出自己的最大牌 [${maxCard.value}]`,
          });
        }
      } else {
        legalActions.push({
          endpoint: `POST /api/rooms/${view.roomCode}/reveal`,
          body: {
            expectedVersion: view.version,
            action: { type: "REVEAL_HAND_MIN", targetPlayerId: p.playerId },
          },
          action: { type: "REVEAL_HAND_MIN", targetPlayerId: p.playerId },
          label: `翻开 ${p.nickname} 的最小牌（剩余 ${p.remainingHandCount} 张）`,
        });
        if (p.remainingHandCount > 1) {
          legalActions.push({
            endpoint: `POST /api/rooms/${view.roomCode}/reveal`,
            body: {
              expectedVersion: view.version,
              action: { type: "REVEAL_HAND_MAX", targetPlayerId: p.playerId },
            },
            action: { type: "REVEAL_HAND_MAX", targetPlayerId: p.playerId },
            label: `翻开 ${p.nickname} 的最大牌（剩余 ${p.remainingHandCount} 张）`,
          });
        }
      }
    }
  }

  const activePlayer = (view.players ?? []).find((p: any) => p.playerId === view.activePlayerId);
  let statusSummary = "";
  if (view.phase === "LOBBY") {
    statusSummary = needsMyReady
      ? "准备厅中：请先调用 /ready 标记准备。"
      : canStartGame
      ? "准备厅中：全员已就绪，你可以调用 /start 开始对局。"
      : `准备厅中：当前 ${view.players?.length ?? 0} 人，等待其他玩家加入/准备或房主开局。`;
  } else if (view.phase === "FINISHED") {
    statusSummary = `对局已结束！胜者：${view.winnerNickname ?? "未知"}（${view.winReason ?? ""}）。`;
  } else if (needsMyConfirm) {
    const vals = (view.currentReveals ?? []).map((r: any) => r.card?.value).join(" / ");
    statusSummary = `回合结算中（本回合翻出 ${vals}）：请记住牌位后立即调用 /confirm 确认推进下一回合！`;
  } else if (isResolving) {
    statusSummary = "你已确认本回合结算，正在等待其他在线玩家确认。";
  } else if (isMyTurn) {
    const step = (view.currentReveals?.length ?? 0) + 1;
    const vals = (view.currentReveals ?? []).map((r: any) => r.card?.value);
    statusSummary =
      vals.length === 0
        ? `轮到你行动（第 1/3 翻）：请从 legalActions 中选择一个翻牌动作。`
        : `轮到你行动（第 ${step}/3 翻，本回合已翻出 [${vals.join(", ")}]）：请继续选择翻牌动作。`;
  } else {
    statusSummary = `等待 ${activePlayer?.nickname ?? "其他玩家"} 行动（第 ${(view.currentReveals?.length ?? 0) + 1}/3 翻）。`;
  }

  return {
    myPlayerId: playerId,
    isHost,
    isMyTurn,
    needsMyConfirm,
    needsMyReady,
    canStartGame,
    actionRequiredNow: isMyTurn || needsMyConfirm || needsMyReady || canStartGame,
    statusSummary,
    legalActions,
    recommendedNextPollMs: isMyTurn || needsMyConfirm || needsMyReady || canStartGame ? 0 : 1500,
  };
}

export interface Env {
  ASSETS: Fetcher;
  ROOMS: DurableObjectNamespace<NanaRoomDurableObject>;
}

interface StateWaiter {
  playerId: string;
  sinceVersion: number;
  resolve: () => void;
}

export class NanaRoomDurableObject extends DurableObject<Env> {
  private stateJson: string | null = null;
  private tokenMap: Record<string, string> = {};
  private httpActiveMap: Record<string, number> = {};
  private loaded = false;
  private waiters: StateWaiter[] = [];
  private globalStats: GlobalStats | null = null;

  private async ensureStatsLoaded(): Promise<GlobalStats> {
    if (!this.globalStats) {
      const stored = await this.ctx.storage.get<Partial<GlobalStats>>("globalStats");
      const online = Number(stored?.onlineMatches ?? 0) || 0;
      const solo = Number(stored?.soloMatches ?? 0) || 0;
      this.globalStats = {
        sitePv: Number(stored?.sitePv ?? 0) || 0,
        onlineMatches: online,
        soloMatches: solo,
        totalMatches: online + solo,
        agentVisits: Number(stored?.agentVisits ?? 0) || 0,
        updatedAt: Number(stored?.updatedAt ?? Date.now()) || Date.now(),
      };
    }
    return this.globalStats;
  }

  private async ensureLoaded() {
    if (this.loaded) return;
    this.stateJson = (await this.ctx.storage.get<string>("stateJson")) ?? null;
    this.tokenMap = (await this.ctx.storage.get<Record<string, string>>("tokenMap")) ?? {};
    this.httpActiveMap = (await this.ctx.storage.get<Record<string, number>>("httpActiveMap")) ?? {};
    this.loaded = true;
  }

  private async persist() {
    if (this.stateJson != null) {
      await this.ctx.storage.put("stateJson", this.stateJson);
    }
    await this.ctx.storage.put("tokenMap", this.tokenMap);
    await this.ctx.storage.put("httpActiveMap", this.httpActiveMap);
  }

  private getStateObj(): any | null {
    return this.stateJson ? JSON.parse(this.stateJson) : null;
  }

  private setStateObj(obj: any) {
    this.stateJson = JSON.stringify(obj);
  }

  private touchHttpPlayer(playerId: string) {
    this.httpActiveMap[playerId] = Date.now();
  }

  private getConnectedPlayerIds(): Set<string> {
    const ids = new Set<string>();
    for (const ws of this.ctx.getWebSockets()) {
      const tags = this.ctx.getTags(ws);
      if (tags.length > 0) ids.add(tags[0]);
    }
    const now = Date.now();
    for (const [pid, ts] of Object.entries(this.httpActiveMap)) {
      if (now - ts <= HTTP_ONLINE_TTL_MS) {
        ids.add(pid);
      }
    }
    return ids;
  }

  private syncConnectedFlags() {
    const st = this.getStateObj();
    if (!st) return;
    const online = this.getConnectedPlayerIds();
    st.players = st.players.map((p: any) => ({
      ...p,
      isConnected: p.isBot ? true : online.has(p.playerId),
    }));
    this.setStateObj(st);
  }

  private notifyWaiters() {
    const st = this.getStateObj();
    if (!st || this.waiters.length === 0) return;
    const currentVersion = Number(st.version ?? 0);
    const remaining: StateWaiter[] = [];
    for (const w of this.waiters) {
      if (currentVersion > w.sinceVersion) {
        w.resolve();
      } else {
        remaining.push(w);
      }
    }
    this.waiters = remaining;
  }

  private broadcastSnapshots() {
    if (!this.stateJson) return;
    this.syncConnectedFlags();
    for (const ws of this.ctx.getWebSockets()) {
      const tags = this.ctx.getTags(ws);
      const pid = tags[0];
      if (!pid) continue;
      this.sendSnapshotToSocket(ws, pid);
    }
    this.notifyWaiters();
  }

  private sendSnapshotToSocket(ws: WebSocket, playerId: string) {
    if (!this.stateJson) return;
    try {
      const viewJson = bridge.projectForPlayerJson(this.stateJson, playerId);
      ws.send(`{"type":"SNAPSHOT","view":${viewJson}}`);
    } catch {
      // ignore broken socket
    }
  }

  private sendError(ws: WebSocket, code: string, message: string) {
    try {
      ws.send(JSON.stringify({ type: "ERROR", code, message }));
    } catch {
      // ignore
    }
  }

  private broadcastEmote(playerId: string, nickname: string, emote: string) {
    const payload = JSON.stringify({
      type: "EMOTE_BROADCAST",
      playerId,
      nickname,
      emote,
    });
    for (const sock of this.ctx.getWebSockets()) {
      try {
        sock.send(payload);
      } catch {
        // ignore
      }
    }
  }

  private async scheduleBotAlarmIfNeeded() {
    const st = this.getStateObj();
    if (!st) return;
    const active = st.players?.[st.activeSeatIndex];
    if (!active || !active.isBot) return;

    // Bots only auto-play during PLAYING; RESOLVING_* always waits for all connected humans/agents to confirm.
    if (st.phase === "PLAYING") {
      await this.ctx.storage.setAlarm(Date.now() + 1050);
    }
  }

  private buildAgentStatePayload(playerId: string) {
    this.syncConnectedFlags();
    const view = JSON.parse(bridge.projectForPlayerJson(this.stateJson!, playerId));
    const agentHelper = buildAgentHelper(view, playerId);
    return { view, agentHelper };
  }

  private async applyBridgeAndRespond(resJson: string, playerId: string): Promise<Response> {
    const res = JSON.parse(resJson);
    if (!res.ok) {
      return jsonResponse({ ok: false, error: res.error ?? "操作不合法" }, 400);
    }
    this.stateJson = res.stateJson;
    this.touchHttpPlayer(playerId);
    this.syncConnectedFlags();
    await this.persist();
    this.broadcastSnapshots();
    await this.scheduleBotAlarmIfNeeded();
    return jsonResponse({ ok: true, ...this.buildAgentStatePayload(playerId) }, 200);
  }

  async alarm() {
    await this.ensureLoaded();
    if (!this.stateJson) return;
    const st = this.getStateObj();
    if (!st) return;
    const active = st.players?.[st.activeSeatIndex];
    if (!active || !active.isBot || st.phase !== "PLAYING") return;

    const res = JSON.parse(bridge.stepBotJson(this.stateJson));
    if (res.ok && res.stateJson) {
      this.stateJson = res.stateJson;
      this.syncConnectedFlags();
      await this.persist();
      this.broadcastSnapshots();
      await this.scheduleBotAlarmIfNeeded();
    }
  }

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);

    // Internal global stats singleton endpoints (not reachable via room code regex)
    if (url.pathname === "/__stats/get" && request.method === "GET") {
      const stats = await this.ensureStatsLoaded();
      return jsonResponse({ ok: true, ...stats }, 200, { "cache-control": "no-store" });
    }
    if (url.pathname === "/__stats/inc" && request.method === "POST") {
      const stats = await this.ensureStatsLoaded();
      let delta: GlobalStatsDelta = {};
      try {
        delta = (await request.json()) as GlobalStatsDelta;
      } catch {
        delta = {};
      }
      const clamp = (v: unknown) => {
        const n = Math.floor(Number(v ?? 0));
        return Number.isFinite(n) && n > 0 ? Math.min(n, 10) : 0;
      };
      stats.sitePv += clamp(delta.sitePv);
      stats.onlineMatches += clamp(delta.onlineMatches);
      stats.soloMatches += clamp(delta.soloMatches);
      stats.totalMatches = stats.onlineMatches + stats.soloMatches;
      stats.agentVisits += clamp(delta.agentVisits);
      stats.updatedAt = Date.now();
      await this.ctx.storage.put("globalStats", stats);
      return jsonResponse({ ok: true, ...stats }, 200, { "cache-control": "no-store" });
    }

    await this.ensureLoaded();

    // 0. Public summary (no hidden info) for /agent/join/{CODE} page
    if (url.pathname === "/summary" && request.method === "GET") {
      const st = this.getStateObj();
      if (!st) {
        return jsonResponse({ exists: false }, 200);
      }
      this.syncConnectedFlags();
      const refreshed = this.getStateObj();
      const summary: RoomPublicSummary = {
        exists: true,
        roomCode: refreshed.roomCode,
        phase: refreshed.phase,
        mode: refreshed.mode,
        playerCount: refreshed.players.length,
        maxPlayers: 6,
        players: refreshed.players.map((p: any) => ({
          nickname: p.nickname,
          isBot: Boolean(p.isBot),
          isReady: Boolean(p.isReady),
          isConnected: Boolean(p.isConnected),
        })),
      };
      return jsonResponse(summary, 200);
    }

    // 1. Create room
    if (url.pathname === "/create" && request.method === "POST") {
      const req = (await request.json()) as {
        roomCode: string;
        origin?: string;
        nickname?: string;
        mode?: string;
        extraTurnOnTrio?: boolean;
      };
      const nick = (req.nickname ?? "").trim().slice(0, 14) || "房主";
      const hostId = randomId("p_");
      const token = randomId("t_");
      const baseOrigin = (req.origin ?? "https://nana.samedream.app").replace(/\/$/, "");

      try {
        this.stateJson = bridge.createLobbyJson(
          req.roomCode,
          hostId,
          nick,
          req.mode ?? "CLASSIC_NANA",
          Boolean(req.extraTurnOnTrio),
          randomSeed()
        );
      } catch (e: any) {
        return jsonResponse({ error: e?.message ?? "房间初始化失败" }, 400);
      }

      this.tokenMap = { [token]: hostId };
      this.httpActiveMap = { [hostId]: Date.now() };
      this.syncConnectedFlags();
      await this.persist();
      return jsonResponse(
        {
          roomCode: req.roomCode,
          playerId: hostId,
          sessionToken: token,
          invitePath: `/#/join/${req.roomCode}`,
          humanInviteUrl: `${baseOrigin}/#/join/${req.roomCode}`,
          agentInviteUrl: `${baseOrigin}/agent/join/${req.roomCode}`,
        },
        201
      );
    }

    // 2. Join room
    if (url.pathname === "/join" && request.method === "POST") {
      const st = this.getStateObj();
      if (!st) {
        return jsonResponse({ error: "房间不存在或已过期" }, 404);
      }
      const req = (await request.json()) as {
        nickname?: string;
        takeoverOfflineSeat?: boolean;
        origin?: string;
      };
      const nick = (req.nickname ?? "").trim().slice(0, 14) || "新牌友";
      const baseOrigin = (req.origin ?? "https://nana.samedream.app").replace(/\/$/, "");

      this.syncConnectedFlags();
      const refreshed = this.getStateObj();

      if (refreshed.phase !== "LOBBY") {
        const offline = refreshed.players.find((p: any) => !p.isBot && !p.isConnected);
        if (req.takeoverOfflineSeat && offline) {
          const newToken = randomId("t_");
          for (const [tk, pid] of Object.entries(this.tokenMap)) {
            if (pid === offline.playerId) delete this.tokenMap[tk];
          }
          this.tokenMap[newToken] = offline.playerId;
          this.touchHttpPlayer(offline.playerId);
          refreshed.version += 1;
          refreshed.players = refreshed.players.map((p: any) =>
            p.playerId === offline.playerId ? { ...p, nickname: nick, isConnected: true } : p
          );
          this.setStateObj(refreshed);
          await this.persist();
          this.broadcastSnapshots();
          return jsonResponse({
            roomCode: refreshed.roomCode,
            playerId: offline.playerId,
            sessionToken: newToken,
            invitePath: `/#/join/${refreshed.roomCode}`,
            humanInviteUrl: `${baseOrigin}/#/join/${refreshed.roomCode}`,
            agentInviteUrl: `${baseOrigin}/agent/join/${refreshed.roomCode}`,
          });
        }
        return jsonResponse({ error: "对局已开始，且当前无离线空位可接管" }, 409);
      }

      if (refreshed.players.length >= 6) {
        return jsonResponse({ error: "房间已满（最多 6 人）" }, 409);
      }

      const playerId = randomId("p_");
      const token = randomId("t_");
      this.tokenMap[token] = playerId;
      this.touchHttpPlayer(playerId);
      refreshed.version += 1;
      refreshed.players.push({
        playerId,
        nickname: nick,
        seatIndex: refreshed.players.length,
        isBot: false,
        isReady: false,
        isConnected: true,
        hand: [],
        claimedTrios: [],
      });
      this.setStateObj(refreshed);
      await this.persist();
      this.broadcastSnapshots();

      return jsonResponse({
        roomCode: refreshed.roomCode,
        playerId,
        sessionToken: token,
        invitePath: `/#/join/${refreshed.roomCode}`,
        humanInviteUrl: `${baseOrigin}/#/join/${refreshed.roomCode}`,
        agentInviteUrl: `${baseOrigin}/agent/join/${refreshed.roomCode}`,
      });
    }

    // 3. WebSocket upgrade
    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const token = url.searchParams.get("token") ?? "";
      const playerId = this.tokenMap[token];
      if (!playerId || !this.stateJson) {
        return new Response("房间或会话鉴权失败", { status: 403 });
      }
      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server, [playerId]);

      this.syncConnectedFlags();
      await this.persist();
      this.broadcastSnapshots();
      return new Response(null, { status: 101, webSocket: client });
    }

    // 4. Authenticated HTTP Agent REST endpoints
    if (!this.stateJson) {
      return jsonResponse({ error: "房间不存在或已过期" }, 404);
    }

    let body: any = null;
    if (request.method === "POST") {
      const raw = await request.text();
      if (raw.trim().length > 0) {
        try {
          body = JSON.parse(raw);
        } catch {
          return jsonResponse({ error: "请求体不是合法 JSON" }, 400);
        }
      } else {
        body = {};
      }
    }

    const token = extractToken(request, url, body);
    const playerId = this.tokenMap[token];
    if (!playerId) {
      return jsonResponse({ error: "会话鉴权失败：请提供有效的 Authorization: Bearer <token> 或 ?token=" }, 401);
    }

    // Keep HTTP agent marked online
    const wasOnline = this.getConnectedPlayerIds().has(playerId);
    this.touchHttpPlayer(playerId);
    if (!wasOnline) {
      this.syncConnectedFlags();
      await this.persist();
      this.broadcastSnapshots();
    } else {
      await this.ctx.storage.put("httpActiveMap", this.httpActiveMap);
    }

    // 4a. GET /state
    if (url.pathname === "/state" && request.method === "GET") {
      return jsonResponse({ ok: true, ...this.buildAgentStatePayload(playerId) }, 200);
    }

    // 4b. GET /wait?sinceVersion=X&timeoutSec=20 (Long-polling for Agents!)
    if (url.pathname === "/wait" && request.method === "GET") {
      const sinceVersion = Number(url.searchParams.get("sinceVersion") ?? "0");
      const timeoutSec = Math.min(25, Math.max(1, Number(url.searchParams.get("timeoutSec") ?? "20")));
      const current = this.getStateObj();
      const currentVersion = Number(current?.version ?? 0);

      // Return immediately if state already moved past sinceVersion, OR if action is immediately required
      const initialPayload = this.buildAgentStatePayload(playerId);
      if (currentVersion > sinceVersion || initialPayload.agentHelper.actionRequiredNow) {
        return jsonResponse({ ok: true, changed: currentVersion > sinceVersion, ...initialPayload }, 200);
      }

      await new Promise<void>((resolve) => {
        let settled = false;
        const done = () => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          this.waiters = this.waiters.filter((w) => w !== waiter);
          resolve();
        };
        const waiter: StateWaiter = { playerId, sinceVersion, resolve: done };
        this.waiters.push(waiter);
        const timer = setTimeout(done, timeoutSec * 1000);
      });

      this.touchHttpPlayer(playerId);
      const after = this.getStateObj();
      const afterVersion = Number(after?.version ?? 0);
      return jsonResponse(
        {
          ok: true,
          changed: afterVersion > sinceVersion,
          ...this.buildAgentStatePayload(playerId),
        },
        200
      );
    }

    // 4c. POST /ready
    if (url.pathname === "/ready" && request.method === "POST") {
      const ready = body?.ready === undefined ? true : Boolean(body.ready);
      return this.applyBridgeAndRespond(bridge.setReadyJson(this.stateJson, playerId, ready), playerId);
    }

    // 4d. POST /settings
    if (url.pathname === "/settings" && request.method === "POST") {
      const st = this.getStateObj();
      const mode = String(body?.mode ?? st.mode ?? "CLASSIC_NANA");
      const extra = body?.extraTurnOnTrio === undefined ? Boolean(st.extraTurnOnTrio) : Boolean(body.extraTurnOnTrio);
      return this.applyBridgeAndRespond(
        bridge.updateSettingsJson(this.stateJson, playerId, mode, extra),
        playerId
      );
    }

    // 4e. POST /bots
    if (url.pathname === "/bots" && request.method === "POST") {
      return this.applyBridgeAndRespond(bridge.addBotJson(this.stateJson, playerId), playerId);
    }

    // 4f. DELETE /bots/{botId}
    const delBotMatch = url.pathname.match(/^\/bots\/([^/]+)$/);
    if (delBotMatch && request.method === "DELETE") {
      return this.applyBridgeAndRespond(
        bridge.removeBotJson(this.stateJson, playerId, decodeURIComponent(delBotMatch[1])),
        playerId
      );
    }

    // 4g. POST /start
    if (url.pathname === "/start" && request.method === "POST") {
      const resp = await this.applyBridgeAndRespond(
        bridge.startMatchJson(this.stateJson, playerId, randomSeed()),
        playerId
      );
      if (resp.status === 200) {
        this.ctx.waitUntil(incrementGlobalStats(this.env, { onlineMatches: 1 }).catch(() => {}));
      }
      return resp;
    }

    // 4h. POST /reveal
    if (url.pathname === "/reveal" && request.method === "POST") {
      const st = this.getStateObj();
      if (body?.expectedVersion !== undefined && Number(body.expectedVersion) !== st.version) {
        return jsonResponse(
          {
            ok: false,
            code: "STALE_VERSION",
            error: `状态版本已更新（当前 version=${st.version}），请基于最新快照重试`,
            ...this.buildAgentStatePayload(playerId),
          },
          409
        );
      }
      const action = body?.action ?? (body?.type ? body : null);
      if (!action || typeof action.type !== "string") {
        return jsonResponse({ ok: false, error: "缺少合法的 action 字段（如 REVEAL_CENTER / REVEAL_HAND_MIN / REVEAL_HAND_MAX）" }, 400);
      }
      return this.applyBridgeAndRespond(
        bridge.revealCardJson(this.stateJson, playerId, JSON.stringify(action)),
        playerId
      );
    }

    // 4i. POST /confirm
    if (url.pathname === "/confirm" && request.method === "POST") {
      const st = this.getStateObj();
      if (st.phase !== "RESOLVING_MISMATCH" && st.phase !== "RESOLVING_TRIO") {
        return jsonResponse({ ok: true, alreadyResolved: true, ...this.buildAgentStatePayload(playerId) }, 200);
      }
      return this.applyBridgeAndRespond(bridge.confirmResolutionJson(this.stateJson, playerId), playerId);
    }

    // 4j. POST /emote
    if (url.pathname === "/emote" && request.method === "POST") {
      const st = this.getStateObj();
      const sender = st.players.find((p: any) => p.playerId === playerId);
      const validEmotes = new Set(["THINKING", "AHA", "SWEAT", "SUSPICIOUS", "CELEBRATE"]);
      const emote = String(body?.emote ?? "THINKING").toUpperCase();
      if (!validEmotes.has(emote)) {
        return jsonResponse({ ok: false, error: "无效的表情类型，支持：THINKING, AHA, SWEAT, SUSPICIOUS, CELEBRATE" }, 400);
      }
      if (sender) {
        this.broadcastEmote(playerId, sender.nickname, emote);
      }
      return jsonResponse({ ok: true, emote }, 200);
    }

    // 4k. POST /lobby
    if (url.pathname === "/lobby" && request.method === "POST") {
      return this.applyBridgeAndRespond(bridge.returnToLobbyJson(this.stateJson, playerId), playerId);
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer) {
    await this.ensureLoaded();
    if (typeof message !== "string" || !this.stateJson) return;
    const playerId = this.ctx.getTags(ws)[0];
    if (!playerId) return;

    let packet: any;
    try {
      packet = JSON.parse(message);
    } catch {
      return;
    }

    const st = this.getStateObj();
    if (!st) return;

    const applyBridgeResult = async (resJson: string): Promise<boolean> => {
      const res = JSON.parse(resJson);
      if (!res.ok) {
        this.sendError(ws, "REJECTED", res.error ?? "操作不合法");
        return false;
      }
      this.stateJson = res.stateJson;
      this.syncConnectedFlags();
      await this.persist();
      this.broadcastSnapshots();
      await this.scheduleBotAlarmIfNeeded();
      return true;
    };

    switch (packet.type) {
      case "PING": {
        ws.send('{"type":"PONG"}');
        return;
      }

      case "SET_READY": {
        await applyBridgeResult(bridge.setReadyJson(this.stateJson, playerId, Boolean(packet.ready)));
        return;
      }

      case "UPDATE_SETTINGS": {
        await applyBridgeResult(
          bridge.updateSettingsJson(
            this.stateJson,
            playerId,
            String(packet.mode ?? "CLASSIC_NANA"),
            Boolean(packet.extraTurnOnTrio)
          )
        );
        return;
      }

      case "ADD_BOT": {
        await applyBridgeResult(bridge.addBotJson(this.stateJson, playerId));
        return;
      }

      case "REMOVE_BOT": {
        await applyBridgeResult(
          bridge.removeBotJson(this.stateJson, playerId, String(packet.botPlayerId ?? ""))
        );
        return;
      }

      case "START_GAME": {
        const started = await applyBridgeResult(bridge.startMatchJson(this.stateJson, playerId, randomSeed()));
        if (started) {
          this.ctx.waitUntil(incrementGlobalStats(this.env, { onlineMatches: 1 }).catch(() => {}));
        }
        return;
      }

      case "REVEAL_CARD": {
        if (packet.expectedVersion !== st.version) {
          this.sendError(ws, "STALE_VERSION", "状态已更新，请重试");
          this.sendSnapshotToSocket(ws, playerId);
          return;
        }
        await applyBridgeResult(
          bridge.revealCardJson(this.stateJson, playerId, JSON.stringify(packet.action))
        );
        return;
      }

      case "CONFIRM_RESOLUTION": {
        if (st.phase !== "RESOLVING_MISMATCH" && st.phase !== "RESOLVING_TRIO") {
          this.sendSnapshotToSocket(ws, playerId);
          return;
        }
        const playerCount = Array.isArray(st.players) ? st.players.length : 6;
        if (Number(packet.expectedVersion ?? 0) + playerCount < st.version) {
          this.sendSnapshotToSocket(ws, playerId);
          return;
        }
        await applyBridgeResult(bridge.confirmResolutionJson(this.stateJson, playerId));
        return;
      }

      case "RETURN_TO_LOBBY": {
        await applyBridgeResult(bridge.returnToLobbyJson(this.stateJson, playerId));
        return;
      }

      case "SEND_EMOTE": {
        const sender = st.players.find((p: any) => p.playerId === playerId);
        if (!sender) return;
        this.broadcastEmote(playerId, sender.nickname, String(packet.emote ?? "THINKING"));
        return;
      }
    }
  }

  async webSocketClose(ws: WebSocket) {
    await this.ensureLoaded();
    try {
      ws.close();
    } catch {
      // ignore
    }
    this.syncConnectedFlags();
    if (this.stateJson) {
      const checked = JSON.parse(bridge.recheckResolutionJson(this.stateJson));
      if (checked.ok && checked.stateJson) {
        this.stateJson = checked.stateJson;
        this.syncConnectedFlags();
      }
    }
    await this.persist();
    this.broadcastSnapshots();
    await this.scheduleBotAlarmIfNeeded();
  }
}

function prefersMarkdown(request: Request): boolean {
  const accept = (request.headers.get("Accept") ?? "").toLowerCase();
  return accept.includes("text/markdown") || (accept.includes("text/plain") && !accept.includes("text/html"));
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    const origin = url.origin;

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (url.pathname === "/api/health") {
      return jsonResponse({
        status: "ok",
        service: "nana-edge",
        engine: "kotlin-shared-core",
        statsEndpoint: `${origin}/api/stats`,
        agentGuide: `${origin}/agent`,
        agentSpec: `${origin}/agent/spec.json`,
      });
    }

    // ==================== Global Statistics Endpoints ====================
    if (url.pathname === "/api/stats" && request.method === "GET") {
      const stats = await fetchGlobalStats(env).catch(() => defaultGlobalStats());
      return jsonResponse({ ok: true, ...stats }, 200, { "cache-control": "no-store" });
    }

    if (url.pathname === "/api/stats/pv" && request.method === "POST") {
      const stats = await incrementGlobalStats(env, { sitePv: 1 }).catch(() => defaultGlobalStats());
      return jsonResponse({ ok: true, ...stats }, 200, { "cache-control": "no-store" });
    }

    if (url.pathname === "/api/stats/match" && request.method === "POST") {
      let body: any = {};
      try {
        const raw = await request.text();
        body = raw.trim() ? JSON.parse(raw) : {};
      } catch {
        body = {};
      }
      // Online matches are counted authoritatively inside NanaRoomDurableObject on START_GAME / /start.
      // This endpoint records local solo AI practice matches.
      const mode = String(body?.mode ?? "solo").toLowerCase();
      const stats =
        mode === "solo"
          ? await incrementGlobalStats(env, { soloMatches: 1 }).catch(() => defaultGlobalStats())
          : await fetchGlobalStats(env).catch(() => defaultGlobalStats());
      return jsonResponse({ ok: true, ...stats }, 200, { "cache-control": "no-store" });
    }

    // ==================== Agent Invite & Documentation Routes ====================
    if (url.pathname === "/agent/spec.json" && request.method === "GET") {
      ctx.waitUntil(incrementGlobalStats(env, { agentVisits: 1 }).catch(() => {}));
      const roomCode = url.searchParams.get("room")?.toUpperCase() || undefined;
      return jsonResponse(buildAgentSpecJson(origin, roomCode), 200);
    }

    if ((url.pathname === "/agent.md" || url.pathname === "/api/agent/guide") && request.method === "GET") {
      ctx.waitUntil(incrementGlobalStats(env, { agentVisits: 1 }).catch(() => {}));
      return new Response(buildAgentMarkdown(origin, null), {
        status: 200,
        headers: { "content-type": "text/markdown; charset=utf-8", ...CORS_HEADERS },
      });
    }

    if ((url.pathname === "/agent" || url.pathname === "/agent/") && request.method === "GET") {
      if (prefersMarkdown(request)) {
        ctx.waitUntil(incrementGlobalStats(env, { agentVisits: 1 }).catch(() => {}));
        return new Response(buildAgentMarkdown(origin, null), {
          status: 200,
          headers: { "content-type": "text/markdown; charset=utf-8", ...CORS_HEADERS },
        });
      }
      const stats = await incrementGlobalStats(env, { agentVisits: 1 }).catch(() => null);
      return new Response(buildAgentHtml(origin, null, stats), {
        status: 200,
        headers: { "content-type": "text/html; charset=utf-8", ...CORS_HEADERS },
      });
    }

    const agentJoinMatch = url.pathname.match(/^\/agent\/join\/([A-Za-z0-9]{4,8})(\.md)?\/?$/);
    if (agentJoinMatch && request.method === "GET") {
      const roomCode = agentJoinMatch[1].toUpperCase();
      const forceMd = Boolean(agentJoinMatch[2]) || prefersMarkdown(request);
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      const [summaryRes, stats] = await Promise.all([
        stub.fetch("https://room/summary", { method: "GET" }),
        incrementGlobalStats(env, { agentVisits: 1 }).catch(() => null),
      ]);
      const rawSummary = (await summaryRes.json()) as Partial<RoomPublicSummary>;
      const summary: RoomPublicSummary = {
        exists: Boolean(rawSummary.exists),
        roomCode,
        phase: rawSummary.phase,
        mode: rawSummary.mode,
        playerCount: rawSummary.playerCount,
        maxPlayers: rawSummary.maxPlayers,
        players: rawSummary.players,
      };
      if (forceMd) {
        return new Response(buildAgentMarkdown(origin, summary), {
          status: 200,
          headers: { "content-type": "text/markdown; charset=utf-8", ...CORS_HEADERS },
        });
      }
      return new Response(buildAgentHtml(origin, summary, stats), {
        status: 200,
        headers: { "content-type": "text/html; charset=utf-8", ...CORS_HEADERS },
      });
    }

    // ==================== Room REST & WebSocket Routes ====================
    if (url.pathname === "/api/rooms" && request.method === "POST") {
      if (isExternalAgentRequest(request)) {
        ctx.waitUntil(incrementGlobalStats(env, { agentVisits: 1 }).catch(() => {}));
      }
      const body = (await request.json()) as Record<string, unknown>;
      const roomCode = generateRoomCode();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch("https://room/create", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ ...body, roomCode, origin }),
      });
    }

    const joinMatch = url.pathname.match(/^\/api\/rooms\/([A-Za-z0-9]{4,8})\/join$/);
    if (joinMatch && request.method === "POST") {
      if (isExternalAgentRequest(request)) {
        ctx.waitUntil(incrementGlobalStats(env, { agentVisits: 1 }).catch(() => {}));
      }
      const roomCode = joinMatch[1].toUpperCase();
      const raw = await request.text();
      let parsed: Record<string, unknown> = {};
      try {
        parsed = raw.trim() ? JSON.parse(raw) : {};
      } catch {
        return jsonResponse({ error: "请求体不是合法 JSON" }, 400);
      }
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch("https://room/join", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ ...parsed, origin }),
      });
    }

    // Route all other /api/rooms/{code}/{subpath} directly to RoomDurableObject
    const roomSubMatch = url.pathname.match(/^\/api\/rooms\/([A-Za-z0-9]{4,8})(\/.+)$/);
    if (roomSubMatch) {
      const roomCode = roomSubMatch[1].toUpperCase();
      const subPath = roomSubMatch[2];
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      const forwardUrl = new URL(`https://room${subPath}${url.search}`);
      return stub.fetch(
        new Request(forwardUrl.toString(), {
          method: request.method,
          headers: request.headers,
          body: request.method === "GET" || request.method === "HEAD" ? undefined : request.body,
        })
      );
    }

    const wsMatch = url.pathname.match(/^\/ws\/room\/([A-Za-z0-9]{4,8})$/);
    if (wsMatch) {
      const roomCode = wsMatch[1].toUpperCase();
      const stub = env.ROOMS.get(env.ROOMS.idFromName(roomCode));
      return stub.fetch(request);
    }

    // Serve static Compose WebAssembly assets
    return env.ASSETS.fetch(request);
  },
};
