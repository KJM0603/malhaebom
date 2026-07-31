"""Serve the standalone debate-state page and proxy its REST calls locally.

The backend currently does not expose REST CORS headers. This test-only server
keeps REST requests same-origin while the browser connects to the backend's
SockJS endpoint directly.
"""

from __future__ import annotations

import http.client
import os
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit


HOST = "127.0.0.1"
PORT = 5174
BACKEND_URL = os.environ.get("DEBATE_BACKEND_URL", "http://localhost:8080").rstrip("/")
ROOT = Path(__file__).resolve().parent


class TestServerHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)

    def do_GET(self):  # noqa: N802 - required by BaseHTTPRequestHandler
        if self.path.startswith("/proxy/"):
            self.proxy_request()
            return
        super().do_GET()

    def do_POST(self):  # noqa: N802 - required by BaseHTTPRequestHandler
        if self.path.startswith("/proxy/"):
            self.proxy_request()
            return
        self.send_error(404)

    def do_PATCH(self):  # noqa: N802 - required by BaseHTTPRequestHandler
        if self.path.startswith("/proxy/"):
            self.proxy_request()
            return
        self.send_error(404)

    def proxy_request(self):
        backend = urlsplit(BACKEND_URL)
        if backend.scheme not in {"http", "https"}:
            self.send_error(500, "DEBATE_BACKEND_URL must use http or https")
            return

        target_path = self.path[len("/proxy") :]
        body_length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(body_length) if body_length else None
        request_headers = {
            key: value
            for key, value in self.headers.items()
            if key.lower() not in {"host", "connection", "content-length"}
        }
        request_headers["Host"] = backend.netloc

        connection_class = (
            http.client.HTTPSConnection
            if backend.scheme == "https"
            else http.client.HTTPConnection
        )
        connection = connection_class(backend.hostname, backend.port, timeout=10)

        try:
            connection.request(self.command, target_path, body=body, headers=request_headers)
            response = connection.getresponse()
            response_body = response.read()
        except OSError as error:
            self.send_error(502, f"Backend proxy failed: {error}")
            return
        finally:
            connection.close()

        self.send_response(response.status, response.reason)
        for key, value in response.getheaders():
            if key.lower() in {"connection", "keep-alive", "transfer-encoding"}:
                continue
            self.send_header(key, value)
        self.end_headers()
        self.wfile.write(response_body)


if __name__ == "__main__":
    server = ThreadingHTTPServer((HOST, PORT), TestServerHandler)
    print(f"Debate state test page: http://{HOST}:{PORT}")
    print(f"REST proxy target: {BACKEND_URL}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
