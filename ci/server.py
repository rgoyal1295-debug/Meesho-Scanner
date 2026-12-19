import http.server, json, os, time, urllib.parse
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'site'))
class H(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith('/report'):
            q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
            d = {k: q.get(k, [''])[0] for k in ('f1', 'f2', 'f3', 'sub')}
            open('/tmp/latest.json', 'w').write(json.dumps(d))
            open('/tmp/history.log', 'a').write(f"{time.time():.1f} {json.dumps(d)}\n")
            self.send_response(204); self.end_headers(); return
        super().do_GET()
    def log_message(self, *a): pass
http.server.ThreadingHTTPServer(('0.0.0.0', 8000), H).serve_forever()
