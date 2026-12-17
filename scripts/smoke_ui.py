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

def _match(text, contains):
    for n in nodes():
        t = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
        parts = [x.strip() for x in re.split(r"[|\n]|, ", t) if x.strip()]
        if (contains and text in t) or (not contains and text in parts):
            return n
    return None

def find(text, timeout=20, contains=False):
    """Cherche un élément ; s'il n'est pas visible, fait défiler l'écran vers le bas puis vers le haut."""
    end = time.time() + timeout
    n = _match(text, contains)
    if n is not None: return n
    up = (str(W // 2), str(H * 3 // 4), str(W // 2), str(H // 4))
    down = (up[0], up[3], up[0], up[1])
    for direction in [up] * 4 + [down] * 8:
        adb("shell", "input", "swipe", *direction, "300"); time.sleep(0.8)
        n = _match(text, contains)
        if n is not None: return n
    while time.time() < end:
        time.sleep(1)
        n = _match(text, contains)
        if n is not None: return n
    return None

def tap(text, contains=False, timeout=20):
    n = find(text, timeout, contains)
    if n is None:
        shot("introuvable_" + re.sub(r"\W+", "_", text)); fail(f"Élément introuvable : {text}")
    x, y = center(n); adb("shell", "input", "tap", str(x), str(y)); time.sleep(1.5)

def hide_keyboard():
    ims = adb("shell", "dumpsys", "input_method", check=False)
    if "mInputShown=true" in ims or "isInputViewShown=true" in ims:
        adb("shell", "input", "keyevent", "4"); time.sleep(0.8)

def type_into(label, value):
    tap(label, contains=True); adb("shell", "input", "text", value.replace(" ", "%s")); time.sleep(0.5)
    hide_keyboard()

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

size = re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1]
W, H = int(size[0]), int(size[1])
print(f"Écran : {W}x{H}")
adb("logcat", "-c", check=False)
adb("shell", "am", "start", "-W", "-n", f"{PKG}/tn.smartrh.app.ui.MainActivity")
time.sleep(6); check("demarrage")

if _match("Première installation — création du compte administrateur", True) is not None:
    # L'identifiant est prérempli avec « admin ».
    type_into("Nom affiché", "Admin Test")
    type_into("Mot de passe (6", "Test12345")
    type_into("Confirmer le mot de passe", "Test12345")
    tap("Créer et démarrer"); check("apres_installation")

if _match("Se connecter", False) is not None:
    type_into("Identifiant", "admin"); type_into("Mot de passe", "Test12345")
    tap("Se connecter"); check("apres_connexion")

check("accueil")
missing = []
# Parcours de chaque écran depuis l'accueil, retour arrière entre deux.
for label in sys.argv[1:]:
    n = find(label, timeout=8)
    if n is None:
        missing.append(label); print(f"::error::Tuile « {label} » introuvable"); continue
    x, y = center(n); adb("shell", "input", "tap", str(x), str(y))
    check("ecran_" + re.sub(r"\W+", "_", label))
    adb("shell", "input", "keyevent", "4"); time.sleep(1.5)
    if not alive(): fail(f"Arrêt après retour depuis {label}")

with open(f"{OUT}/logcat.txt", "w") as f: f.write(adb("logcat", "-d", check=False))
if missing: fail("Tuiles introuvables : " + ", ".join(missing))
print("Test de fumée réussi")
