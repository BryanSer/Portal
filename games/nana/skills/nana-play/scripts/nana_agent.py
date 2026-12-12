#!/usr/bin/env python3
"""
Nana (七巧记忆 / Trio) — Zero-dependency Python 3 CLI & Smart Autoplay Client for AI Agents.

Supports:
  - Parsing human or agent invite URLs (https://nana.samedream.app/agent/join/CODE or /#/join/CODE)
  - Creating / joining rooms & persisting session tokens cleanly
  - Event-driven HTTP long-polling (`wait --until-action`) with automatic retries & online keepalive
  - Ergonomic reveal / confirm / ready / start / bot / emote commands
  - Optional fair strategic `autoplay` mode (secret-preserving pair hunt, bound deduction, dynamic 7 weighting)
"""

from __future__ import annotations

import argparse
import json
import os
import random
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

DEFAULT_SERVER = "https://nana.samedream.app"
DEFAULT_SESSION_PATH = Path("/tmp/nana_agent_session.json")
EMOTE_CHOICES = ("THINKING", "AHA", "SWEAT", "SUSPICIOUS", "CELEBRATE")
MODE_CHOICES = ("CLASSIC_NANA", "SIMPLE_TRIO", "SPICY_SEVEN")


def parse_target(target: str, fallback_server: str = DEFAULT_SERVER) -> Tuple[str, str]:
    """Extract (server_base_url, room_code) from an invite URL or raw room code."""
    raw = target.strip()
    m = re.match(r"^(https?://[^/#?]+).*?/(?:agent/)?join/([A-Za-z0-9]{4,8})", raw, re.IGNORECASE)
    if m:
        return m.group(1).rstrip("/"), m.group(2).upper()
    m_code = re.match(r"^([A-Za-z0-9]{4,8})$", raw)
    if m_code:
        return fallback_server.rstrip("/"), m_code.group(1).upper()
    raise SystemExit(f"无法解析房间链接或房间码：{target}")


