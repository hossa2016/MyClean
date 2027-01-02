set -x
PK=com.hossa.limpiafotos; mkdir -p salida
adb shell cmd uimode night yes
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb push m /data/local/tmp/ > /dev/null
for i in 1 2 3 4 5 6 7 8 9 10; do
  sleep 6
  adb shell 'cp -rp /data/local/tmp/m/DCIM /data/local/tmp/m/Download /sdcard/ && mkdir -p /sdcard/Android/media && cp -r /data/local/tmp/m/Android/media/com.whatsapp /sdcard/Android/media/ && echo copiado' | grep copiado && break
done
adb shell rm -rf /data/local/tmp/m
adb shell 'find /sdcard/DCIM /sdcard/Download /sdcard/Android/media -type f | wc -l'
adb shell content call --uri content://media --method scan_volume --arg external_primary
sleep 8
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell appops set $PK MANAGE_EXTERNAL_STORAGE allow
adb shell settings put global heads_up_notifications_enabled 0
adb shell appops set $PK GET_USAGE_STATS allow
# Como el teléfono de Hernán: pantalla más angosta y letra grande.
adb shell wm density 457
adb shell settings put system font_scale 1.6
adb shell settings put global animator_duration_scale 1
sleep 3
adb logcat -c
adb shell am instrument -w ${SOLO:+-e solo "$SOLO"} $PK.test/androidx.test.runner.AndroidJUnitRunner | tee salida/resultado.txt
adb pull /sdcard/Android/data/$PK/files/capturas/. salida/ || true
adb shell "ls -l /sdcard/DCIM/Camera/ | grep editada" > salida/editada.txt
for f in $(adb shell "ls /sdcard/DCIM/Camera/ | grep editada" | tr -d "\r"); do adb pull "/sdcard/DCIM/Camera/$f" salida/final_editada.jpg; done
adb pull "/sdcard/Download/Iris/." salida/
adb pull "/sdcard/Pictures/Iris/." salida/
adb pull /sdcard/DCIM/Camera/viaje_recortado.mp4 salida/
# Los videos hechos con fotos, revisados con una herramienta que no es de Android.
adb pull "/sdcard/Movies/Iris/." salida/
adb shell "ls -la /sdcard/Movies/Iris/" > salida/videos_fotos.txt
for f in salida/Video*.mp4; do
  echo "== $f"; ffprobe -v error -show_entries stream=codec_type,codec_name,width,height,nb_frames,duration:stream_side_data=rotation:format=duration,size -of compact "$f"
  ffmpeg -hide_banner -i "$f" -vn -af volumedetect -f null - 2>&1 | grep -E "mean_volume|max_volume"
done >> salida/videos_fotos.txt 2>&1
adb pull /sdcard/DCIM/Camera/viaje_foto.jpg salida/
adb shell run-as $PK ls -l files/privada > salida/cofre.txt
adb shell run-as $PK cat files/huellas.txt > salida/huellas.txt
adb shell content query --uri content://media/external/images/media --projection _id:_display_name > salida/ids.txt
adb shell content query --uri content://media/external/video/media --projection _display_name:_size:width:height:duration:datetaken > salida/videos.txt
adb logcat -d '*:E' | grep -A25 -E "FATAL|$PK" | tail -150 > salida/errores.txt

if [ -n "$SOLO" ]; then : > salida/errores_final.txt; echo "#### FALLOS"; cat salida/fallos.txt; cat salida/privada.txt; exit 0; fi

# ---- La versión final, instalada encima: debe conservar la carpeta privada y no fallar al estar reducida.
adb logcat -c
adb install -r -g app/build/outputs/apk/release/app-release.apk | tee salida/final.txt
adb shell appops set $PK MANAGE_EXTERNAL_STORAGE allow
adb shell appops set $PK GET_USAGE_STATS allow
python3 pruebas/final.py 2>&1 | tee -a salida/final.txt
adb shell run-as $PK ls 2>&1 | head -2 | tee -a salida/final.txt
adb logcat -d '*:E' | grep -A25 -E "FATAL" | tail -80 > salida/errores_final.txt
set +x; echo "#### FALLOS"; cat salida/fallos.txt; echo; echo "#### NOTAS"; cat salida/privada.txt salida/videos_fotos.txt; echo "#### FIN"
true
