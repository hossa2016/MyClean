set -x
PK=com.hossa.limpiafotos; mkdir -p salida
adb shell cmd uimode night yes
adb shell settings put system screen_off_timeout 1800000
for d in DCIM Android/media Download; do adb shell mkdir -p /sdcard/$d; done
adb push m/DCIM/. /sdcard/DCIM/ > /dev/null; adb push m/Android/media/. /sdcard/Android/media/ > /dev/null; adb push m/Download/. /sdcard/Download/ > /dev/null
adb shell content call --uri content://media --method scan_volume --arg external_primary
sleep 8
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell appops set $PK MANAGE_EXTERNAL_STORAGE allow
adb shell appops set $PK GET_USAGE_STATS allow
adb logcat -c
adb shell am instrument -w $PK.test/androidx.test.runner.AndroidJUnitRunner | tee salida/resultado.txt
adb pull /sdcard/Android/data/$PK/files/capturas/. salida/ || true
adb shell run-as $PK cat files/huellas.txt > salida/huellas.txt
adb shell content query --uri content://media/external/images/media --projection _id:_display_name > salida/ids.txt
adb shell content query --uri content://media/external/video/media --projection _display_name:_size:width:height:duration:datetaken > salida/videos.txt
adb logcat -d '*:E' | grep -A25 -E "FATAL|$PK" | tail -150 > salida/errores.txt
true