def http_json(
    method: str,
    url: str,
    token: Optional[str] = None,
    body: Optional[Dict[str, Any]] = None,
    timeout: float = 35.0,
) -> Tuple[int, Dict[str, Any]]:
    headers = {
        "Accept": "application/json",
        "User-Agent": "NanaAgentCLI/1.0 (+https://nana.samedream.app/agent)",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json; charset=utf-8"
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    elif method in ("POST", "PUT"):
        headers["Content-Type"] = "application/json; charset=utf-8"
        data = b"{}"

    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            return resp.status, json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            payload = json.loads(raw) if raw.strip() else {"error": str(e)}
        except json.JSONDecodeError:
            payload = {"error": raw or str(e)}
        return e.code, payload
    except urllib.error.URLError as e:
        return 0, {"error": f"网络错误：{e.reason}"}


def load_session(path: Path) -> Dict[str, Any]:
    if not path.exists():
        raise SystemExit(f"未找到会话文件 {path}，请先执行 join 或 create。")
    return json.loads(path.read_text(encoding="utf-8"))


def save_session(path: Path, data: Dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def print_state_summary(payload: Dict[str, Any], as_json: bool = False) -> None:
    if as_json:
        print(json.dumps(payload, ensure_ascii=False, indent=2))
        return

    view = payload.get("view") or {}
    helper = payload.get("agentHelper") or {}
    my_id = helper.get("myPlayerId") or view.get("viewerId") or ""

    print(
        f"=== 房间 {view.get('roomCode', '?')} | 回合 R{view.get('turnNumber', '?')} "
        f"| 阶段 {view.get('phase', '?')} | 版本 v{view.get('version', '?')} "
        f"| 模式 {view.get('mode', '?')} ==="
    )
    if helper.get("statusSummary"):
        print(f"状态：{helper['statusSummary']}")

    # Players & Trios
    print("玩家列表：")
    for p in view.get("players", []):
        me_tag = " [你]" if p.get("playerId") == my_id else ""
        bot_tag = " [AI]" if p.get("isBot") else ""
        turn_tag = " ◀ 当前行动" if p.get("playerId") == view.get("activePlayerId") and view.get("phase") == "PLAYING" else ""
        ready_tag = " (已准备)" if view.get("phase") == "LOBBY" and p.get("isReady") else ""
        online_dot = "●" if p.get("isConnected") else "○"
        trios = p.get("claimedTrios") or []
        trios_str = ",".join(str(x) for x in trios) if trios else "无"
        extra = ""
        if p.get("visibleHand") is not None:
            hand_vals = [c["value"] for c in p["visibleHand"]]
            extra = f" | 我的手牌: {hand_vals}"
        print(
            f"  {online_dot} {p.get('nickname')} ({p.get('playerId')}){me_tag}{bot_tag}{ready_tag}{turn_tag} "
            f"| 剩 {p.get('remainingHandCount', 0)} 张 | 三连: [{trios_str}]{extra}"
        )

    # Center slots
    slots = view.get("centerSlots") or []
    if slots:
        rendered = []
        for s in slots:
            idx = s["slotIndex"]
            if s.get("isEmpty"):
                rendered.append(f"#{idx + 1}:空")
            elif s.get("revealedCard"):
                rendered.append(f"#{idx + 1}:[{s['revealedCard']['value']}]")
            else:
                rendered.append(f"#{idx + 1}:暗")
        print("桌面暗牌：" + "  ".join(rendered))

    # Current turn reveals
    reveals = view.get("currentReveals") or []
    if reveals:
        items = []
        for i, r in enumerate(reveals, 1):
            val = r["card"]["value"]
            src = r["source"]
            if src.get("type") == "FROM_CENTER":
                where = f"桌面#{src['slotIndex'] + 1}"
            else:
                side = "最小" if src.get("isMin") else "最大"
                where = f"{src.get('ownerNickname', src.get('ownerPlayerId'))}{side}"
            items.append(f"第{i}翻 {where}=[{val}]")
        print("本回合已翻：" + " | ".join(items))

    # Confirmation progress
    if view.get("phase") in ("RESOLVING_MISMATCH", "RESOLVING_TRIO"):
        confirmed = set(view.get("resolutionConfirmedPlayerIds") or [])
        statuses = []
        for p in view.get("players", []):
            if not p.get("isBot") and p.get("isConnected"):
                mark = "✓" if p["playerId"] in confirmed else "⏳"
                statuses.append(f"{mark}{p['nickname']}")
        print("确认进度：" + "  ".join(statuses))

    # Legal actions
    actions = helper.get("legalActions") or []
    if actions:
        print("可执行动作（可用 `reveal --index <编号>` 或 `confirm` / `ready` / `start`）：")
        for idx, act in enumerate(actions):
            print(f"  [{idx}] {act.get('label')} -> {act.get('endpoint')}")


def update_session_snapshot(session_path: Path, session: Dict[str, Any], payload: Dict[str, Any]) -> None:
    view = payload.get("view")
    helper = payload.get("agentHelper")
    if view:
        session["lastVersion"] = view.get("version", session.get("lastVersion", 0))
    if helper:
        session["lastLegalActions"] = helper.get("legalActions", [])
    save_session(session_path, session)


# ==================== Commands ====================


def cmd_create(args: argparse.Namespace) -> None:
    server = args.server.rstrip("/")
    status, data = http_json(
        "POST",
        f"{server}/api/rooms",
        body={
            "nickname": args.nick,
            "mode": args.mode,
            "extraTurnOnTrio": args.extra_turn,
        },
    )
    if status not in (200, 201):
        raise SystemExit(f"创建房间失败 (HTTP {status}): {data.get('error', data)}")

    session = {
        "server": server,
        "roomCode": data["roomCode"],
        "playerId": data["playerId"],
        "sessionToken": data["sessionToken"],
        "nickname": args.nick,
        "lastVersion": 0,
        "lastLegalActions": [],
    }
    save_session(Path(args.session), session)
    if args.json:
        print(json.dumps(data, ensure_ascii=False, indent=2))
    else:
        print(f"已创建房间：{data['roomCode']}")
        print(f"人类邀请链接：{data.get('humanInviteUrl')}")
        print(f"Agent 邀请链接：{data.get('agentInviteUrl')}")
        print(f"会话已保存至：{args.session}")


def cmd_join(args: argparse.Namespace) -> None:
    server, code = parse_target(args.target, args.server)
    status, data = http_json(
        "POST",
        f"{server}/api/rooms/{code}/join",
        body={
            "nickname": args.nick,
            "takeoverOfflineSeat": args.takeover,
        },
    )
    if status not in (200, 201):
        raise SystemExit(f"加入房间 {code} 失败 (HTTP {status}): {data.get('error', data)}")

    session_path = Path(args.session)
    session = {
        "server": server,
        "roomCode": data["roomCode"],
        "playerId": data["playerId"],
        "sessionToken": data["sessionToken"],
        "nickname": args.nick,
        "lastVersion": 0,
        "lastLegalActions": [],
    }
    save_session(session_path, session)

    if args.ready:
        r_status, r_data = http_json(
            "POST",
            f"{server}/api/rooms/{code}/ready",
            token=session["sessionToken"],
            body={"ready": True},
        )
        if r_status == 200 and r_data.get("ok"):
            update_session_snapshot(session_path, session, r_data)
            print_state_summary(r_data, as_json=args.json)
            return

    s_status, s_data = http_json(
        "GET",
        f"{server}/api/rooms/{code}/state",
        token=session["sessionToken"],
    )
    if s_status == 200 and s_data.get("ok"):
        update_session_snapshot(session_path, session, s_data)
        print_state_summary(s_data, as_json=args.json)
    else:
        print(json.dumps(data, ensure_ascii=False, indent=2))


def cmd_state(args: argparse.Namespace) -> None:
    session_path = Path(args.session)
    session = load_session(session_path)
    url = f"{session['server']}/api/rooms/{session['roomCode']}/state"
    status, data = http_json("GET", url, token=session["sessionToken"])
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"拉取状态失败 (HTTP {status}): {data.get('error', data)}")
    update_session_snapshot(session_path, session, data)
    print_state_summary(data, as_json=args.json)


def cmd_wait(args: argparse.Namespace) -> None:
    session_path = Path(args.session)
    session = load_session(session_path)
    deadline = time.monotonic() + args.max_wait
    since_ver = int(args.since_version if args.since_version is not None else session.get("lastVersion", 0))

    while True:
        remaining = max(1, int(min(args.timeout, max(1.0, deadline - time.monotonic()))))
        qs = urllib.parse.urlencode({"sinceVersion": since_ver, "timeoutSec": remaining})
        url = f"{session['server']}/api/rooms/{session['roomCode']}/wait?{qs}"
        status, data = http_json("GET", url, token=session["sessionToken"], timeout=remaining + 15)
        if status == 0:
            if time.monotonic() >= deadline:
                raise SystemExit(f"等待超时且网络异常：{data.get('error')}")
            time.sleep(1.5)
            continue
        if status != 200 or not data.get("ok"):
            raise SystemExit(f"长轮询失败 (HTTP {status}): {data.get('error', data)}")

        update_session_snapshot(session_path, session, data)
        view = data.get("view") or {}
        helper = data.get("agentHelper") or {}
        since_ver = int(view.get("version", since_ver))

        action_now = bool(helper.get("actionRequiredNow"))
        finished = view.get("phase") == "FINISHED"
        if not args.until_action or action_now or finished or time.monotonic() >= deadline:
            print_state_summary(data, as_json=args.json)
            return


def cmd_simple_post(args: argparse.Namespace, subpath: str, body: Dict[str, Any]) -> None:
    session_path = Path(args.session)
    session = load_session(session_path)
    url = f"{session['server']}/api/rooms/{session['roomCode']}/{subpath}"
    status, data = http_json("POST", url, token=session["sessionToken"], body=body)
    if status != 200 or not data.get("ok"):
        raise SystemExit(f"操作 {subpath} 失败 (HTTP {status}): {data.get('error', data)}")
    if "view" in data:
        update_session_snapshot(session_path, session, data)
        print_state_summary(data, as_json=args.json)
    else:
        print(json.dumps(data, ensure_ascii=False, indent=2))


def cmd_reveal(args: argparse.Namespace) -> None:
    session_path = Path(args.session)
    session = load_session(session_path)

    action: Optional[Dict[str, Any]] = None
    expected_version = session.get("lastVersion")

    if args.index is not None:
        # Refresh latest state first to ensure index matches live legalActions
        s_status, s_data = http_json(
            "GET",
            f"{session['server']}/api/rooms/{session['roomCode']}/state",
            token=session["sessionToken"],
        )
        if s_status != 200 or not s_data.get("ok"):
            raise SystemExit(f"刷新合法动作失败：{s_data.get('error', s_data)}")
        update_session_snapshot(session_path, session, s_data)
        legal = s_data.get("agentHelper", {}).get("legalActions", [])
        if args.index < 0 or args.index >= len(legal):
            raise SystemExit(f"编号 {args.index} 越界（当前合法动作数量：{len(legal)}）")
        picked = legal[args.index]
        if "action" not in picked:
            raise SystemExit(f"编号 {args.index} 不是翻牌动作：{picked.get('endpoint')}")
        action = picked["action"]
        expected_version = s_data["view"]["version"]
    else:
        kind = (args.kind or "").lower()
        if kind == "center":
            if args.target is None:
                raise SystemExit("reveal center 需要指定 slotIndex（从 0 开始）")
            action = {"type": "REVEAL_CENTER", "slotIndex": int(args.target)}
        elif kind == "min":
            if not args.target:
                raise SystemExit("reveal min 需要指定目标 playerId")
            action = {"type": "REVEAL_HAND_MIN", "targetPlayerId": args.target}
        elif kind == "max":
            if not args.target:
                raise SystemExit("reveal max 需要指定目标 playerId")
            action = {"type": "REVEAL_HAND_MAX", "targetPlayerId": args.target}
        elif kind == "self-min":
            action = {"type": "REVEAL_HAND_MIN", "targetPlayerId": session["playerId"]}
        elif kind == "self-max":
            action = {"type": "REVEAL_HAND_MAX", "targetPlayerId": session["playerId"]}
        else:
            raise SystemExit("请指定翻牌方式：`--index N` 或 `center <idx> | min <pid> | max <pid> | self-min | self-max`")

    payload: Dict[str, Any] = {"action": action}
    if args.strict_version and expected_version:
        payload["expectedVersion"] = expected_version
    cmd_simple_post(args, "reveal", payload)


# ==================== Fair Strategic Autoplay Mode ====================


class StrategicMemoryAgent:
    """
    Fair client-side strategic player using ONLY publicly observed reveals + own hand:
    - Remembers revealed center cards and opponents' Min/Max ends (cleared when trios claimed)
    - Never exposes own pairs before finding the missing 3rd copy externally
    - Applies bound deduction (if opponent Min > v, skip opponent when hunting v)
    - Down-weights blind early-game 7 chasing when board is mostly unrevealed
    """

    def __init__(self, my_id: str) -> None:
        self.my_id = my_id
        self.center_mem: Dict[int, int] = {}
        self.opp_min_mem: Dict[str, int] = {}
        self.opp_max_mem: Dict[str, int] = {}
        self.last_claimed_totals: Dict[str, int] = {}

    def observe(self, view: Dict[str, Any]) -> None:
        # Clear memory for empty center slots or players whose trio count / hand size changed
        for s in view.get("centerSlots", []):
            if s.get("isEmpty"):
                self.center_mem.pop(s["slotIndex"], None)

        for p in view.get("players", []):
            pid = p["playerId"]
            trio_cnt = len(p.get("claimedTrios") or [])
            prev_cnt = self.last_claimed_totals.get(pid, 0)
            if trio_cnt != prev_cnt:
                # A trio was claimed -> clear potentially shifted end bounds
                self.opp_min_mem.clear()
                self.opp_max_mem.clear()
                self.last_claimed_totals[pid] = trio_cnt

        reveals = view.get("currentReveals") or []
        seen_end_this_turn = set()
        for r in reveals:
            val = r["card"]["value"]
            src = r["source"]
            if src.get("type") == "FROM_CENTER":
                self.center_mem[src["slotIndex"]] = val
            elif src.get("type") == "FROM_HAND":
                owner = src["ownerPlayerId"]
                is_min = bool(src.get("isMin"))
                key = (owner, is_min)
                if key not in seen_end_this_turn:
                    seen_end_this_turn.add(key)
                    if owner != self.my_id:
                        if is_min:
                            self.opp_min_mem[owner] = val
                        else:
                            self.opp_max_mem[owner] = val

    def choose_action(self, view: Dict[str, Any], legal_actions: List[Dict[str, Any]]) -> Dict[str, Any]:
        reveal_actions = [a["action"] for a in legal_actions if "action" in a]
        if not reveal_actions:
            raise RuntimeError("无可用翻牌动作")

        players = view.get("players", [])
        me = next(p for p in players if p["playerId"] == self.my_id)
        opponents = [p for p in players if p["playerId"] != self.my_id]
        max_val = int(view.get("maxCardValue", 12))
        mode = view.get("mode", "CLASSIC_NANA")
        my_trios: List[int] = list(me.get("claimedTrios") or [])

        reveals = view.get("currentReveals") or []
        revealed_ids = {r["card"]["id"] for r in reveals}
        my_rem = [c for c in (me.get("visibleHand") or []) if c["id"] not in revealed_ids]

        my_min_val = my_rem[0]["value"] if my_rem else None
        my_min_cnt = sum(1 for c in my_rem if c["value"] == my_min_val) if my_min_val is not None else 0
        # Only count consecutive from min/max ends
        if my_min_val is not None:
            my_min_cnt = 0
            for c in my_rem:
                if c["value"] == my_min_val:
                    my_min_cnt += 1
                else:
                    break
        my_max_val = my_rem[-1]["value"] if my_rem else None
        my_max_cnt = 0
        if my_max_val is not None:
            for c in reversed(my_rem):
                if c["value"] == my_max_val:
                    my_max_cnt += 1
                else:
                    break

        def own_count(v: int) -> int:
            tot = 0
            if my_min_val == v:
                tot += my_min_cnt
            if my_max_val == v and my_max_val != my_min_val:
                tot += my_max_cnt
            return tot

        def own_act(v: int) -> Optional[Dict[str, Any]]:
            if my_min_val == v:
                return {"type": "REVEAL_HAND_MIN", "targetPlayerId": self.my_id}
            if my_max_val == v:
                return {"type": "REVEAL_HAND_MAX", "targetPlayerId": self.my_id}
            return None

        def peeled(pid: str, is_min: bool) -> bool:
            return any(
                r["source"].get("type") == "FROM_HAND"
                and r["source"].get("ownerPlayerId") == pid
                and bool(r["source"].get("isMin")) == is_min
                for r in reveals
            )

        def known_ext(v: int) -> List[Dict[str, Any]]:
            out = []
            for p in opponents:
                pid = p["playerId"]
                rem_cnt = p.get("remainingHandCount", 0)
                if rem_cnt <= 0:
                    continue
                if not peeled(pid, True) and self.opp_min_mem.get(pid) == v:
                    out.append({"type": "REVEAL_HAND_MIN", "targetPlayerId": pid})
                if not peeled(pid, False) and rem_cnt > 1 and self.opp_max_mem.get(pid) == v:
                    out.append({"type": "REVEAL_HAND_MAX", "targetPlayerId": pid})
            for s in view.get("centerSlots", []):
                if not s.get("isEmpty") and not s.get("revealedCard") and self.center_mem.get(s["slotIndex"]) == v:
                    out.append({"type": "REVEAL_CENTER", "slotIndex": s["slotIndex"]})
            return out

        total_cards = max_val * 3
        claimed_cards = sum(len(p.get("claimedTrios") or []) * 3 for p in players)
        cleared_ratio = claimed_cards / total_cards if total_cards else 0.0
        known_info = len(self.center_mem) + len(self.opp_min_mem) + len(self.opp_max_mem)
        avg_opp = sum(p.get("remainingHandCount", 0) for p in opponents) / max(1, len(opponents))

        def feasibility(v: int) -> float:
            edge_dist = min(v - 1, max_val - v)
            openness = min(1.0, cleared_ratio * 1.15 + (known_info / 12.0) * 0.45)
            tightness = min(1.0, max(0.0, (6.0 - avg_opp) / 4.0))
            if edge_dist <= 1:
                return 0.85
            if edge_dist == 2:
                return 0.58 + 0.25 * openness
            return min(0.92, max(0.10, 0.14 + 0.42 * openness + 0.30 * tightness))

        def hunt_score(v: int) -> float:
            openness = min(1.0, cleared_ratio * 1.1 + (known_info / 12.0) * 0.4)
            if v == 7:
                reward = 52.0 + 48.0 * openness
            elif mode in ("CLASSIC_NANA", "SPICY_SEVEN") and any((t + v == 7 or abs(t - v) == 7) for t in my_trios):
                reward = 95.0
            elif mode in ("CLASSIC_NANA", "SIMPLE_TRIO") and len(my_trios) >= 2:
                reward = 85.0
            else:
                reward = 64.0
            return reward * feasibility(v)

        def hunt_ext(v: int) -> Optional[Dict[str, Any]]:
            high_opp, low_opp, unk_center = [], [], []
            is_low = v <= 4
            is_high = v >= max_val - 3
            is_mid = not is_low and not is_high
            for p in opponents:
                pid = p["playerId"]
                rem_cnt = p.get("remainingHandCount", 0)
                if rem_cnt <= 0:
                    continue
                k_min = self.opp_min_mem.get(pid)
                k_max = self.opp_max_mem.get(pid)
                if (k_min is not None and k_min > v) or (k_max is not None and k_max < v):
                    continue
                narrow = rem_cnt <= 3 or (k_min is not None and 0 <= v - k_min <= 2) or (k_max is not None and 0 <= k_max - v <= 2)
                if peeled(pid, True) or k_min is None or k_min == v:
                    act = {"type": "REVEAL_HAND_MIN", "targetPlayerId": pid}
                    (high_opp if (is_low or (is_mid and narrow)) else low_opp).append(act)
                if rem_cnt > 1 and (peeled(pid, False) or k_max is None or k_max == v):
                    act = {"type": "REVEAL_HAND_MAX", "targetPlayerId": pid}
                    (high_opp if (is_high or (is_mid and narrow)) else low_opp).append(act)
            for s in view.get("centerSlots", []):
                if not s.get("isEmpty") and not s.get("revealedCard") and s["slotIndex"] not in self.center_mem:
                    unk_center.append({"type": "REVEAL_CENTER", "slotIndex": s["slotIndex"]})
            for pool in (high_opp, unk_center, low_opp):
                if pool:
                    return random.choice(pool)
            return None

        def gather_info() -> Dict[str, Any]:
            fresh = []
            for s in view.get("centerSlots", []):
                if not s.get("isEmpty") and not s.get("revealedCard") and s["slotIndex"] not in self.center_mem:
                    fresh.append({"type": "REVEAL_CENTER", "slotIndex": s["slotIndex"]})
            for p in opponents:
                pid = p["playerId"]
                rem_cnt = p.get("remainingHandCount", 0)
                if rem_cnt <= 0:
                    continue
                if pid not in self.opp_min_mem:
                    fresh.append({"type": "REVEAL_HAND_MIN", "targetPlayerId": pid})
                if rem_cnt > 1 and pid not in self.opp_max_mem:
                    fresh.append({"type": "REVEAL_HAND_MAX", "targetPlayerId": pid})
            if fresh:
                return random.choice(fresh)
            ext_only = [a for a in reveal_actions if a.get("targetPlayerId") != self.my_id]
            return random.choice(ext_only) if ext_only else random.choice(reveal_actions)

        # Mid-turn
        if reveals:
            target = reveals[0]["card"]["value"]
            all_match = all(r["card"]["value"] == target for r in reveals)
            if not all_match:
                return gather_info()
            needed = 3 - len(reveals)
            ext = known_ext(target)
            oc = own_count(target)
            oa = own_act(target)
            if needed == 1:
                if ext:
                    return ext[0]
                if oa:
                    return oa
                return hunt_ext(target) or gather_info()
            if len(ext) + oc >= 2:
                return ext[0] if ext else oa  # type: ignore[return-value]
            return (ext[0] if ext else None) or hunt_ext(target) or gather_info()

        # Turn start: guaranteed trios first (7 instant win #1)
        guaranteed = [v for v in range(1, max_val + 1) if len(known_ext(v)) + own_count(v) >= 3]
        guaranteed.sort(key=lambda v: (1000 if v == 7 else 900 if any(t + v == 7 or abs(t - v) == 7 for t in my_trios) else 500), reverse=True)
        for v in guaranteed:
            ext = known_ext(v)
            return ext[0] if ext else own_act(v)  # type: ignore[return-value]

        # Pairs: hunt missing 3rd card externally FIRST!
        pairs = [v for v in range(1, max_val + 1) if len(known_ext(v)) + own_count(v) == 2]
        pairs.sort(key=hunt_score, reverse=True)
        for v in pairs:
            h = hunt_ext(v)
            if h:
                return h

        # Single own end: hunt externally first
        ends = sorted({v for v in (my_min_val, my_max_val) if v is not None}, key=hunt_score, reverse=True)
        for v in ends:
            h = hunt_ext(v)
            if h:
                return h

        return gather_info()


def cmd_autoplay(args: argparse.Namespace) -> None:
    session_path = Path(args.session)
    if args.target:
        server, code = parse_target(args.target, args.server)
        status, data = http_json(
            "POST",
            f"{server}/api/rooms/{code}/join",
            body={"nickname": args.nick, "takeoverOfflineSeat": args.takeover},
        )
        if status not in (200, 201):
            raise SystemExit(f"加入房间失败 (HTTP {status}): {data.get('error', data)}")
        session = {
            "server": server,
            "roomCode": data["roomCode"],
            "playerId": data["playerId"],
            "sessionToken": data["sessionToken"],
            "nickname": args.nick,
            "lastVersion": 0,
            "lastLegalActions": [],
        }
        save_session(session_path, session)
        print(f"[Autoplay] 已加入房间 {code}（昵称：{args.nick}）")
    else:
        session = load_session(session_path)
        print(f"[Autoplay] 继续使用会话房间 {session['roomCode']}")

    agent = StrategicMemoryAgent(session["playerId"])
    since_ver = 0
    base = f"{session['server']}/api/rooms/{session['roomCode']}"
    token = session["sessionToken"]

    while True:
        qs = urllib.parse.urlencode({"sinceVersion": since_ver, "timeoutSec": 20})
        status, data = http_json("GET", f"{base}/wait?{qs}", token=token, timeout=35)
        if status == 0:
            time.sleep(1.5)
            continue
        if status != 200 or not data.get("ok"):
            raise SystemExit(f"[Autoplay] 轮询失败 (HTTP {status}): {data.get('error', data)}")

        view = data["view"]
        helper = data["agentHelper"]
        since_ver = int(view.get("version", since_ver))
        agent.observe(view)

        phase = view.get("phase")
        if phase == "FINISHED":
            print(f"[Autoplay] 对局结束！胜者：{view.get('winnerNickname')}（{view.get('winReason')}）")
            return

        if helper.get("needsMyReady"):
            http_json("POST", f"{base}/ready", token=token, body={"ready": True})
            print("[Autoplay] 已自动准备，等待房主开局...")
            continue

        if helper.get("needsMyConfirm"):
            time.sleep(args.confirm_delay)
            http_json("POST", f"{base}/confirm", token=token, body={"expectedVersion": view["version"]})
            print(f"[Autoplay] 已记住本回合翻牌并确认推进 (R{view.get('turnNumber')})")
            continue

        if helper.get("isMyTurn"):
            time.sleep(args.move_delay)
            act = agent.choose_action(view, helper.get("legalActions", []))
            r_status, r_data = http_json(
                "POST",
                f"{base}/reveal",
                token=token,
                body={"expectedVersion": view["version"], "action": act},
            )
            if r_status == 200 and r_data.get("ok"):
                agent.observe(r_data["view"])
                since_ver = int(r_data["view"].get("version", since_ver))
                last_rev = (r_data["view"].get("currentReveals") or [None])[-1]
                val_txt = f" -> 翻出 [{last_rev['card']['value']}]" if last_rev else ""
                print(f"[Autoplay] 执行翻牌 {act}{val_txt}")
            else:
                print(f"[Autoplay] 翻牌被拒绝，重试中：{r_data.get('error')}")
                since_ver = 0


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description="Nana (七巧记忆) AI Agent CLI")
    p.add_argument("--server", default=os.environ.get("NANA_SERVER", DEFAULT_SERVER), help="服务端地址")
    p.add_argument("--session", default=os.environ.get("NANA_SESSION", str(DEFAULT_SESSION_PATH)), help="本地会话文件路径")
    p.add_argument("--json", action="store_true", help="输出原始 JSON")

    sub = p.add_subparsers(dest="command", required=True)

    c_create = sub.add_parser("create", help="创建新联机房间")
    c_create.add_argument("--nick", default="Agent房主", help="昵称")
    c_create.add_argument("--mode", choices=MODE_CHOICES, default="CLASSIC_NANA", help="游戏模式")
    c_create.add_argument("--extra-turn", action="store_true", help="开启三连额外回合")

    c_join = sub.add_parser("join", help="通过邀请链接或房间码加入房间")
    c_join.add_argument("target", help="邀请链接或 6 位房间码")
    c_join.add_argument("--nick", default="AI牌友", help="昵称")
    c_join.add_argument("--ready", action="store_true", help="加入后立即准备")
    c_join.add_argument("--takeover", action="store_true", help="允许接管离线席位")

    sub.add_parser("state", help="立即拉取当前状态与合法动作")

    c_wait = sub.add_parser("wait", help="长轮询等待状态更新或轮到自己")
    c_wait.add_argument("--since-version", type=int, default=None, help="等待高于该版本号的状态")
    c_wait.add_argument("--timeout", type=int, default=20, help="单次长轮询超时秒数（1~25）")
    c_wait.add_argument("--max-wait", type=int, default=180, help="最大总等待秒数")
    c_wait.add_argument("--until-action", action="store_true", help="持续长轮询直到需要你行动/确认或对局结束")

    c_ready = sub.add_parser("ready", help="准备或取消准备")
    c_ready.add_argument("--off", action="store_true", help="取消准备")

    sub.add_parser("start", help="房主开始对局 / 再来一局")
    sub.add_parser("add-bot", help="房主添加内置 AI 牌友")
    c_rmbot = sub.add_parser("remove-bot", help="房主移除内置 AI 牌友")
    c_rmbot.add_argument("bot_id", help="要移除的 botPlayerId")

    c_set = sub.add_parser("settings", help="房主修改房间模式")
    c_set.add_argument("--mode", choices=MODE_CHOICES, required=True)
    c_set.add_argument("--extra-turn", action="store_true")

    c_rev = sub.add_parser("reveal", help="执行一次翻牌操作")
    c_rev.add_argument("kind", nargs="?", choices=("center", "min", "max", "self-min", "self-max"), help="翻牌类型")
    c_rev.add_argument("target", nargs="?", help="桌面 slotIndex（0起）或目标 playerId")
    c_rev.add_argument("--index", type=int, default=None, help="直接执行 legalActions 中第 N 个动作")
    c_rev.add_argument("--strict-version", action="store_true", help="严格校验 expectedVersion")

    sub.add_parser("confirm", help="确认本回合结算进入下一回合")
    sub.add_parser("lobby", help="房主赛后返回准备厅")

    c_em = sub.add_parser("emote", help="发送互动表情")
    c_em.add_argument("emote", choices=EMOTE_CHOICES, help="表情名称")

    c_auto = sub.add_parser("autoplay", help="以公平策略 Agent 自动打完一整局")
    c_auto.add_argument("target", nargs="?", help="邀请链接或房间码（省略则使用已有会话）")
    c_auto.add_argument("--nick", default="策略Agent", help="昵称")
    c_auto.add_argument("--takeover", action="store_true", help="允许接管离线席位")
    c_auto.add_argument("--move-delay", type=float, default=0.9, help="每次翻牌前停顿秒数")
    c_auto.add_argument("--confirm-delay", type=float, default=1.2, help="确认前停顿秒数")

    return p


