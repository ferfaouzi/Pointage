#!/usr/bin/env python3
"""Test de fumée sur émulateur : installation, premier démarrage, connexion, navigation dans les écrans.
Produit des captures d'écran dans smoke/ et échoue si l'application plante."""
import re, subprocess, sys, time, os, xml.etree.ElementTree as ET

PKG = "tn.smartrh.payroll2027"
OUT = "smoke"; os.makedirs(OUT, exist_ok=True)
step_no = 0

def adb(*a, check=True):
    return subprocess.run(["adb", *a], capture_output=True, text=True, check=check).stdout

def shot(name):
    global step_no; step_no += 1
    with open(f"{OUT}/{step_no:02d}_{name}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

def nodes():
    adb("shell", "rm", "-f", "/sdcard/ui.xml", check=False)
    r = subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True, text=True)
    xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
    try: return list(ET.fromstring(xml).iter("node"))
    except ET.ParseError:
        print("  [uiautomator] " + (r.stdout + r.stderr).strip()[:200]); return []

def texts():
    return [t for n in nodes() for t in (n.get("text"), n.get("content-desc")) if t]

def center(n):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
    return (x1 + x2) // 2, (y1 + y2) // 2

def find(text, timeout=20, contains=False):
    end = time.time() + timeout
    while time.time() < end:
        for n in nodes():
            t = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
            parts = [x.strip() for x in re.split(r"[|\n]|, ", t) if x.strip()]
            if (contains and text in t) or (not contains and text in parts):
                return n
        time.sleep(1)
    return None

def tap(text, contains=False, timeout=20):
    n = find(text, timeout, contains)
    if n is None:
        shot("introuvable_" + re.sub(r"\W+", "_", text)); fail(f"Élément introuvable : {text}")
    x, y = center(n); adb("shell", "input", "tap", str(x), str(y)); time.sleep(1.5)

def type_into(label, value):
    tap(label, contains=True); adb("shell", "input", "text", value.replace(" ", "%s")); time.sleep(0.5)
    adb("shell", "input", "keyevent", "111")  # ESC : ferme le clavier

def alive():
    return adb("shell", "pidof", PKG, check=False).strip() != ""

def fail(msg):
    print("::error::" + msg)
    with open(f"{OUT}/logcat.txt", "w") as f: f.write(adb("logcat", "-d", check=False))
    crash = adb("logcat", "-d", "-b", "crash", check=False)
    print(crash[-6000:])
    sys.exit(1)

def check(name):
    time.sleep(2); shot(name)
    print(f"[{name}] " + " | ".join(texts())[:600])
    if not alive(): fail(f"L'application s'est arrêtée à l'étape : {name}")
    crash = adb("logcat", "-d", "-b", "crash", check=False)
    if PKG in crash and "FATAL" in crash: fail(f"Plantage détecté à l'étape : {name}")

adb("logcat", "-c", check=False)
adb("shell", "am", "start", "-W", "-n", f"{PKG}/tn.smartrh.app.ui.MainActivity")
time.sleep(6); check("demarrage")

if find("Créer et démarrer", timeout=10):
    type_into("Identifiant administrateur", "admin")
    type_into("Nom affiché", "Admin Test")
    type_into("Mot de passe (6", "Test12345")
    type_into("Confirmer le mot de passe", "Test12345")
    tap("Créer et démarrer"); check("apres_installation")

if find("Se connecter", timeout=5):
    type_into("Identifiant", "admin"); type_into("Mot de passe", "Test12345")
    tap("Se connecter"); check("apres_connexion")

check("accueil")
missing = []
# Parcours de chaque écran depuis l'accueil, retour arrière entre deux.
for label in sys.argv[1:]:
    n = find(label, timeout=8)
    if n is None:
        adb("shell", "input", "swipe", "500", "1500", "500", "500"); time.sleep(1)
        n = find(label, timeout=5)
    if n is None:
        missing.append(label); print(f"::error::Tuile « {label} » introuvable"); continue
    x, y = center(n); adb("shell", "input", "tap", str(x), str(y))
    check("ecran_" + re.sub(r"\W+", "_", label))
    adb("shell", "input", "keyevent", "4"); time.sleep(1.5)
    if not alive(): fail(f"Arrêt après retour depuis {label}")
    adb("shell", "input", "swipe", "500", "500", "500", "1500"); time.sleep(0.5)

with open(f"{OUT}/logcat.txt", "w") as f: f.write(adb("logcat", "-d", check=False))
if missing: fail("Tuiles introuvables : " + ", ".join(missing))
print("Test de fumée réussi")
