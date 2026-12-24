#!/usr/bin/env python3
import subprocess, time
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True).stdout
adb("install", "v1.apk"); adb("shell", "am", "start", "-W", "-n", "com.anodomino.lifemino/.MainActivity"); time.sleep(3)
open("out/screen.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
info = adb("shell", "getprop ro.product.model; getprop ro.build.version.release; wm size; wm density")
open("out/info.txt", "w").write(info); print(info)
