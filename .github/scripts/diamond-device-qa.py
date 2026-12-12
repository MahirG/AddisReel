"""Signed build emulator checks; no real accounts, credentials or purchase actions."""
import json
import pathlib
import re
import statistics
import subprocess
import time
import xml.etree.ElementTree as ET

PKG = "et.addisreel.app"
OUT = pathlib.Path("diamond-qa")
OUT.mkdir(exist_ok=True)
APK = "candidate/app-release.apk"
timings = []

def adb(*args, binary=False):
    return subprocess.check_output(["adb", *args], timeout=90, text=not binary)

def launch(label):
    adb("shell", "am", "force-stop", PKG)
    result = adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity")
    assert "Status: ok" in result, result
    (OUT / (label + "-launch.txt")).write_text(result)
    timing = re.search(r"TotalTime:\s*(\d+)", result)
    if timing:
        timings.append({"case": label, "activity_total_ms": int(timing.group(1))})

def tree():
    adb("shell", "uiautomator", "dump", "/sdcard/diamond.xml")
    raw = adb("shell", "cat", "/sdcard/diamond.xml")
    return raw, ET.fromstring(raw)

def wait_node(label):
    for _ in range(12):
        try:
            _, root = tree()
            for node in root.iter("node"):
                if node.get("package") == PKG and label in (node.get("content-desc"),node.get("text")):
                    return node
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    raise AssertionError("Navigation accessibility node missing: " + label)

def capture(label):
    for attempt in range(8):
        raw, root = tree()
        if any(n.get("package") == PKG for n in root.iter("node")):
            break
        time.sleep(1)
    else:
        raise AssertionError("App window missing at " + label)
    (OUT / (label + ".xml")).write_text(raw)
    png = adb("exec-out", "screencap", "-p", binary=True)
    assert png.startswith(b"\x89PNG\r\n\x1a\n") and len(png) > 1024
    (OUT / (label + ".png")).write_bytes(png)
    assert adb("shell", "pidof", PKG).strip(), "App process missing"

def tap(label):
    node = wait_node(label)
    x1,y1,x2,y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(1)
    capture(("compact-" if timings and timings[-1]["case"]=="compact" else "")+"nav-" + label.lower().replace(" ", "-"))

def evaluate(label, guest):
    launch(label)
    wait_node("Home")
    time.sleep(4)
    capture(label+"-before")
    lines=[]
    for n in range(2):
        adb("shell","dumpsys","gfxinfo",PKG,"reset")
        for y1,y2 in ((1070,270),(1080,280),(270,1070),(270,1070)):
            adb("shell","input","swipe","415",str(y1),"415",str(y2),"450")
            time.sleep(.65)
        gfx=adb("shell","dumpsys","gfxinfo",PKG)
        mem=adb("shell","dumpsys","meminfo",PKG)
        lines.append([s.strip() for s in (gfx+"\n"+mem).splitlines() if re.match(r"^\s*(Janky frames:|Total frames rendered:|50th percentile:|90th percentile:|95th percentile:|TOTAL PSS:)",s)])
        (OUT/(label+"-samples.json")).write_text(json.dumps(lines,indent=2))
        if n==0:
            capture(label+"-after")
    print(label,lines)

import sys

def compare():
    try:
        adb("logcat","-c")
        adb("shell","settings","put","secure","immersive_mode_confirmations","confirmed")
        adb("shell","settings","put","secure","show_ime_with_hard_keyboard","1")
        adb("shell","settings","put","global","heads_up_notifications_enabled","0")
        adb("shell","wm","dismiss-keyguard")
        adb("shell","wm","size","720x1440")
        adb("shell","wm","density","320")
        adb("shell","cmd","overlay","enable-exclusive","--category","com.android.internal.systemui.navbar.gestural")
        time.sleep(1)
        (OUT/"mode.txt").write_text(adb("shell","settings","get","secure","navigation_mode"))
        adb("install","-r",APK)
        adb("shell","wm","size","640x1280")
        launch("keyboard")
        tap("Create account")
        tap("First name")
        adb("shell","input","text","Fana")
        time.sleep(.65)
        tap("Last name")
        adb("shell","input","text","Studio")
        time.sleep(.75)
        capture("editing")
        ime=adb("shell","dumpsys","input_method")
        if "mInputShown=true" in ime:
            adb("shell","input","keyevent","4")
            time.sleep(.7)
        capture("after-keyboard")
        assert "fanast" in tree()[0].lower(), "Cinema name missing"
        tap("Email")
        capture("email-keyboard")
        assert "mInputShown=true" in adb("shell","dumpsys","input_method"), "Soft keyboard not visible"
        adb("shell","input","keyevent","KEYCODE_BACK")
        time.sleep(1)
        tap("Continue as guest")
        wait_node("Home")
        adb("shell","wm","size","720x1440")
        time.sleep(2)
        evaluate("candidate",None)
        # Leave the foreground app normally before switching installed package versions.
        adb("shell","input","keyevent","KEYCODE_HOME")
        time.sleep(2)
        adb("shell","am","force-stop",PKG)
        adb("uninstall",PKG)
        time.sleep(3)
        adb("install","-r","stable/app-release.apk")
        time.sleep(2)
        launch("previous-onboarding")
        tap("Continue as guest")
        wait_node("Home")
        evaluate("baseline",None)
        assert not re.search(r"Process:\s*"+re.escape(PKG)+r"[, ]",adb("logcat","-d","-b","crash")), "App crashed"
    except Exception:
        try:
            capture("failed-ui")
        except Exception:
            pass
        raise

compare()
