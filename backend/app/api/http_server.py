from __future__ import annotations

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import threading
from typing import Tuple

from app.api.dispatcher import HttpRequest, RequestDispatcher


class _YuzinRequestHandler(BaseHTTPRequestHandler):
    server_version = "YuzinBackend/1.0"
    protocol_version = "HTTP/1.1"

    def log_message(self, format: str, *args: object) -> None:
        # Suppress default stdlib stdout request logs that could log unredacted URLs/metadata;
        # all telemetry goes through StructuredLogger.
        return

    def _dispatch(self, method: str) -> None:
        dispatcher: RequestDispatcher = self.server.dispatcher  # type: ignore[attr-defined]
        content_length_raw = self.headers.get("Content-Length")
        body = b""
        if content_length_raw is not None:
            try:
                content_length = int(content_length_raw)
            except ValueError:
                content_length = 0
            if content_length > 0:
                max_read = max(dispatcher.settings.max_request_body_bytes + 4096, 1_048_576)
                if content_length > max_read:
                    # Read bounded sample so dispatcher returns clean 413 PAYLOAD_TOO_LARGE
                    body = b"x" * (dispatcher.settings.max_request_body_bytes + 1)
                else:
                    body = self.rfile.read(content_length)

        headers = {k: v for k, v in self.headers.items()}
        client_ip = self.client_address[0] if self.client_address else "127.0.0.1"
        req = HttpRequest(
            method=method,
            path=self.path,
            headers=headers,
            body=body,
            client_ip=client_ip,
            scheme="http",
        )
        res = dispatcher.handle(req)

        self.send_response(res.status_code)
        self.send_header("Content-Type", res.content_type)
        self.send_header("Content-Length", str(len(res.body)))
        self.send_header("Connection", "close")
        for key, value in res.headers.items():
            self.send_header(key, value)
        self.end_headers()
        if res.body and method != "HEAD":
            self.wfile.write(res.body)

    def do_GET(self) -> None:  # noqa: N802
        self._dispatch("GET")

    def do_POST(self) -> None:  # noqa: N802
        self._dispatch("POST")

    def do_PUT(self) -> None:  # noqa: N802
        self._dispatch("PUT")

    def do_DELETE(self) -> None:  # noqa: N802
        self._dispatch("DELETE")

    def do_OPTIONS(self) -> None:  # noqa: N802
        self._dispatch("OPTIONS")


class LocalBackendHttpServer:
    """Thread-safe local HTTP server executing the exact Phase 29 RequestDispatcher."""

    def __init__(self, dispatcher: RequestDispatcher, host: str = "127.0.0.1", port: int = 0) -> None:
        self._dispatcher = dispatcher
        self._httpd = ThreadingHTTPServer((host, port), _YuzinRequestHandler)
        self._httpd.dispatcher = dispatcher  # type: ignore[attr-defined]
        self._thread: threading.Thread | None = None

    @property
    def address(self) -> Tuple[str, int]:
        host, port = self._httpd.server_address[:2]
        return str(host), int(port)

    @property
    def base_url(self) -> str:
        host, port = self.address
        return f"http://{host}:{port}"

    def start_background(self) -> "LocalBackendHttpServer":
        if self._thread is None:
            self._thread = threading.Thread(
                target=self._httpd.serve_forever,
                name="yuzin-http-server",
                daemon=True,
            )
            self._thread.start()
        return self

    def serve_forever(self) -> None:
        self._httpd.serve_forever()

    def stop(self) -> None:
        self._httpd.shutdown()
        self._httpd.server_close()
        self._dispatcher.shutdown(wait=False)
        if self._thread is not None:
            self._thread.join(timeout=2.0)
            self._thread = None
