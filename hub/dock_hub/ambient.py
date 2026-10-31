"""灯光氛围（F17）：专注的时候，灯自己换成专注的样子。

番茄钟跑起来（F9 的倒计时），桌上的灯带降到专注亮度、换成专注色；到点或
中途取消，再换回它本来的样子。游戏那半个「氛围」不用另做——开黑场景
（focus.on）本来就能带 color/brightness，用户配了就生效。

规矩：
- 边沿触发：连续两次「开」只动一次手，别把灯来回调；
- 恢复的是「进专注前那一刻」的状态，不是配置里的默认——人家自己调过的
  灯不该被她抹掉；
- 灯不在线就跳过，不重试：氛围是锦上添花，不能变成一条故障链。
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Callable

from dock_hub.ledstrip import hex_to_rgb


@dataclass
class AmbientState:
    """一个灯被记住的「本来样子」。color 拿不到就 None，恢复时不动颜色。"""

    raw: int | None = None
    color: str | None = None


class AmbientLight:
    """专注色的进与出。apply 由外面注入（service 里落成真正的 HTTP）。"""

    def __init__(
        self,
        color: str,
        brightness: int,
        *,
        apply: Callable[[str, dict[str, Any]], None],
        read: Callable[[str], AmbientState] | None = None,
        targets: list[str] | None = None,
    ) -> None:
        self._rgb = hex_to_rgb(color)
        self._brightness = max(1, min(100, int(brightness)))
        self._apply = apply
        self._read = read or (lambda device_id: AmbientState())
        self._targets = list(targets or [])
        self._saved: dict[str, AmbientState] = {}
        self._focused = False

    @property
    def focused(self) -> bool:
        return self._focused

    def set_targets(self, targets: list[str]) -> None:
        self._targets = list(targets)

    def _enter(self, device_id: str) -> None:
        state = self._read(device_id)
        self._saved[device_id] = state
        fields: dict[str, Any] = {"brightness": self._brightness}
        fields["color_r"], fields["color_g"], fields["color_b"] = self._rgb
        self._apply(device_id, fields)

    def _exit(self, device_id: str) -> None:
        state = self._saved.pop(device_id, None)
        if state is None:
            return
        fields: dict[str, Any] = {}
        if state.raw is not None:
            fields["brightness"] = max(1, round(state.raw * 100 / 255)) if state.raw > 0 else 0
        if state.color:
            fields["color_r"], fields["color_g"], fields["color_b"] = hex_to_rgb(state.color)
        if not fields:
            return
        self._apply(device_id, fields)

    def set_focused(self, focused: bool) -> list[str]:
        """边沿触发。返回这回动了手的灯，日志好写。"""
        if focused == self._focused:
            return []
        self._focused = focused
        touched: list[str] = []
        for device_id in self._targets:
            try:
                if focused:
                    self._enter(device_id)
                else:
                    self._exit(device_id)
            except Exception:  # noqa: BLE001 - 一盏灯挂了不连累其余
                continue
            touched.append(device_id)
        if not focused:
            self._saved.clear()
        return touched
