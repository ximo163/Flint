#!/usr/bin/env bash
# 在已启动的模拟器上跑端到端测试，截图和日志放到 ./shots。CI 专用。
set -uo pipefail
FAILED=
mkdir -p shots
run() { # 日志名 其余参数交给 instrument
  adb shell am instrument -w "${@:2}" app.flint.debug.test/androidx.test.runner.AndroidJUnitRunner | tee "shots/$1.txt"
  grep -q '^OK (' "shots/$1.txt" || FAILED=1
}

adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
# 模拟器自带的桌面偶尔卡死，系统弹窗会挡住被测界面
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure show_ime_with_hard_keyboard 0
adb install -g app/build/outputs/apk/debug/app-debug.apk
adb install -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
run debug

# 从服务端核对：手机上的操作真的生效了
URL=http://127.0.0.1:4533
TOKEN=$(curl -fsS "$URL/auth/login" -d '{"username":"admin","password":"flint123"}' | jq -r .token)
api() { curl -fsS -H "X-ND-Authorization: Bearer $TOKEN" "$URL/api/$1"; }
check() { # 说明 实际 期望
  if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1：得到 $2，应为 $3"; FAILED=1; fi
}
{
  check "改名后收藏还在" "$(api 'song?title=晨光（改名）' | jq '[.[] | select(.starred)] | length')" 1
  check "移动并改名文件后，还是原来那首歌" "$(api 'song?title=晨光（改名）' | jq -r '.[0].path')" "精选/晨光 精选版.mp3"
  check "歌词文件跟着歌走" "$(curl -fsS -G -H "X-ND-Authorization: Bearer $TOKEN" "$URL/api/files" -d libraryId=1 --data-urlencode 'path=精选' | jq -c '[.entries[].name]')" '["晨光 精选版.lrc","晨光 精选版.mp3"]'
  check "删掉的文件夹恢复到原处" "$(curl -fsS -G -H "X-ND-Authorization: Bearer $TOKEN" "$URL/api/files" -d libraryId=1 --data-urlencode 'path=Paper Kites Club/Slow Letters' | jq '.entries | length')" 1
  check "标签跟着歌走" "$(curl -fsS -G -H "X-ND-Authorization: Bearer $TOKEN" "$URL/api/label/songs" --data-urlencode 'name=跑步' | jq -r '.[0].title')" "晨光（改名）"
  check "重复上传只有一份" "$(api 'song?title=掌心' | jq length)" 1
  check "上传进了个人库" "$(api mylibrary | jq '[.[] | select(.mine)] | length')" 1
  check "回收站清空了" "$(api trash | jq length)" 0
  check "标记存到了服务器" "$(api verdict | jq -c '[.[] | [.song.title, .verdict]] | sort')" '[["末班车","disliked"],["灯塔","tired"]]'
  check "试听不算播放" "$(api 'playstats/songs?kind=skipped' | jq '.[] | select(.song.title == "末班车") | .plays')" 6
  check "手机上报了跳过" "$(api playstats | jq '.skips > 10')" true
} | tee shots/server-check.txt
grep -q FAIL shots/server-check.txt && FAILED=1

# 压缩过的 release 包再走一遍，防止混淆把功能弄坏。服务端数据还是上一轮的，所以只挑不改数据的几项
adb install -g app/build/outputs/apk/release/app-release.apk
run release -e pkg app.flint -e class "app.flint.FlowTest#a_登录,app.flint.FlowTest#b_播放,app.flint.FlowTest#h_分析"

adb pull /sdcard/Android/data/app.flint.debug/files/. shots/ || true
adb logcat -d > shots/logcat.txt || true
grep "FlowTest: 界面缓存过期" shots/logcat.txt || echo "没有出现界面缓存过期"
cp server.log shots/ || true
test -z "$FAILED"
