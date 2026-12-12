"""Debug-only emulator checks; no real accounts, credentials or purchase actions."""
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
APK = "app/build/outputs/apk/debug/app-debug.apk"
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
                if node.get("package") == PKG and node.get("content-desc") == label:
                    return node
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(1)
    raise AssertionError("Navigation accessibility node missing: " + label)

def capture(label):
    raw, root = tree()
    assert any(n.get("package") == PKG for n in root.iter("node")), label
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

try:
    adb("install", "-r", APK)
    adb("shell", "pm", "clear", PKG)
    adb("logcat", "-c")
    launch("fresh")
    time.sleep(3)
    capture("fresh-onboarding")
    # Seed only onboarding completion in the isolated debug app to make
    # subsequent startup samples repeatable; this is NOT an auth bypass.
    adb("shell", "am", "force-stop", PKG)
    seed = OUT / "onboarding-fixture.xml"
    seed.write_text('<?xml version="1.0" encoding="utf-8"?><map><boolean name="onboarding_complete" value="true"/><boolean name="intro_seen" value="true"/></map>')
    adb("push", str(seed), "/data/local/tmp/diamond-onboarding.xml")
    adb("shell", "chmod", "644", "/data/local/tmp/diamond-onboarding.xml")
    adb("shell", "run-as", PKG, "mkdir", "-p", "shared_prefs")
    adb("shell", "run-as", PKG, "cp", "/data/local/tmp/diamond-onboarding.xml", "shared_prefs/addisreel_origin_v1.xml")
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
        launch(f"home-{width}")
        wait_node("Home")
        time.sleep(2)
        capture(f"home-{width}")
    adb("shell", "wm", "size", "320x720")
    adb("shell", "wm", "density", "160")
    adb("shell", "settings", "put", "system", "font_scale", "1.5")
    launch("compact")
    wait_node("Home")
    capture("compact-large-text")
    for tab in ("Profile","My List","Discover","Home"):
        tap(tab)
    crash = adb("logcat", "-d", "-b", "crash")
    (OUT / "crash-log.txt").write_text(crash)
    assert not re.search(r"Process:\s*" + re.escape(PKG) + r"[, ]", crash), "AddisReel crashed"
finally:
    (OUT / "startup-timings.json").write_text(json.dumps({"samples": timings, "returning_median_ms": statistics.median([t["activity_total_ms"] for t in timings if t["case"].startswith("return-")]) if any(t["case"].startswith("return-") for t in timings) else None, "scope": "ADB activity launch timing, not fully interactive latency or physical phone benchmark"}, indent=2))
    for args in [("shell","cmd","uimode","night","no"),("shell","wm","size","reset"),("shell","wm","density","reset"),("shell","settings","put","system","font_scale","1.0")]:
        try:
            adb(*args)
        except Exception:
            pass