def main() -> None:
    parser = build_parser()
    args = parser.parse_args()

    cmd = args.command
    if cmd == "create":
        cmd_create(args)
    elif cmd == "join":
        cmd_join(args)
    elif cmd == "state":
        cmd_state(args)
    elif cmd == "wait":
        cmd_wait(args)
    elif cmd == "ready":
        cmd_simple_post(args, "ready", {"ready": not args.off})
    elif cmd == "start":
        cmd_simple_post(args, "start", {})
    elif cmd == "add-bot":
        cmd_simple_post(args, "bots", {})
    elif cmd == "remove-bot":
        session_path = Path(args.session)
        session = load_session(session_path)
        url = f"{session['server']}/api/rooms/{session['roomCode']}/bots/{urllib.parse.quote(args.bot_id)}"
        status, data = http_json("DELETE", url, token=session["sessionToken"])
        if status != 200 or not data.get("ok"):
            raise SystemExit(f"移除 AI 失败 (HTTP {status}): {data.get('error', data)}")
        update_session_snapshot(session_path, session, data)
        print_state_summary(data, as_json=args.json)
    elif cmd == "settings":
        cmd_simple_post(args, "settings", {"mode": args.mode, "extraTurnOnTrio": args.extra_turn})
    elif cmd == "reveal":
        cmd_reveal(args)
    elif cmd == "confirm":
        cmd_simple_post(args, "confirm", {})
    elif cmd == "lobby":
        cmd_simple_post(args, "lobby", {})
    elif cmd == "emote":
        cmd_simple_post(args, "emote", {"emote": args.emote})
    elif cmd == "autoplay":
        cmd_autoplay(args)


if __name__ == "__main__":
    main()
