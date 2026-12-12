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
    wait_node(guest)
    tap(guest)
    wait_node("Home")
    time.sleep(4)
    capture(label+"-before")
    lines=[]
    for n in range(3):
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
        adb("install","-r","stable/app-release.apk")
        evaluate("baseline","Skip")
        adb("uninstall",PKG)
        adb("install","-r",APK)
        evaluate("candidate","Continue as guest")
        adb("shell","pm","clear",PKG)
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
        assert not re.search(r"Process:\s*"+re.escape(PKG)+r"[, ]",adb("logcat","-d","-b","crash")), "App crashed"
    except Exception:
        try:
            capture("failed-ui")
        except Exception:
            pass
        raise

if sys.argv[-1]=="compare":
    compare()
    sys.exit(0)

try:
    adb("install", "-r", APK)
    adb("shell", "pm", "clear", PKG)
    adb("logcat", "-c")
    # Avoid Android's first-use, full-screen gesture lesson obscuring our immersive intro.
    adb("shell","settings","put","secure","immersive_mode_confirmations","confirmed")
    adb("shell","settings","put","global","heads_up_notifications_enabled","0")
    adb("shell","wm","dismiss-keyguard")
    adb("shell","wm","size","720x1440")
    adb("shell","wm","density","320")
    launch("fresh")
    wait_node("Create account")
    capture("fresh-onboarding")
    tap("Create account")
    wait_node("Send verification code")
    capture("signup")
    adb("shell","am","force-stop",PKG)
    adb("uninstall",PKG)
    adb("install","-r","stable/app-release.apk")
    launch("prior-install")
    wait_node("Skip")
    tap("Skip")
    wait_node("Home")
    for i in range(3):
        launch("baseline-"+str(i))
        wait_node("Home")
    adb("shell","am","force-stop",PKG)
    adb("install","-r",APK)
    launch("upgraded")
    wait_node("Home")
    capture("upgrade")
    if "Dismiss update panel" in (OUT/"upgrade.xml").read_text():
        tap("Dismiss update panel")
    wait_node("Movie details")
    if "Movie details" in tree()[0]:
        tap("Movie details")
        wait_node("Close story details")
        capture("story-details")
        tap("Close story details")
    for i in range(3):
        launch("return-" + str(i))
        wait_node("Home")
    capture("returning-home")
    for tab in ("Discover", "My List", "Profile", "Home"):
        tap(tab)
    for width, height, theme in [(412,892,"no"),(360,800,"yes")]:
        adb("shell", "wm", "size", f"{width}x{height}")
        adb("shell", "wm", "density", "160")
        adb("shell", "cmd", "uimode", "night",theme)
        adb("shell","am","force-stop",PKG)
        launch(f"home-{width}")
        wait_node("Home")
        time.sleep(2)
        capture(f"home-{width}")
    adb("shell","svc","wifi","disable")
    adb("shell","svc","data","disable")
    adb("shell", "wm", "size", "320x720")
    adb("shell", "wm", "density", "160")
    adb("shell", "settings", "put", "system", "font_scale", "1.5")
    launch("compact")
    wait_node("Home")
    capture("compact-large-text")
    for tab in ("Profile","My List","Discover","Home"):
        tap(tab)
    adb("shell","svc","wifi","enable")
    adb("shell","svc","data","enable")
    time.sleep(8)
    capture("reconnected")
    crash = adb("logcat", "-d", "-b", "crash")
    (OUT / "crash-log.txt").write_text(crash)
    assert not re.search(r"Process:\s*" + re.escape(PKG) + r"[, ]", crash), "AddisReel crashed"
except Exception:
    try:
        (OUT/"failure.xml").write_text(tree()[0])
        (OUT/"failure.png").write_bytes(adb("exec-out","screencap","-p",binary=True))
    except Exception:
        pass
    print([s for s in adb("shell","dumpsys","window").splitlines() if "mCurrentFocus" in s])
    print(adb("logcat","-d","-b","crash")[-3600:])
    raise
finally:
    (OUT / "startup-timings.json").write_text(json.dumps({"samples": timings, "returning_median_ms": statistics.median([t["activity_total_ms"] for t in timings if t["case"].startswith("return-")]) if any(t["case"].startswith("return-") for t in timings) else None, "scope": "ADB activity launch timing, not fully interactive latency or physical phone benchmark"}, indent=2))
    for args in [("shell","svc","wifi","enable"),("shell","svc","data","enable"),("shell","cmd","uimode","night","no"),("shell","wm","size","reset"),("shell","wm","density","reset"),("shell","settings","put","system","font_scale","1.0")]:
        try:
            adb(*args)
        except Exception:
            pass
