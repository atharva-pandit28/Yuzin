from contextlib import asynccontextmanager
from typing import Any

from app.api.dispatcher import HttpRequest, HttpResponse, RequestDispatcher


def create_fastapi_app(dispatcher: RequestDispatcher) -> Any:
    """
    Production FastAPI ASGI adapter wrapping `RequestDispatcher`.
    Requires `fastapi` (declared in `requirements.txt` and `Dockerfile`).
    Delegates all HTTP routes through `RequestDispatcher` so security, ownership,
    CORS, rate-limits, live SSE streaming, and error redaction behave identically to local tests.
    """
    import anyio  # type: ignore
    from fastapi import FastAPI, Request, Response  # type: ignore
    from fastapi.responses import StreamingResponse  # type: ignore

    @asynccontextmanager
    async def _lifespan(_app: Any):
        try:
            yield
        finally:
            dispatcher.shutdown(wait=False)

    app = FastAPI(
        title="Yuzin Intelligence Backend",
        version="1.0.0",
        docs_url=None,
        redoc_url=None,
        openapi_url=None,
        lifespan=_lifespan,
    )

    @app.api_route(
        "/{full_path:path}",
        methods=["GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"],
    )
    async def route_all(request: Request, full_path: str) -> Response:
        max_bytes = max(1, int(dispatcher.settings.max_request_body_bytes))
        cl_header = request.headers.get("content-length")
        if cl_header is not None:
            try:
                if int(cl_header) > max_bytes:
                    body = b"x" * (max_bytes + 1)
                else:
                    body = None  # stream below
            except ValueError:
                body = None
        else:
            body = None

        if body is None:
            chunks: list[bytes] = []
            total = 0
            async for chunk in request.stream():
                if not chunk:
                    continue
                total += len(chunk)
                if total > max_bytes:
                    body = b"x" * (max_bytes + 1)
                    break
                chunks.append(chunk)
            if body is None:
                body = b"".join(chunks)

        client_host = request.client.host if request.client else "127.0.0.1"
        headers = {k: v for k, v in request.headers.items()}
        query_suffix = f"?{request.url.query}" if request.url.query else ""
        http_req = HttpRequest(
            method=request.method,
            path="/" + full_path.lstrip("/") + query_suffix,
            headers=headers,
            body=body,
            client_ip=client_host,
            scheme=request.url.scheme,
        )

        if request.method.upper() == "POST" and http_req.path == "/v1/conversations/stream":
            stream_result = await anyio.to_thread.run_sync(dispatcher.open_sse_stream, http_req)
            if isinstance(stream_result, HttpResponse):
                return Response(
                    content=stream_result.body,
                    status_code=stream_result.status_code,
                    headers=stream_result.headers,
                    media_type=stream_result.content_type.split(";")[0],
                )
            status_code, resp_headers, byte_iter, cancel_event = stream_result
            sentinel = object()

            async def _iter_sse():
                try:
                    while True:
                        if await request.is_disconnected():
                            cancel_event.set()
                            break
                        chunk = await anyio.to_thread.run_sync(
                            next,
                            byte_iter,
                            sentinel,
                            abandon_on_cancel=True,
                        )
                        if chunk is sentinel or await request.is_disconnected():
                            cancel_event.set()
                            break
                        yield chunk  # type: ignore[misc]
                finally:
                    cancel_event.set()
                    close_fn = getattr(byte_iter, "close", None)
                    if callable(close_fn):
                        try:
                            close_fn()
                        except ValueError:
                            pass

            return StreamingResponse(
                _iter_sse(),
                status_code=status_code,
                headers=resp_headers,
                media_type="text/event-stream",
            )

        res = await anyio.to_thread.run_sync(dispatcher.handle, http_req)
        return Response(
            content=res.body,
            status_code=res.status_code,
            headers=res.headers,
            media_type=res.content_type.split(";")[0],
        )

    return app
