#!/usr/bin/env bash
set -euo pipefail
mkdir -p qa-results
AVD=MusMusikQA
mode=${1:-run}
boot() {
  local snapshot=${1:-cold}
  local audio_driver=${2:-pa}
  local opts=(-audio "$audio_driver" -no-window -no-boot-anim -gpu swiftshader_indirect -memory 3072 -cores 2 -no-metrics)
  if [[ "$snapshot" == clean ]]; then
    opts+=(-snapshot clean_boot -no-snapshot-save)
  else
    opts+=(-no-snapshot-load -no-snapshot-save)
  fi
  QEMU_AUDIO_DRV="$audio_driver" QEMU_ALSA_DAC_DEV=default QEMU_ALSA_ADC_DEV=default nohup emulator -avd "$AVD" -accel on "${opts[@]}" > qa-results/emulator.log 2>&1 &
  local pid=$!
  echo "$pid" > qa-results/emulator.pid
  if ! timeout 180 adb wait-for-device; then kill "$pid" || true; return 1; fi
  for ((i=0;i<60;i++)); do
    if ! kill -0 "$pid" 2>/dev/null; then tail -30 qa-results/emulator.log; return 1; fi
    if [[ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] &&
       timeout 10 adb shell service check package 2>/dev/null | grep -q 'Service package: found' &&
       timeout 10 adb shell cmd package list packages android 2>/dev/null | grep -q 'package:android'; then
      adb shell wm size 720x1280
      adb shell wm density 240
      adb shell input keyevent 82
      adb shell getprop ro.product.cpu.abilist | tee qa-results/abi.txt
      grep -q arm64-v8a qa-results/abi.txt
      return
    fi
    sleep 3
  done
  kill "$pid" || true
  return 1
}
if [[ ! -f "$HOME/.android/avd/$AVD.ini" ]]; then
  mkdir -p "$HOME/.android/avd/$AVD.avd"
  cat > "$HOME/.android/avd/$AVD.ini" <<EOF
avd.ini.encoding=UTF-8
path=$HOME/.android/avd/$AVD.avd
path.rel=avd/$AVD.avd
target=android-30
EOF
  cat > "$HOME/.android/avd/$AVD.avd/config.ini" <<'EOF'
AvdId=MusMusikQA
avd.ini.displayname=MusMusikQA
avd.ini.encoding=UTF-8
abi.type=x86_64
disk.dataPartition.size=3G
hw.cpu.arch=x86_64
hw.cpu.ncore=2
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
hw.keyboard=yes
hw.lcd.density=240
hw.lcd.height=1280
hw.lcd.width=720
hw.ramSize=3072
hw.audioInput=yes
hw.audioOutput=yes
image.sysdir.1=system-images/android-30/google_apis/x86_64/
tag.display=Google APIs
tag.id=google_apis
PlayStore.enabled=false
skin.dynamic=yes
EOF
fi
if [[ "$mode" == snapshot ]]; then
  boot cold
  # Snapshot only a clean Android installation, before installing or adding test data.
  if timeout 60 adb emu avd snapshot save clean_boot | tee qa-results/snapshot.txt && grep -q 'OK' qa-results/snapshot.txt; then
    adb emu kill || true
    sleep 5
    echo "saved=true" >> "$GITHUB_OUTPUT"
  else
    adb emu kill || true
    sleep 3
    echo "saved=false" >> "$GITHUB_OUTPUT"
  fi
else
  if [[ -d "$HOME/.android/avd/$AVD.avd/snapshots/clean_boot" ]] && boot clean; then
    echo "Quick Boot: clean snapshot restored"
  else
    adb emu kill >/dev/null 2>&1 || true
    sleep 2
    boot cold
  fi
  if grep -Fq "Could not init \`pa' audio driver" qa-results/emulator.log; then
    cp qa-results/emulator.log qa-results/emulator-pulse-failed.log
    adb emu kill || true
    sleep 3
    echo "Pulse backend failed; retry via ALSA-to-Pulse virtual default"
    boot cold alsa
  fi
fi
