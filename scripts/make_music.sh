#!/usr/bin/env bash
# 用 ffmpeg 合成一批带标签和封面的测试歌曲，不使用任何受版权保护的音乐。
# 用法：make_music.sh <音乐目录> <单独用来上传的文件>
set -euo pipefail
OUT=$1
UPLOAD=$2
TMP=$(mktemp -d)

# 参数：输出文件 歌名 歌手 专辑 曲目号 流派 年份 频率 颜色1 颜色2 秒数
song() {
  mkdir -p "$(dirname "$1")"
  ffmpeg -nostdin -loglevel error -y -f lavfi -i "gradients=s=800x800:c0=$9:c1=${10}:x0=0:y0=0:x1=800:y1=800:nb_colors=2:d=1:speed=0.00001" -frames:v 1 "$TMP/cover.jpg"
  ffmpeg -nostdin -loglevel error -y \
    -f lavfi -i "sine=frequency=$8:duration=${11}" -f lavfi -i "sine=frequency=$(( $8 * 3 / 2 )):duration=${11}" -i "$TMP/cover.jpg" \
    -filter_complex "[0][1]amix=inputs=2,tremolo=f=2:d=0.6[a]" -map "[a]" -map 2:v -c:a libmp3lame -b:a 128k -c:v mjpeg -disposition:v attached_pic -id3v2_version 3 \
    -metadata title="$2" -metadata artist="$3" -metadata album_artist="$3" -metadata album="$4" -metadata track="$5" -metadata genre="$6" -metadata date="$7" "$1"
}

song "$OUT/林间/清晨集/01 晨光.mp3"     "晨光"     "林间"     "清晨集"     1 "民谣" 2024 262 0xFFB36B 0xF2546B 60
song "$OUT/林间/清晨集/02 露水.mp3"     "露水"     "林间"     "清晨集"     2 "民谣" 2024 294 0xFFB36B 0xF2546B 45
song "$OUT/林间/清晨集/03 山路.mp3"     "山路"     "林间"     "清晨集"     3 "民谣" 2024 330 0xFFB36B 0xF2546B 45
song "$OUT/南风站/海边来信/01 海.mp3"   "海"       "南风站"   "海边来信"   1 "流行" 2022 349 0x2BB3C0 0x24409A 45
song "$OUT/南风站/海边来信/02 灯塔.mp3" "灯塔"     "南风站"   "海边来信"   2 "流行" 2022 392 0x2BB3C0 0x24409A 45
song "$OUT/夜行电台/零点/01 暗涌.mp3"   "暗涌"     "夜行电台" "零点"       1 "电子" 2025 220 0x6B3FA0 0x14122B 45
song "$OUT/夜行电台/零点/02 霓虹.mp3"   "霓虹"     "夜行电台" "零点"       2 "电子" 2025 247 0x6B3FA0 0x14122B 45
song "$OUT/夜行电台/零点/03 末班车.mp3" "末班车"   "夜行电台" "零点"       3 "电子" 2025 196 0x6B3FA0 0x14122B 45
song "$OUT/Paper Kites Club/Slow Letters/01 Slow Letters.mp3" "Slow Letters, Long Winters and Everything We Never Said" "Paper Kites Club" "Slow Letters" 1 "Indie" 2021 440 0xB9C77A 0x3F6B4F 45
song "$UPLOAD" "掌心的温度" "上传者" "手机里的歌" 1 "流行" 2026 311 0xF7C948 0xE05A47 30

cat > "$OUT/林间/清晨集/01 晨光.lrc" <<'E'
[00:00.00]第一缕光落在窗台上
[00:04.00]风把昨夜的梦轻轻合上
[00:08.00]我沿着没有名字的小路
[00:12.00]慢慢走向有你的地方
[00:16.00]鸟声很近 云很远
[00:20.00]日子像一首没写完的歌
[00:24.00]而你是最先响起的那段
[00:30.00]晨光 晨光
[00:34.00]请照在每一个醒来的人身上
E
find "$OUT" -type f | sort
