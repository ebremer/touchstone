"""A client that fails in every way the runner has to outlive (driver/kit-tests/README.md)."""

from __future__ import annotations

import asyncio
import sys
import threading
import time
from typing import Collection

from adapter_runner import serve
from lws_driver_adapter import AdapterError, ClientInfo, JsonObject, LwsDriverAdapter


class StubAdapter(LwsDriverAdapter):
    def client_info(self) -> ClientInfo:
        return ClientInfo(name="A failing client (Python)", version="0.0.0")

    def auth_kinds(self) -> Collection[str]:
        return {"none"}

    def configure(self, args: JsonObject) -> None:
        threading.Thread(target=time.sleep, args=(600,)).start()

    def read(self, args: JsonObject) -> JsonObject:
        print("stray print")
        sys.stdout.write("stray write\n")
        return {
            "metadata": {"url": args["url"], "status": 200, "etag": None},
            "notModified": False,
            "body": {"text": args["accept"]},
            "strays": ["stray print", "stray write"],
        }

    def search(self, args: JsonObject) -> JsonObject:
        sys.exit("the client ends the program")

    async def head(self, args: JsonObject) -> JsonObject:
        raise asyncio.CancelledError

    def create(self, args: JsonObject) -> JsonObject:
        raise AdapterError("NotFoundError", "the client's own name for it", 404)

    def update(self, args: JsonObject) -> JsonObject:
        raise AdapterError.http(0, "no response")

    def patch(self, args: JsonObject) -> JsonObject:
        return {"size": float("nan")}

    def list_container(self, args: JsonObject) -> JsonObject:
        raise ValueError("the client's own check of an argument")

    def grant_access(self, args: JsonObject) -> JsonObject:
        raise AdapterError.http(403, "Forbidden", {"type": "about:blank", "title": "Forbidden", "detail": None})

    def get_access_grant(self, args: JsonObject) -> JsonObject:
        return {"document": {"id": args["url"], "expires": None, "access": [{"action": None}]}}

    def delete(self, args: JsonObject) -> None:
        return None


if __name__ == "__main__":
    serve(StubAdapter())
