#!/usr/bin/env bash
# 启动真实的服务端，灌入测试歌曲和几周的播放记录。CI 专用。
# 用法：ci_server.sh <navidrome 程序> <音乐目录>
set -euo pipefail
BIN=$1
MUSIC=$2
chmod +x "$BIN"
mkdir -p nd-data
export ND_MUSICFOLDER=$(realpath "$MUSIC") ND_DATAFOLDER=$(realpath nd-data) ND_DEVAUTOCREATEADMINPASSWORD=flint123
export ND_ENABLEINSIGHTSCOLLECTOR=false ND_LOGLEVEL=info ND_ADDRESS=0.0.0.0 ND_AUTHREQUESTLIMIT=0
nohup "$BIN" > server.log 2>&1 &

URL=http://127.0.0.1:4533
for _ in $(seq 60); do curl -fs "$URL/ping" >/dev/null && break; sleep 1; done
TOKEN=$(curl -fsS "$URL/auth/login" -d '{"username":"admin","password":"flint123"}' | jq -r .token)
api() { curl -fsS -H "X-ND-Authorization: Bearer $TOKEN" "$URL/api/$1" "${@:2}"; }

want=$(find "$MUSIC" -name '*.mp3' | wc -l)
for _ in $(seq 60); do [ "$(api 'song?missing=false&_end=0' | jq length)" = "$want" ] && break; sleep 1; done
test "$(api 'song?missing=false&_end=0' | jq length)" = "$want"

# 一段有起伏的收听历史：有反复听的，有总被跳过的，也有听了很多遍、最近才开始切的（灯塔）
api 'song?_end=0' | jq --argjson now "$(date +%s)" '
  (map({key: .title, value: .id}) | from_entries) as $id
  | def play($title; $day; $hour; $ms; $flag): {id: "\($title)-\($day)-\($hour)", songId: $id[$title],
      startedAt: ((($now - $day * 86400) / 86400 | floor) * 86400 + $hour * 3600) * 1000, playedMs: $ms} + $flag;
  {client: "Flint", events: (
    [range(1; 28) | select(. % 3 != 0) | play("晨光"; .; 1; 60000; {ended: true})]
    + [range(1; 28; 2) | play("海"; .; 12; 45000; {ended: true})]
    + [range(1; 26; 2) | play("灯塔"; .; 13; 45000; {ended: true})]
    + [range(2; 20; 4) | play("暗涌"; .; 14; 9000; {skipped: true})]
    + [range(1; 24; 5) | play("末班车"; .; 15; 7000; {skipped: true})]
    + [range(17; 20) | play("灯塔"; 1; .; 6000; {skipped: true})]
    + [play("霓虹"; 2; 11; 20000; {}), play("霓虹"; 9; 11; 15000; {})])}' > events.json
api playevent -X POST -d @events.json
api playstats | jq -c '{plays, completions, skips, counts}'
