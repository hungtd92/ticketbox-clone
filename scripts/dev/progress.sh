#!/usr/bin/env bash
# Hiển thị tiến độ milestone từ IMPLEMENTATION_PLAN.md
# Dùng: scripts/dev/progress.sh [đường-dẫn-plan]
PLAN="${1:-IMPLEMENTATION_PLAN.md}"
[ -f "$PLAN" ] || { echo "Không tìm thấy $PLAN"; exit 1; }

awk '
function flush() {
  if (id != "") {
    s = (sub_total > 0) ? sprintf("%d/%d", sub_done, sub_total) : "-"
    printf "  [%s] %-5s %5s  %s\n", st, id, s, title
  }
  id = ""
}
/^## Phase/ { flush(); section = "phase"; print ""; print $0; next }
/^## Câu hỏi mở/ { flush(); section = "q"; next }
/^## / { flush(); section = "other"; next }
# Dòng milestone: "### [x] M0.1 ...", "### [ ] D1 ..." hoặc "- [ ] M5.1 ..."
/^(### |- )\[.\] (M[0-9]+\.[0-9]+[a-z]?|D[0-9]+) / {
  flush()
  line = $0
  sub(/^(### |- )\[/, "", line)
  st = substr(line, 1, 1)
  sub(/^.\] /, "", line)
  id = line; sub(/ .*/, "", id)
  title = line; sub(/^[^ ]+ +/, "", title)
  sub_total = 0; sub_done = 0
  total++; cnt[st]++
  if (st == "~" && current == "") current = id
  if (st == " " && first_todo == "") first_todo = id
  if (st == "!") blocked = blocked " " id
  next
}
# Việc con trong milestone
id != "" && /^- \[.\] / { sub_total++; if ($0 ~ /^- \[x\]/) sub_done++; next }
section == "q" && /^- ./ { q++; questions = questions "\n    " $0 }
END {
  flush()
  printf "\n=== Tổng %d milestone | xong %d | đang làm %d | bị chặn %d | chưa làm %d ===\n", total, cnt["x"], cnt["~"], cnt["!"], cnt[" "]
  if (current != "")         printf ">> Đang làm  : %s\n", current
  else if (first_todo != "") printf ">> Tiếp theo : %s\n", first_todo
  else                       print  ">> Đã xong tất cả milestone."
  if (blocked != "")         printf ">> Bị chặn/hoãn:%s\n", blocked
  if (q > 0)                 printf ">> Câu hỏi mở (%d):%s\n", q, questions
}
' "$PLAN"
