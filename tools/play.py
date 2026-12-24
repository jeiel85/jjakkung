"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The pairs joined are read back from the app's own save, so a touch that only looks right does not pass.
What lies where is read from what the game tells a screen reader, and which tiles can be joined is worked out here again.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.jjakkung.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="table" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "하나 이어 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="table" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.jjakkung.ui.MainActivity"); began = time.time()
    while "번째 판" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
settle(); start()



NAMES = "해|달|별|구름|꽃|잎|물방울|하트|버섯|포도|물고기|집|우산|산"
def table(xml=None):
    """The table as the screen tells it: cells across and down, tiles left, what each tile shows by its cell, the middle of each such cell, and the chosen cell (or None)."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 판, 가로 (\d+)칸 세로 (\d+)칸, 패 (\d+)개 남음"', xml)
    if not m: return None
    on, at, picked = {}, {}, None
    for k in re.finditer(rf'content-desc="(\d+)행 (\d+)열 ({NAMES})(, 고름)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cell = (int(k[1]) - 1) * int(m[1]) + int(k[2]) - 1
        on[cell] = k[3]; at[cell] = ((int(k[5]) + int(k[7])) / 2, (int(k[6]) + int(k[8])) / 2)
        if k[4]: picked = cell
    return int(m[1]), int(m[2]), int(m[3]), on, at, picked
def chosen(): t = table(); return t[5] if t else None
def joined(wide, tall, on, a, b):
    """Whether a line with no more than two corners runs from a to b over empty cells or around the outside of the table:
    worked out here, by walking out from a in at most three straight runs."""
    reach = {(a % wide, a // wide)}; goal = (b % wide, b // wide)
    for _ in range(3):
        nxt = set()
        for x, y in reach:
            for dx, dy in ((0, 1), (0, -1), (1, 0), (-1, 0)):
                cx, cy = x + dx, y + dy
                while -1 <= cx <= wide and -1 <= cy <= tall:
                    if (cx, cy) == goal: return True
                    if 0 <= cx < wide and 0 <= cy < tall and cy * wide + cx in on: break
                    nxt.add((cx, cy)); cx += dx; cy += dy
        reach = nxt
    return False
def pairs(wide, tall, on):
    cells = sorted(on); return [(a, b) for i, a in enumerate(cells) for b in cells[i + 1:] if on[a] == on[b] and joined(wide, tall, on, a, b)]
def settled(expect, seconds=10):
    """The table once the screen tells of exactly `expect` tiles; None when the last pair has gone."""
    end = time.time() + seconds
    while True:
        xml = screen(); t = table(xml)
        if "다음 판으로" in xml or (t and t[2] == 0): return None
        if t and t[2] == expect == len(t[3]): return t
        if time.time() > end: check(False, f"the table tells of {expect} tiles")
        time.sleep(.4)

shot("1-start")
wide, tall, left, on, at, _ = settled(16)
kinds = sorted(set(on.values()))
check((wide, tall) == (4, 4) and len(kinds) == 4 and all(list(on.values()).count(k) == 4 for k in kinds), f"the first table is 4 by 4 with four tiles each of {', '.join(kinds)}")
can = pairs(wide, tall, on); apart = [(a, b) for a in sorted(on) for b in sorted(on) if a < b and on[a] == on[b] and not joined(wide, tall, on, a, b)]
check(len(can) >= 1, f"worked out here, {len(can)} pairs can be joined and {len(apart)} pairs of a kind cannot")
a, b = can[0]; other = next(c for c in sorted(on) if on[c] != on[a])
# A tap chooses a tile; a tap on a tile of another kind chooses that one instead; touched again, it is let go. Nothing is joined by any of it.
tap(at[a]); check(lambda: chosen() == a, "a tap chose a tile", 10)
tap(at[other]); check(lambda: chosen() == other and steps() == [], "a tap on a tile of another kind chose that one instead", 10)
tap(at[other]); check(lambda: table() is not None and chosen() is None, "touched again, it was let go", 10)
# Two of a kind with no line between them are not a pair.
if apart:
    x, y = apart[0]
    tap(at[x]); check(lambda: chosen() == x, "one of two that no line joins was chosen", 10)
    tap(at[y]); check(lambda: chosen() == y and steps() == [], f"two {on[x]} tiles with no line between them stayed, and the second is the chosen one", 10)
    tap(at[y]); check(lambda: table() is not None and chosen() is None, "and it was let go", 10)
else: print("every two of a kind can be joined on the first table: a refusal was not tried", flush=True)
# Two of a kind with a line between them go.
def join(x, y, where, what):
    k = len(steps()); tap(where[x]); check(lambda: chosen() == x or len(steps()) > k, f"{what}: the first tile was chosen", 10)
    tap(where[y]); check(lambda: steps()[k:] == [f"{x}-{y}"], f"{what}: the pair on cells {x} and {y} was joined", 10)
join(a, b, at, "pair 1")
now = settled(14); check(now is not None and a not in now[3] and b not in now[3], "and the table tells of two tiles fewer")
press(again, lambda: steps() == [], "the button brought the pair back")
check(lambda: (lambda t: t and t[2] == 16 and t[3] == on)(table()), "and every tile lies as it did", 10)
join(a, b, at, "pair 1 again")
start(); check(lambda: steps() == [f"{a}-{b}"] and (lambda t: t and t[2] == 14 and a not in t[3])(table()), "the table is as it was after a restart", 10)
# The rest by touch, each pair chosen here from what the table tells.
count = 1
while True:
    t = settled(16 - 2 * count)
    if t is None: break
    lying, where = t[3], t[4]; can = pairs(wide, tall, lying)
    check(bool(can), f"with {t[2]} tiles left, a pair can be joined")
    x, y = can[count % len(can)]; join(x, y, where, f"pair {count + 1}"); count += 1
    if count == 4: shot("2-pairing")
check(count == 8 and len(steps()) == 8, "eight pairs were joined by touch")
check(lambda: "다음 판으로" in screen() and "8쌍을 모두" in screen(), "the table is empty and says so", 10)
time.sleep(2); shot("3-done")
tap((540, 2400 - low - 24 * D - 28 * D)); time.sleep(1.5); check(lambda: number() == 2, "the next table came")

def helped(times, what):
    """Presses help so many times, each press waiting for its pair to be written down."""
    for k in range(times):
        n = len(steps()); press(bulb, lambda: len(steps()) > n or "다음 판으로" in screen(), f"{what}: help joined pair {k + 1}", 10)
def packed(way):
    """Whether the tiles lie closed up the way the table slides: in every line, no gap between a tile and the side they slide to."""
    t = table()
    if not t or len(t[3]) != t[2]: return False
    w, h, lying = t[0], t[1], t[3]
    lines = [[y * w + x for y in range(h)] for x in range(w)] if way in ("아래로", "위로") else [[y * w + x for x in range(w)] for y in range(h)]
    for line in lines:
        has = [c in lying for c in line]
        if way in ("아래로", "오른쪽으로"): has = has[::-1]
        if any(has[i] and not has[i - 1] for i in range(1, len(has))): return False
    return True
for n, way, said in ((7, "아래로", "down"), (9, "왼쪽으로", "to the left"), (11, "위로", "up"), (13, "오른쪽으로", "to the right")):
    start(n); check(f"{way} 모여요" in screen(), f"table {n} says its tiles close up {said}")
    helped(6, f"table {n}"); check(lambda: packed(way), f"after six pairs its tiles lie closed up {said}", 10); shot(f"table-{n:02d}")
for n in (2, 16, 25):
    start(n); helped(5, f"table {n}"); time.sleep(.8); shot(f"table-{n:02d}")
# Help alone empties a table of the largest kind, sliding and mixing as it goes.
start(28); total = settled(56)[2] // 2; helped(total, "table 28")
check(lambda: "다음 판으로" in screen() and f"{total}쌍을 모두" in screen(), f"help alone emptied table 28 of its {total} pairs", 12)
shot("table-28-done")
start(14); tap((1080 - 8 * D - 24 * D, top + 30 * D)); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse")  # the monkey sometimes leaves the shade of the system open over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Jjakkung:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.jjakkung/.ui.MainActivity")
check(lambda: "com.jeiel85.jjakkung/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
