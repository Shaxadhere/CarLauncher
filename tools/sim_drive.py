"""Feeds the emulator a simulated drive. Usage: sim_drive.py [seconds] [mph]"""
import json, math, subprocess, sys, time, urllib.request, os
secs = float(sys.argv[1]) if len(sys.argv) > 1 else 600
mps = (float(sys.argv[2]) if len(sys.argv) > 2 else 42) / 2.236936
adb = os.path.expanduser('~/Library/Android/sdk/platform-tools/adb')
u = 'https://router.project-osrm.org/route/v1/driving/-122.1060,37.4180;-122.0790,37.3860;-122.1180,37.3790;-122.1060,37.4180?overview=full&geometries=geojson'
pts = json.load(urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'CTLauncher/1.0'})))['routes'][0]['geometry']['coordinates']
R = 111320
def d(a, b): return math.hypot((b[0]-a[0])*R*math.cos(math.radians(a[1])), (b[1]-a[1])*R)
segs = [(a, b, d(a, b)) for a, b in zip(pts, pts[1:]) if d(a, b) > 0]
total = sum(s[2] for s in segs); t0 = time.time()
while time.time() - t0 < secs:
    x = (time.time() - t0) * mps % total
    for a, b, l in segs:
        if x <= l: break
        x -= l
    f = min(1, x / l)
    subprocess.run([adb, '-e', 'emu', 'geo', 'fix', f'{a[0]+(b[0]-a[0])*f:.6f}', f'{a[1]+(b[1]-a[1])*f:.6f}', '20', '10', f'{mps*1.943844:.1f}'], stdout=subprocess.DEVNULL)
    time.sleep(1)
