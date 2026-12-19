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
    if __import__("os").environ.get("GITHUB_REF","").endswith("/addisreel-v1500-studio"):
        adb("shell","wm","size","720x1600")
        launch("studio")
        wait_node("Upload movie")
        capture("dashboard")
        tap("Films")
        wait_node("My productions")
        tap("Letters from Addis")
        wait_node("Upload multiple episodes")
        tap("Release plan & attachments")
        wait_node("Release plan")
        tap("Upload")
        wait_node("New production")
        tap("Insights")
        wait_node("Audience insights")
        tap("Audience")
        wait_node("Community")
        adb("shell","input","swipe","360","1200","360","360","350")
        time.sleep(1)
        capture("discussion")
        wait_node("Reply")
        tap("Reply")
        wait_node("Post")
        adb("shell","input","keyevent","4")
        time.sleep(1)
        tap("Studio")
        adb("shell","input","swipe","360","1230","360","450","350")
        time.sleep(1)
        tap("Publishing calendar")
        adb("shell","input","swipe","360","1200","360","720","350")
        time.sleep(1)
        wait_node("Request a release")
        tap("Request a release")
        wait_node("Send request")
        adb("shell","input","keyevent","4")
        time.sleep(1)
        tap("Creator account")
        wait_node("Customize Studio")
        tap("Creator tools")
        wait_node("Set up authenticator")
        capture("security")
        tap("Earnings")
        wait_node("Withdrawals")
        tap("AI drafts")
        wait_node("Creative assistant")
        adb("shell","wm","size","640x1280")
        adb("shell","settings","put","system","font_scale","1.3")
        time.sleep(2)
        capture("compact")
        assert PKG not in adb("logcat","-d","-b","crash")
        raise SystemExit(0)
    launch("fresh")
    wait_node("Create account")
    capture("fresh-onboarding")
    tap("አማርኛ")
    wait_node("የእኛ ታሪኮች")
    tap("English")
    for i in range(4):
        tap("Next")
        capture("slide-"+str(i+2))
    wait_node("Ready for episode one?")
    for i in range(4):
        tap("Back")
    wait_node("Stories from home.")
    tap("Create account")
    wait_node("Send verification code")
    capture("signup")
    # A signed upgrade is tested separately. Isolate the local migration with a 11.1.0 snapshot.
    tap("Continue as guest")
    wait_node("Home")
    time.sleep(2)
    capture("initial-home")
    initial=(OUT/"initial-home.xml").read_text()
    assert 'content-desc="Menu"' not in initial and 'content-desc="Subtitle language"' not in initial
    def button_bounds(label):
        for n in ET.fromstring(initial).iter("node"):
            if n.get("content-desc")==label or (n.get("clickable")=="true" and any(child.get("text")==label for child in n.iter())):
                return [int(x) for x in re.findall(r"\d+",n.get("bounds"))]
        raise AssertionError("Missing button "+label)
    if "Next title" in initial:
        play=button_bounds("Play")
        assert play[3]<=button_bounds("Home")[1] and play[3]-play[1]>=90, "Play clipped"
        adb("shell","wm","size","720x1600")
        time.sleep(3)
        capture("cinema-home")
        # Capture live poster motion during a single deliberate slow drag.
        frames=OUT/"motion"
        frames.mkdir(exist_ok=True)
        def sample():
            (frames/f"{time.monotonic_ns()}.png").write_bytes(adb("exec-out","screencap","-p",binary=True))
        sample()
        swipe=subprocess.Popen(["adb","shell","input","swipe","540","450","245","450","1800"])
        while swipe.poll() is None:
            sample()
        sample()
        time.sleep(.8)
        capture("swipe-settled")
        adb("shell","wm","size","720x1440")
    adb("shell","am","force-stop",PKG)
    adb("shell","svc","wifi","disable")
    adb("shell","svc","data","disable")
    # Synthetic guest-only cache, never written into the app or any remote service.
    now=int(adb("shell","date","+%s").strip())*1000
    title="አብረን እናርጅ"
    rows=json.dumps([dict(id="fixture-one",title=title,genre="Drama",description="Offline QA",episodes=7)],ensure_ascii=False)
    seed_pref("addisreel_library",f'<map><string name="published_catalog_v1">{rows}</string><long name="published_catalog_at_v1" value="{now}"/><string name="viewing_history">{title}</string><int name="episode_{title}" value="3"/></map>')
    seed_pref("addisreel_playback",'<map><long name="position_fixture-one_episode_3" value="16000"/><long name="duration_fixture-one_episode_3" value="61000"/></map>')
    time.sleep(3)
    launch("legacy-snapshot")
    wait_node("Home")
    capture("offline-upgrade")
    prior=adb("shell","run-as",PKG,"cat","shared_prefs/cinema_profile_guest.xml")
    assert 'position_fixture-one_episode_3' in prior and '16000' in prior, "Previous playback timestamp missing"
    wait_node("Movie details")
    tap("Movie details")
    wait_node("Close story details")
    capture("story-details")
    tap("Close story details")
    # Exercise the stacked carousel with seven offline titles, separately from live capture.
    adb("shell","am","force-stop",PKG)
    cards=[dict(id="cinema-"+suffix,title="Title "+suffix,genre="Drama",description="Offline carousel test",episodes=7,free_episodes=3) for suffix in ("one","two","three","four","five","six","seven")]
    seed_pref("addisreel_library",f'<map><string name="published_catalog_v1">{json.dumps(cards)}</string><long name="published_catalog_at_v1" value="{now}"/></map>')
    launch("carousel")
    wait_node("Next title")
    capture("seven-titles")
    def active_title():
        return [n.get("text") for n in tree()[1].iter("node") if n.get("text","").startswith("Title ")][-1]
    first_title=active_title()
    for attempt in range(6):
        time.sleep(1)
        if active_title()!=first_title: break
    else: raise AssertionError("Idle carousel did not advance")
    capture("automatic-advance")
    tap("Next title")
    tap("Previous title")
    adb("shell","input","swipe","560","450","120","450","340")
    time.sleep(1)
    capture("after-swipe")
    for i in range(3):
        launch("return-" + str(i))
        wait_node("Home")
    capture("returning-home")
    for tab in ("Discover", "Premium", "Profile", "Home"):
        tap(tab)
        if tab=="Profile":
            wait_node("Notifications")
            wait_node("Viewing history")
            tap("Notifications")
            adb("shell","input","keyevent","4")
            time.sleep(1)
            wait_node("My profile")
            adb("shell","input","swipe","350","1080","350","240","410")
            time.sleep(1)
            capture("profile-actions")
            wait_node("Administrator sign in")
            wait_node("Check for updates")
            assert "Creator applications" not in tree()[0]
    for width, height, theme in [(412,892,"no"),(360,800,"yes")]:
        adb("shell", "wm", "size", f"{width}x{height}")
        adb("shell", "wm", "density", "160")
        adb("shell", "cmd", "uimode", "night",theme)
        adb("shell","am","force-stop",PKG)
        seed_pref("addisreel_appearance",'<map><string name="theme">System</string></map>')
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
    for tab in ("Profile","Premium","Discover","Home"):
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
    print(adb("logcat","-d","-b","crash")[-3200:])
    print([s[:245] for s in adb("logcat","-d","ActivityTaskManager:I","ActivityManager:I","AndroidRuntime:E","*:S").splitlines() if PKG in s and "http" not in s][-16:])
    print([s[:200] for s in adb("shell","dumpsys","activity","activities").splitlines() if "mResumedActivity" in s or "topResumedActivity" in s])
    raise
finally:
    (OUT / "startup-timings.json").write_text(json.dumps({"samples": timings, "returning_median_ms": statistics.median([t["activity_total_ms"] for t in timings if t["case"].startswith("return-")]) if any(t["case"].startswith("return-") for t in timings) else None, "scope": "ADB activity launch timing, not fully interactive latency or physical phone benchmark"}, indent=2))
    for args in [("shell","svc","wifi","enable"),("shell","svc","data","enable"),("shell","cmd","uimode","night","no"),("shell","wm","size","reset"),("shell","wm","density","reset"),("shell","settings","put","system","font_scale","1.0")]:
        try:
            adb(*args)
        except Exception:
            pass

