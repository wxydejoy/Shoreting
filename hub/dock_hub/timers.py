"""看得见的倒计时（F9）：番茄钟与正计时的状态板。

companion 负责到点开口，这里只管「现在走到哪了」——snapshot 每次来问，
按 monotonic 现算剩余秒数，不存绝对时刻之外的任何东西。
"""

from __future__ import annotations

import threading
import time
from typing import Any, Callable

ChangeHook = Callable[[bool], None]
"""倒计时起与停的钩子（F17 灯光氛围用）。True = 开始计时，False = 收了。"""


class TimerBoard:
    """一个倒计时 + 一个正计时。倒计时到点由 companion 清掉。"""

    def __init__(self, on_change: ChangeHook | None = None) -> None:
        self._lock = threading.Lock()
        self._ends_at: float | None = None
        self._total: int = 0
        self._label: str = "计时"
        self._stop_started: float | None = None
        self._stop_label: str = "正计时"
        self._on_change = on_change

    def _fire(self, running: bool) -> None:
        hook = self._on_change
        if hook is None:
            return
        try:
            hook(running)
        except Exception:  # noqa: BLE001 - 钩子挂了不能连累计时本身
            pass

    def arm(self, seconds: int, label: str = "计时") -> None:
        fresh = False
        with self._lock:
            fresh = self._ends_at is None
            self._ends_at = time.monotonic() + max(1, int(seconds))
            self._total = max(1, int(seconds))
            self._label = (label or "计时").strip() or "计时"
        if fresh:
            # 重复 arm 不再触发：专注中加个时不算状态翻转
            self._fire(True)

    def clear(self) -> None:
        had = False
        with self._lock:
            had = self._ends_at is not None
            self._ends_at = None
            self._total = 0
        if had:
            self._fire(False)

    def start_stopwatch(self, label: str = "正计时") -> None:
        with self._lock:
            self._stop_started = time.monotonic()
            self._stop_label = (label or "正计时").strip() or "正计时"

    def stop_stopwatch(self) -> int | None:
        """停表并返回计了多少秒；没在计就返回 None。"""
        with self._lock:
            if self._stop_started is None:
                return None
            elapsed = int(time.monotonic() - self._stop_started)
            self._stop_started = None
            return elapsed

    def snapshot(self) -> dict[str, Any] | None:
        now = time.monotonic()
        with self._lock:
            if self._ends_at is not None:
                left = max(0, int(round(self._ends_at - now)))
                return {
                    "mode": "timer",
                    "label": self._label,
                    "total_sec": self._total,
                    "seconds_left": left,
                }
            if self._stop_started is not None:
                return {
                    "mode": "stopwatch",
                    "label": self._stop_label,
                    "seconds": int(now - self._stop_started),
                }
            return None


def speak_stopwatch_result(seconds: int) -> str:
    """停表时她说的话：25 分钟以下说分钟，再长带小时。"""
    if seconds < 60:
        return f"记了 {seconds} 秒。"
    minutes = round(seconds / 60)
    if minutes < 60:
        return f"记了 {minutes} 分钟。"
    hours = minutes // 60
    rest = minutes % 60
    if rest == 0:
        return f"记了 {hours} 个小时。"
    return f"记了 {hours} 小时 {rest} 分钟。"
