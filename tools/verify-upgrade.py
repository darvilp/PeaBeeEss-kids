"""Exercise the signed v1.3.0 updater on the workflow's disposable Android TV."""

import hashlib
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

APP = "dev.peabeeess.tv"
BASE_SHA256 = "465eb250656b1c48004f71143621c916d48c93048dd4a4fefb54664e77a2107d"
VERSION = os.environ["TARGET_VERSION"]
DIGEST = os.environ["TARGET_SHA256"]
if not re.fullmatch(r"\d+\.\d+\.\d+", VERSION) or not re.fullmatch("[a-f0-9]{64}", DIGEST):
    raise ValueError("Expected a stable version and a lowercase SHA-256 digest")


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=60)


def shell(command):
    return adb("shell", command).decode().strip()


def keys(*codes):
    shell("; ".join(f"input keyevent {code}; sleep 0.42" for code in codes))


def screen(pattern, seconds=35):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            xml = shell("uiautomator dump /sdcard/ui.xml >/dev/null && cat /sdcard/ui.xml")
            nodes = [node.attrib for node in ET.fromstring(xml).iter("node")]
        except (ET.ParseError, subprocess.CalledProcessError):
            time.sleep(1)
            continue
        text = " | ".join(" ".join((n["text"] or n["content-desc"]).split()) for n in nodes)
        if re.search(pattern, text, re.I):
            return nodes, text
        time.sleep(1)
    raise RuntimeError(f"Missing TV control or message: {pattern}")


def tap(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node["bounds"]))
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
    time.sleep(1.5)


def select(prefix):
    nodes, _ = screen(re.escape(prefix))
    target, = [n for n in nodes if n["package"] == APP and n["text"].strip().startswith(prefix)]
    tap(target)


def settings():
    shell(f"am start -W -S -a android.intent.action.MAIN "
          f"-c android.intent.category.LEANBACK_LAUNCHER -n {APP}/.MainActivity")
    nodes, _ = screen("Home.*Browse.*Search.*My Library.*Settings", 60)
    time.sleep(2)
    tap(next(n for n in nodes if n["package"] == APP and n["content-desc"] == "Settings"))
    screen("Autoplay")


def update_controls():
    keys(*([20] * 16))
    _, text = screen("Check for updates|Download v|Install v")
    if "Remove private GitHub access" in text:
        raise RuntimeError("Unexpected private access on the test TV")
    return text


def download():
    if "Check for updates" in update_controls():
        select("Check for updates")
    screen(re.escape("Download v" + VERSION))
    print("Public update discovered", VERSION)
    select("Download v" + VERSION)
    screen(re.escape("Install v" + VERSION), 90)
    print("Updater verified the download")


def installer_control(nodes, *labels):
    return next(n for n in nodes if "packageinstaller" in n["package"].lower()
                and n["text"].strip().lower() in labels)


def install():
    for _ in range(2):
        select("Install v" + VERSION)
        time.sleep(3)
        nodes, text = screen("PeaBeeEss Kids")
        if any("settings" in n["package"].lower() for n in nodes):
            # Allow only this app on the disposable emulator, via Android's own UI.
            tap(next(n for n in nodes if n["text"] == "PeaBeeEss Kids"
                     and "settings" in n["package"].lower()))
            screen("Allowed")
            keys(4)
            _, text = screen(".+")
            if "Install v" + VERSION not in text:
                # Some TV images return to the launcher after the permission prompt.
                settings()
                download()
            continue
        print("Confirming PeaBeeEss Kids in the Android installer")
        tap(installer_control(nodes, "update", "install"))
        break
    nodes, _ = screen("PeaBeeEss Kids.*App installed.*DONE", 75)
    tap(installer_control(nodes, "done"))
    keys(3)
    time.sleep(2)


def verify(version, digest):
    package = shell(f"dumpsys package {APP}")
    if "versionName=" + version not in package.split() or re.search(r"flags=\[.*DEBUGGABLE", package):
        raise RuntimeError(f"Expected non-debuggable v{version}")
    path = shell(f"pm path {APP}").split(":", 1)[1]
    actual = hashlib.sha256(adb("exec-out", "cat", path)).hexdigest()
    print("Installed", version, actual)
    if digest != actual:
        raise RuntimeError("Installed APK differs from the GitHub release")


if __name__ == "__main__":
    if adb("emu", "avd", "name").splitlines()[0] != b"testTV":
        raise RuntimeError("This test is for the disposable testTV emulator only")
    verify("1.3.0", BASE_SHA256)
    settings()
    screen("Autoplay[^|]*On")
    select("Autoplay")
    screen("Autoplay[^|]*Off")
    download()
    install()
    verify(VERSION, DIGEST)
    settings()
    screen("Autoplay[^|]*Off")
    print("Autoplay preference survived the upgrade")
    update_controls()
    select("Check for updates")
    screen("up to date")
    print("PASS anonymous upgrade, relaunch and up-to-date check")
