"""Local mock for Windows builder guard. No real purchase or account data."""
import http.server
import pathlib
import sys

class Handler(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        raw = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        if raw != b"{}" or self.headers.get("Content-Type") != "application/json":
            status, body = 400, b'{"status":"invalid_request"}'
        elif self.path == "/ok":
            status, body = 403, b'{"status":"consumption_only","error":"External purchases are blocked"}'
        elif self.path == "/redirect":
            self.send_response(302)
            self.send_header("Location", "/ok")
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        elif self.path == "/http-200":
            status, body = 200, b'{"status":"consumption_only"}'
        elif self.path == "/http-401":
            status, body = 401, b'{"status":"consumption_only"}'
        elif self.path == "/wrong-status":
            status, body = 403, b'{"status":"not_consumption_only"}'
        elif self.path == "/wrong-case":
            status, body = 403, b'{"status":"CONSUMPTION_ONLY"}'
        elif self.path == "/wrong-field":
            status, body = 403, b'{"error":"consumption_only"}'
        elif self.path == "/invalid-json":
            status, body = 403, b'{this is not json}'
        elif self.path == "/array":
            status, body = 403, b'[{"status":"consumption_only"}]'
        elif self.path == "/html":
            status, body = 403, b'<html>consumption_only</html>'
        else:
            status, body = 403, b""
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def log_message(self, *_):
        pass

with http.server.HTTPServer(("127.0.0.1", 0), Handler) as server:
    pathlib.Path(sys.argv[1]).write_text(str(server.server_port), encoding="ascii")
    server.serve_forever()
