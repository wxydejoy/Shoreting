"""守岸人对话原文。jsonl 写在 hub.yaml 同目录，不进 git。"""

from __future__ import annotations

import json
import sys
import threading
from datetime import datetime
from pathlib import Path
from typing import Any

MAX_TEXT = 4000
MAX_FILE_BYTES = 8 * 1024 * 1024
MAX_RETURN = 500


def chat_log_path(config_path: Path | None) -> Path | None:
    if config_path is None:
        return None
    return config_path.with_name("companion-chats.jsonl")


class ChatLog:
    def __init__(self, path: Path | None) -> None:
        self.path = path
        self._lock = threading.Lock()
        # F30 时间线：days() 的缓存，按文件变了没有来判断要不要重算
        self._days_stamp: tuple[int, int] | None = None
        self._days_cache: list[dict[str, Any]] | None = None

    def append(
        self,
        *,
        turn: str,
        user: str,
        reply: str,
        ms: int = 0,
        skills: list[dict[str, Any]] | None = None,
        error: str | None = None,
    ) -> None:
        if self.path is None:
            return
        record = {
            "ts": datetime.now().astimezone().isoformat(timespec="seconds"),
            "turn": str(turn or ""),
            "user": _clip(user),
            "reply": _clip(reply),
            "ms": max(0, int(ms)),
            "skills": list(skills or []),
            "error": _clip(error) if error else None,
        }
        line = json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n"
        with self._lock:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            with self.path.open("a", encoding="utf-8") as handle:
                handle.write(line)
            self._trim_unlocked()

    def list(
        self, *, limit: int = 200, query: str = "", day: str = ""
    ) -> list[dict[str, Any]]:
        if self.path is None or not self.path.is_file():
            return []
        cap = min(max(1, int(limit)), MAX_RETURN)
        needle = query.strip().lower()
        want_day = (day or "").strip()[:10]
        with self._lock:
            raw = self.path.read_text(encoding="utf-8", errors="replace")
        items: list[dict[str, Any]] = []
        for line in raw.splitlines():
            line = line.strip()
            if not line:
                continue
            try:
                obj = json.loads(line)
            except json.JSONDecodeError:
                continue
            if not isinstance(obj, dict):
                continue
            if want_day and not str(obj.get("ts") or "").startswith(want_day):
                continue
            if needle and needle not in f"{obj.get('user') or ''} {obj.get('reply') or ''}".lower():
                continue
            items.append(obj)
        return items[-cap:]

    def days(self) -> list[dict[str, Any]]:
        """F30 时间线：有原文的每一天和条数，按天升序。

        /chats 页每 4 秒刷一次，这里按（mtime, size）记仇——文件没变就直接
        还上次的账，不每次都把整个 jsonl 重新数一遍。
        """
        if self.path is None or not self.path.is_file():
            return []
        stat = self.path.stat()
        stamp = (stat.st_mtime_ns, stat.st_size)
        with self._lock:
            if self._days_stamp == stamp and self._days_cache is not None:
                return self._days_cache
        counts: dict[str, int] = {}
        with self._lock:
            raw = self.path.read_text(encoding="utf-8", errors="replace")
        for line in raw.splitlines():
            line = line.strip()
            if not line:
                continue
            try:
                obj = json.loads(line)
            except json.JSONDecodeError:
                continue
            ts = str((obj or {}).get("ts") or "")
            if len(ts) >= 10:
                counts[ts[:10]] = counts.get(ts[:10], 0) + 1
        days = [{"day": key, "count": counts[key]} for key in sorted(counts)]
        with self._lock:
            self._days_stamp = stamp
            self._days_cache = days
        return days

    def _trim_unlocked(self) -> None:
        if self.path is None or not self.path.is_file():
            return
        if self.path.stat().st_size <= MAX_FILE_BYTES:
            return
        lines = self.path.read_text(encoding="utf-8", errors="replace").splitlines()
        keep = lines[len(lines) // 5 :]
        self.path.write_text("\n".join(keep) + ("\n" if keep else ""), encoding="utf-8")


def _clip(value: str | None) -> str:
    text = str(value or "").strip()
    if len(text) <= MAX_TEXT:
        return text
    return text[: MAX_TEXT - 1] + "…"


def asset_page_html(name: str) -> bytes:
    if getattr(sys, "frozen", False) and hasattr(sys, "_MEIPASS"):
        bundled = Path(sys._MEIPASS) / name  # type: ignore[attr-defined]
        if bundled.is_file():
            return bundled.read_bytes()
    return (Path(__file__).resolve().parent / "assets" / name).read_bytes()


def chats_page_html() -> bytes:
    return asset_page_html("app.html")


def read_page_html() -> bytes:
    return asset_page_html("app.html")


def week_page_html() -> bytes:
    """F27 桌面周报页（独立小页，不走 app.html 那套三栏）。"""
    return asset_page_html("week.html")
