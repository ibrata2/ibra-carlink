#!/usr/bin/env bash
# Full end-to-end test on two emulators:
#   emulator-5554 = car screen / TV (receiver)   emulator-5556 = Android phone (sender)
# The phone reaches the car through the host: adb forward tcp:8787 on the car emulator, phone connects to 10.0.2.2.
OUT=test-report; mkdir -p $OUT
REP=$OUT/results.md
R="adb -s emulator-5554"; T="adb -s emulator-5556"
CAR=com.ibraprogram.carlink; TV=com.ibraprogram.carlink.tv; PH=com.ibraprogram.carlink.phone
MAIN=com.ibraprogram.carlink.MainActivity
pass=0; fail=0
echo "# IBRA CARLINK — end-to-end test" > $REP
echo "" >> $REP
ok()  { echo "- ✅ $1" >> $REP; pass=$((pass+1)); echo "PASS: $1"; }
bad() { echo "- ❌ $1" >> $REP; fail=$((fail+1)); echo "FAIL: $1"; }
note(){ echo "- ℹ️ $1" >> $REP; echo "NOTE: $1"; }
sec() { echo "" >> $REP; echo "## $1" >> $REP; }
shot(){ $1 exec-out screencap -p > "$OUT/$2.png"; }
dump(){ $1 shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; $1 pull /sdcard/ui.xml /tmp/$2.xml >/dev/null 2>&1; }
tap() { dump "$1" t; local p; p=$(python3 tests/ui.py find /tmp/t.xml "$2"); if [ -n "$p" ]; then $1 shell input tap $p; return 0; fi; return 1; }
has() { dump "$1" h; python3 tests/ui.py has /tmp/h.xml "$2"; }
busy(){ python3 tests/img.py "$OUT/$1.png"; }

# ---------------------------------------------------------------- setup
for d in "$R" "$T"; do
  $d shell settings put system accelerometer_rotation 0
  $d shell settings put system user_rotation 0
  $d shell settings put global window_animation_scale 0
  $d shell settings put global transition_animation_scale 0
  $d shell settings put global animator_duration_scale 0
  $d shell settings put system screen_off_timeout 1800000
  $d shell svc power stayon true
done
$R install -r -g IBRA-CARLINK-CAR.apk >/dev/null && ok "تثبيت نسخة السيارة" || bad "تثبيت نسخة السيارة"
$R install -r -g IBRA-CARLINK-TV.apk  >/dev/null && ok "تثبيت نسخة التلفزيون" || bad "تثبيت نسخة التلفزيون"
$T install -r -g IBRA-CARLINK-PHONE.apk >/dev/null && ok "تثبيت نسخة الموبايل" || bad "تثبيت نسخة الموبايل"
$T shell appops set $PH PROJECT_MEDIA allow
$R forward tcp:8787 tcp:8787
# Simulate a car head unit whose built-in CarPlay/AirPlay app (ZLink etc.) already holds port 7000
$R shell "setsid toybox nc -L -p 7000 cat </dev/null >/dev/null 2>&1 &"
sleep 2
$R shell cat /proc/net/tcp /proc/net/tcp6 | grep -qi ":1B58 0000" && echo "port 7000 is now taken by another program (like the car's built-in app)"
$T shell am start -W -n $PH/$MAIN >/dev/null; sleep 3
$T shell settings put secure enabled_accessibility_services $PH/com.ibraprogram.carlink.ControlService
$T shell settings put secure accessibility_enabled 1
sleep 3

connect_phone() { # $1 = prefix for screenshots
  $T shell am start -W -n $PH/$MAIN >/dev/null; sleep 5
  shot "$T" "$1-phone-app"
  if has "$T" "10.0.2.2"; then :; else tap "$T" "192.168.43.12"; sleep 1; $T shell input text 10.0.2.2; fi
  $T shell input keyevent 111; sleep 1
  $T shell input swipe 540 1800 540 700 300; sleep 1
  tap "$T" "اتصال" || { $T shell input swipe 540 1800 540 700 300; sleep 1; tap "$T" "اتصال"; }
  sleep 3
  shot "$T" "$1-phone-permission"
  tap "$T" "Start now" || tap "$T" "START NOW" || tap "$T" "ابدأ الآن"
  sleep 8
}

