#!/usr/bin/env bash
# T7/Z10 · retire 闸门回滚演练（一键恢复 0.9.0 行为 → 复验 → 恢复退役态）。
# 用法：bash docs/t7-rollback-drill.sh [monitoring]
# 前提：hub 已部署含 retire 机制的代码（hub-slim 合入 main 之后）；launchd 服务名 cn.weiekko.dock-hub。
# 纪律：本脚本只动 hub.yaml 的 retire: 段与 kickstart 重启，不碰其它配置；全程留痕到 stdout。
set -euo pipefail

GROUP="${1:-monitoring}"
HUB_YAML="$HOME/.config/dock-hub/hub.yaml"
SERVICE="cn.weiekko.dock-hub"
TS="$(date '+%F %T')"

say() { printf '[drill %s] %s\n' "$TS" "$*"; }
HUB_TOKEN="$(/Users/weiekko/dock/hub/.venv/bin/python -c "import yaml;print(yaml.safe_load(open('$HUB_YAML'))['token'])" 2>/dev/null || true)

yaml_set_retire() { # $1=组名 $2=true/false —— 幂等写 retire.$1（python yaml 无额外依赖版：直接文本编辑）
  python3 - "$HUB_YAML" "$1" "$2" <<'PY'
import re, sys
path, group, value = sys.argv[1], sys.argv[2], sys.argv[3]
text = open(path, encoding="utf-8").read()
line = f"  {group}: {value}"
if re.search(rf"^retire:\s*$", text, re.M):
    if re.search(rf"^  {group}: (true|false)\s*$", text, re.M):
        text = re.sub(rf"^  {group}: (true|false)\s*$", line, text, count=1, flags=re.M)
    else:
        text = re.sub(r"^retire:\s*$", f"retire:\n{line}", text, count=1, flags=re.M)
else:
    text = text.rstrip("\n") + f"\n\n# T7/Z10 回滚演练写入\nretire:\n{line}\n"
open(path, "w", encoding="utf-8").write(text)
print(f"hub.yaml retire.{group} -> {value}")
PY
}

kickstart() {
  launchctl kickstart -k "gui/501/${SERVICE}"
  sleep 6
}

probe() { # $1=path $2=期望 http 码 $3=描述
  local code=""
  code=$(curl -s --noproxy '*' -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:17890$1" ${HUB_TOKEN:+-H "Authorization: Bearer ${HUB_TOKEN}"})
  if [ "$code" = "$2" ]; then say "✅ $3（$1 → $code）"; return 0; fi
  say "❌ $3（$1 → $code，期望 $2）"; return 1
}

say "== 演练开始：组=$GROUP =="
say "-- 第 1 步：翻回 false（一键恢复 0.9.0 行为）"
yaml_set_retire "$GROUP" false
kickstart
probe /health 200 "health 活着"
case "$GROUP" in
  monitoring)
    probe /metrics 200 "回滚后 /metrics 恢复 200"
    ;;
  *) say "（组 $GROUP 的回滚探针未定制，只验 health）" ;;
esac

say "-- 第 2 步：重新翻 true（恢复退役态）"
yaml_set_retire "$GROUP" true
kickstart
probe /health 200 "health 仍活着"
case "$GROUP" in
  monitoring)
    probe /metrics 404 "退役态 /metrics 404 retired"
    ;;
esac

say "== 演练完成：恢复退役态，记录见 stdout =="
