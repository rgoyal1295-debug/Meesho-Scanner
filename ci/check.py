import json, sys, time
mode = sys.argv[1]
def latest():
    try: return json.load(open('/tmp/latest.json'))
    except Exception: return None
if mode == 'loaded':
    for _ in range(90):
        if latest() is not None: sys.exit(0)
        time.sleep(1)
    print('page never reported (Chrome did not load the page)'); sys.exit(1)
want = sys.argv[2:5]
for _ in range(20):
    d = latest()
    if d and [d['f1'], d['f2'], d['f3']] == want and d['sub'] == '0':
        print('OK', d); sys.exit(0)
    time.sleep(1)
print('MISMATCH want', want, 'got', latest()); sys.exit(1)