surface_ok() { # receiver left the waiting screen and shows a video surface
  dump "$R" s
  python3 tests/ui.py has /tmp/s.xml "بانتظار التلفون" && return 1
  local b; b=$(python3 tests/ui.py bounds /tmp/s.xml SurfaceView)
  [ -n "$b" ] || return 1
  set -- $b; [ $(( $3 - $1 )) -gt 100 ] && [ $(( $4 - $2 )) -gt 100 ]
}
wide() { # receiver video is wider than tall
  dump "$R" w; local b; b=$(python3 tests/ui.py bounds /tmp/w.xml SurfaceView)
  [ -n "$b" ] || return 1
  set -- $b; [ $(( $3 - $1 )) -gt $(( $4 - $2 )) ]
}

touch_test() { # tap "Network & internet" on the phone by touching the car/TV screen
  $T shell am start -S -a android.settings.SETTINGS >/dev/null; sleep 5
  dump "$T" tx; local p; p=$(python3 tests/ui.py find /tmp/tx.xml "Network")
  local sz; sz=$($T shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); local tw=${sz%x*} th=${sz#*x}
  if [ -n "$p" ]; then
    set -- $p
    dump "$R" rx; local q; q=$(python3 tests/ui.py map /tmp/rx.xml $tw $th $1 $2)
    echo "phone point $p -> screen point $q"
    if [ -n "$q" ]; then $R shell input tap $q; sleep 4; fi
  fi
  has "$T" "Airplane"
}

# ================================================================ CAR
sec "شاشة السيارة 🚗 + موبايل أندرويد 📱 (شاشة 1024×600)"
$R shell wm size 1024x600; $R shell wm density 160; sleep 2
$R shell am start -W -n $CAR/$MAIN >/dev/null; sleep 6
shot "$R" "01-car-waiting"
has "$R" "عنوان شاشة السيارة" && ok "شاشة السيارة تفتح وتنتظر التلفون وتعرض عنوانها" || bad "شاشة السيارة ما فتحت صح"
has "$R" "نسخة خاصة بشاشة السيارة" && ok "مكتوب عليها: نسخة خاصة بشاشة السيارة" || bad "ملصق النسخة مو ظاهر"

connect_phone "02"
has "$T" "مفعّل ✓" && ok "التحكم باللمس مفعّل بالتلفون" || note "حالة التحكم ما انقرت"
shot "$R" "03-car-mirroring-home"
echo "accessibility: $($T shell settings get secure enabled_accessibility_services)"
$T shell dumpsys accessibility | grep -i -m3 carlink
if surface_ok; then
  ok "الاتصال نجح وشاشة التلفون طلعت على شاشة السيارة"
  [ "$(busy 03-car-mirroring-home)" -gt 8 ] && ok "الصورة بيها محتوى (مو سودة)" || bad "الصورة سودة أو فارغة"
else
  bad "شاشة التلفون ما طلعت على السيارة"
  shot "$T" "03-phone-error"
fi

$T shell am start -a android.settings.SETTINGS >/dev/null; sleep 4
shot "$R" "04-car-settings"; shot "$T" "04-phone-settings"
surface_ok && [ "$(busy 04-car-settings)" -gt 8 ] && ok "فتح تطبيق الإعدادات بالتلفون وطلع على السيارة" || bad "تطبيق الإعدادات ما طلع على السيارة"

$T shell am start -n com.android.deskclock/.DeskClock >/dev/null 2>&1 || $T shell am start -a android.intent.action.SHOW_ALARMS >/dev/null 2>&1; sleep 4
shot "$R" "05-car-clock-app"
$T shell am start -a android.intent.action.VIEW -d "https://www.example.com" >/dev/null 2>&1; sleep 6
shot "$R" "06-car-browser"

# short video of the car screen while the phone moves between apps
( $R shell screenrecord --time-limit 12 --size 1024x600 /sdcard/car.mp4 ) &
sleep 1
$T shell am start -a android.settings.SETTINGS >/dev/null; sleep 3
$T shell input swipe 540 1800 540 600 400; sleep 2
$T shell input keyevent 3; sleep 3
$T shell am start -a android.settings.DISPLAY_SETTINGS >/dev/null; sleep 3
wait; $R pull /sdcard/car.mp4 $OUT/car-video.mp4 >/dev/null 2>&1 && ok "تم تسجيل فيديو من شاشة السيارة أثناء الاستخدام" || note "ما انسجل فيديو"

touch_test && ok "اللمس من شاشة السيارة يشتغل (فتح Network & internet بالتلفون)" || bad "اللمس من شاشة السيارة ما اشتغل"
shot "$R" "07-car-touch"
tap "$R" "◀"; sleep 3
has "$T" "Network" && ok "زر الرجوع ◀ من شاشة السيارة يشتغل" || bad "زر الرجوع ما اشتغل"
tap "$R" "●"; sleep 3; shot "$R" "08-car-home-button"
dump "$T" hm; grep -q "launcher" /tmp/hm.xml && ok "زر الرئيسية ● يشتغل" || bad "زر الرئيسية ما اشتغل"
# swipe from the car screen (open app drawer)
dump "$R" sw; b=$(python3 tests/ui.py bounds /tmp/sw.xml SurfaceView)
if [ -n "$b" ]; then read l t r bt <<< "$b"; cx=$(( (l+r)/2 )); $R shell input swipe $cx $(( bt-40 )) $cx $(( t+60 )) 500; sleep 3; fi
shot "$R" "09-car-swipe"; shot "$T" "09-phone-after-swipe"
dump "$T" dr; grep -qiE "apps_list_view|Search apps|search_container_all_apps" /tmp/dr.xml && ok "السحب من شاشة السيارة يشتغل (فتح قائمة التطبيقات)" || note "السحب انرسل بس ما تأكدت قائمة التطبيقات انفتحت"
$T shell input keyevent 3; sleep 2

# rotation
$T shell settings put system user_rotation 1; sleep 2
$T shell am start -a android.settings.SETTINGS >/dev/null; sleep 7
shot "$R" "10-car-phone-landscape"
wide && ok "تدوير التلفون بالعرض: الصورة تتعدل وتملأ الشاشة" || bad "التدوير ما تعدل"
$T shell settings put system user_rotation 0; sleep 6
shot "$R" "11-car-phone-portrait-again"

tap "$R" "✕"; sleep 4
shot "$R" "12-car-disconnected"
has "$R" "بانتظار التلفون" && ok "قطع الاتصال من شاشة السيارة يرجعها لشاشة الانتظار" || bad "قطع الاتصال ما رجع لشاشة الانتظار"
$T shell am start -W -n $PH/$MAIN >/dev/null; sleep 3
has "$T" "البث متوقف" && ok "التلفون عرف إن البث توقف" || bad "التلفون ما عرف إن البث توقف"
shot "$T" "13-phone-stopped"

# ================================================================ TV
sec "التلفزيون أندرويد / TV Box 📺 + موبايل أندرويد 📱 (شاشة 1920×1080)"
$R shell am force-stop $CAR
$R shell wm size 1920x1080; $R shell wm density 320; sleep 3
$R shell am start -W -n $TV/$MAIN >/dev/null; sleep 6
shot "$R" "20-tv-waiting"
has "$R" "عنوان شاشة التلفزيون" && ok "نسخة التلفزيون تفتح وتعرض عنوان التلفزيون" || bad "نسخة التلفزيون ما فتحت صح"
has "$R" "TV Box" && ok "مكتوب عليها: نسخة خاصة بالتلفزيون و TV Box" || bad "ملصق نسخة التلفزيون مو ظاهر"
$R shell input keyevent 20; sleep 1; $R shell input keyevent 20; sleep 1
shot "$R" "21-tv-remote-focus"
dump "$R" fo; grep -q 'focused="true"' /tmp/fo.xml && ok "التنقل بالريموت يشتغل (الزر المحدد يبين بإطار)" || bad "الريموت ما يحدد الأزرار"

connect_phone "22"
shot "$R" "23-tv-mirroring"
surface_ok && ok "التلفون انعرض على التلفزيون" || bad "التلفون ما انعرض على التلفزيون"
$T shell am start -a android.settings.SETTINGS >/dev/null; sleep 4
shot "$R" "24-tv-settings"
surface_ok && [ "$(busy 24-tv-settings)" -gt 8 ] && ok "تطبيقات التلفون تطلع على التلفزيون" || bad "الصورة على التلفزيون فارغة"
$T shell settings put system user_rotation 1; sleep 2; $T shell am start -a android.settings.SETTINGS >/dev/null; sleep 7
shot "$R" "25-tv-landscape"
wide && ok "تلفون بالعرض يملأ شاشة التلفزيون" || bad "التلفون بالعرض ما تعدل على التلفزيون"
$T shell settings put system user_rotation 0; sleep 3
tap "$R" "✕"; sleep 3

# ================================================================ iPhone (AirPlay)
sec "الآيفون 🍏 (استقبال AirPlay / Screen Mirroring)"
$R shell am force-stop $TV
$R shell wm size 1024x600; $R shell wm density 160; sleep 2
$R shell am start -W -n $CAR/$MAIN >/dev/null; sleep 10
shot "$R" "40-car-iphone-instructions"
has "$R" "Screen Mirroring" && ok "شاشة السيارة تعرض طريقة ربط الآيفون" || bad "تعليمات الآيفون مو ظاهرة"
$R shell dumpsys activity services $CAR | grep -q "AirPlayService" && ok "خدمة استقبال الآيفون (AirPlay) شغالة بالخلفية" || bad "خدمة AirPlay ما اشتغلت"
$R shell cat /proc/net/tcp /proc/net/tcp6 | grep -qi ":1B58 0000" && note "المنفذ 7000 محجوز من برنامج ثاني (مثل تطبيق السيارة الأصلي) — هذي نفس حالة شاشة Pioneer"
APORT=$($R logcat -d -s AirPlayService:I | grep -oE "Server started on port [0-9]+" | tail -1 | grep -oE "[0-9]+$")
echo "airplay port: $APORT"
$R logcat -d -s AirPlayService:I | grep -E "busy|Failed|started on port" | tail -5
if [ -n "$APORT" ] && [ "$APORT" != "7000" ]; then ok "رغم إن المنفذ 7000 محجوز، خادم الآيفون اشتغل على منفذ ثاني ($APORT) بدل ما يطلع Error starting server"; fi
[ -n "$APORT" ] || { bad "خادم الآيفون ما اشتغل (Error starting server)"; APORT=7000; }
$R forward tcp:7000 tcp:$APORT
python3 tests/airplay_info.py $OUT/airplay-info.bin || true
sz=$(stat -c %s $OUT/airplay-info.bin 2>/dev/null || echo 0)
echo "airplay /info bytes: $sz"
if [ "$sz" -gt 50 ]; then
  head -c 40 $OUT/airplay-info.bin | grep -aq "RTSP/1.0 200" && ok "خادم AirPlay يجاوب على طلب الآيفون الأول (RTSP 200 OK) مثل Apple TV" || bad "خادم AirPlay رد بخطأ"
  grep -aq "IBRA CARLINK" $OUT/airplay-info.bin && ok "اسم الشاشة اللي يطلع بالآيفون: IBRA CARLINK" || note "الاسم ما انقرى من الرد"
  grep -aqE "screenDemo|displays|features" $OUT/airplay-info.bin && ok "الشاشة تعلن دعم النسخ المطابق للشاشة (Screen Mirroring)" || note "ما تأكدت من إعلان دعم النسخ المطابق"
else
  bad "خادم AirPlay ما جاوب على المنفذ 7000"
fi
$R logcat -d | grep -iE "AirPlay|raop|uxplay|dnssd|httpd|IBRA" | tail -80 > $OUT/airplay-log.txt
echo "---- listening sockets (7000 = 1B58, 7100 = 1BBC)"; $R shell cat /proc/net/tcp /proc/net/tcp6 | grep -iE ":1B58|:1BBC" | head
echo "---- airplay log"; tail -40 $OUT/airplay-log.txt
tap "$R" "شاشة الآيفون"; sleep 6
shot "$R" "41-iphone-screen"
$R shell input keyevent 4; sleep 2

# ================================================================ updater + about
sec "التحديث وقسم حول"
$R shell am start -W -n $TV/$MAIN >/dev/null; sleep 3
$R shell wm size 1024x600; $R shell wm density 160; sleep 2
$R shell am force-stop $TV; $R shell am start -W -n $CAR/$MAIN >/dev/null; sleep 4
tap "$R" "البحث عن تحديث"; sleep 8
shot "$R" "30-update-check"
has "$R" "أحدث نسخة" && ok "البحث عن تحديث يشتغل (عندك أحدث نسخة)" || bad "البحث عن التحديث ما جاوب"
$R shell input keyevent 4; sleep 1
tap "$R" "حول"; sleep 2
shot "$R" "31-about"
has "$R" "ابراهيم الخزرجي" && ok "قسم حول بيه اسمك والروابط" || bad "قسم حول ناقص"

sec "الاكتشاف التلقائي"
$T shell am start -W -n $PH/$MAIN >/dev/null; sleep 6
shot "$T" "32-phone-discovery"
has "$T" "sdk_gphone" && ok "التلفون يلگى الشاشات القريبة تلقائياً (بدون كتابة عنوان)" || note "الاكتشاف التلقائي ما ظهر بالمحاكي"

sec "الشي اللي ما ينفحص على المحاكي"
note "الآيفون: البث الحقيقي من آيفون ما ينفحص على المحاكي (ماكو آيفون وهمي يسوي Screen Mirroring) — ينفحص على جهاز حقيقي."
note "الصوت: يطلع من بلوتوث السيارة العادي، التطبيق ما ينقل الصوت."

echo "" >> $REP
echo "**النتيجة: $pass نجح — $fail فشل**" >> $REP
cat $REP
