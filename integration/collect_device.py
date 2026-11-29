"""Collect only this application's instrumentation artifacts from the emulator."""
from pathlib import Path
import hashlib
import json
import statistics
import subprocess
import shutil

ROOT = Path(__file__).resolve().parents[1]
ADB = str(Path.home() / 'AppData/Local/Android/Sdk/platform-tools/adb.exe')
PACKAGE = 'com.example.zitounaproject'
OUT = ROOT / 'integration/captures'
OUT.mkdir(exist_ok=True)

for name in ['welcome.png', 'analysis.png', 'demo_result.png',
             'personal_0.png', 'personal_1.png', 'personal_2.png',
             'qualitative.json', 'profile_B.json', 'device_smoke.json', 'ui_smoke.json']:
    collected = list((ROOT / 'app/build/outputs/connected_android_test_additional_output').rglob(name))
    if collected:
        shutil.copy2(max(collected, key=lambda p:p.stat().st_mtime), OUT/name)
        continue
    result = subprocess.run([ADB, 'exec-out', 'run-as', PACKAGE, 'cat', f'files/{name}'], capture_output=True)
    if result.returncode or result.stdout.startswith((b'run-as:', b'cat:')):
        print(f'Missing artifact: {name}')
        continue
    (OUT / name).write_bytes(result.stdout)

log = subprocess.run([ADB, 'logcat', '-d', '-v', 'threadtime', 'ZitounaOliveAI:I', '*:S'], capture_output=True, check=True)
(OUT / 'inference_logcat.txt').write_bytes(log.stdout)
profile = OUT / 'profile_B.json'
if profile.exists():
    data = json.loads(profile.read_text(encoding='utf8'))
    summary = {key: statistics.median(data[key]) for key in ['inference_ms', 'analyze_ms', 'process_pss_kib']}
    summary['device'] = 'Pixel_7 API 34 x86_64 emulator; not a real phone'
    (OUT / 'profile_summary.json').write_text(json.dumps(summary, indent=2), encoding='utf8')
    print(json.dumps(summary))
