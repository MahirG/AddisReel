"""Debug-only emulator checks; no real accounts, credentials or purchase actions."""
import base64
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
    return subprocess.check_output(["adb", *args], timeout=30, text=not binary)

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

def seed_pref(name, xml):
    seed = OUT / (name+".xml")
    seed.write_text(xml)
    adb("shell","run-as",PKG,"mkdir","-p","shared_prefs")
    assert name.replace("_","").isalnum()
    xml="""<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"""+xml+"\n"
    payload=base64.b64encode(xml.encode()).decode("ascii")
    # exec-in does not wait for the remote command to finish. Use a synchronous shell.
    adb("shell",f"run-as {PKG} sh -c 'echo {payload} | base64 -d > shared_prefs/{name}.xml'")
    stored=adb("shell","run-as",PKG,"cat","shared_prefs/"+name+".xml").strip()
    assert stored==xml.strip(), (name,len(stored),len(xml),stored[:60])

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
    adb("shell","svc","wifi","disable")
    adb("shell","svc","data","disable")
    launch("player")
    wait_node("Open comments")
    capture("player")
    tap("Like episode")
    wait_node("Unlike episode")
    tap("Save story")
    wait_node("Remove saved story")
    tap("Open comments")
    wait_node("Selam")
    capture("comments")
    def write(text):
        _,root=tree()
        n=next(x for x in root.iter('node') if x.get('class')=='android.widget.EditText')
        x,y,u,v=map(int,re.findall(r"\d+",n.get("bounds")))
        adb("shell","input","tap",str((x+u)//2),str((y+v)//2))
        time.sleep(1)
        adb("shell","input","text",text)
        tap("Post comment")
    write("FirstPost")
    wait_node("FirstPost")
    tap("Close comments")
    tap("Open comments")
    wait_node("FirstPost")
    write("RetryMe")
    wait_node("Not sent")
    tap("Retry")
    time.sleep(7)
    raw,_=tree()
    assert raw.count('text="RetryMe"')==1 and 'Not sent' not in raw
    capture("confirmed")
    tap("Close comments")
    tap("Playback settings")
    capture("settings")
    assert "et.addisreel.app" not in adb("logcat","-b","crash","-d")
    print("PASS: player actions, comment dismiss, reopen, failure and retry")
except Exception:
    try:
        capture("failure")
    finally:
        print(adb("logcat","-b","crash","-d")[-2000:])
    raise
