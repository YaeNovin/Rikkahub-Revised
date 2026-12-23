"""Minimal MCP stdio server exposing a read-only translation tool."""

from __future__ import annotations

import asyncio
import json
import sys
from typing import TYPE_CHECKING, TextIO

from services.translation_tool import validate_translation_request
from services.translator import AITranslator, TranslationError

if TYPE_CHECKING:
    from config import Config


MODERN_PROTOCOL_VERSION = "2026-07-28"
LEGACY_PROTOCOL_VERSIONS = {"2025-03-26", "2025-06-18", "2025-11-25"}
LATEST_LEGACY_PROTOCOL_VERSION = "2025-11-25"
MAX_MESSAGE_BYTES = 1_000_000
TOOL_NAME = "translate_strings"


class LocaleTranslationMcpServer:
    """MCP request dispatcher for locale-tui's non-mutating translate tool."""

    def __init__(self, config: "Config"):
        self.config = config
        self.initialized = False

    def _tool_definition(self) -> dict:
        languages = [item for item in self.config.languages if not item.is_source]
        return {
            "name": TOOL_NAME,
            "title": "Translate Android strings",
            "description": (
                "Translate a small JSON object of Android string resources into one configured locale. "
                "Returns translations only and never writes files. Use this for missing strings or "
                "when the user explicitly asks for translation. Preserve resource keys and placeholders."
            ),
            "inputSchema": {
                "type": "object",
                "properties": {
                    "target_language": {
                        "type": "string",
                        "enum": [item.code for item in languages],
                        "description": "Configured target locale code, for example values-zh-rTW.",
                    },
                    "entries": {
                        "type": "object",
                        "minProperties": 1,
                        "maxProperties": self.config.batch_size,
                        "additionalProperties": {
                            "type": "string",
                            "minLength": 1,
                            "maxLength": 12_000,
                        },
                        "description": "Object mapping Android resource keys to source-language strings.",
                    },
                },
                "required": ["target_language", "entries"],
                "additionalProperties": False,
            },
            "annotations": {
                "readOnlyHint": True,
                "destructiveHint": False,
                "openWorldHint": True,
            },
        }

    async def handle(self, message: object) -> dict | None:
        """Handle one decoded JSON-RPC message."""
        if not isinstance(message, dict) or message.get("jsonrpc") != "2.0":
            return self._error(None, -32600, "Invalid JSON-RPC request")

        method = message.get("method")
        request_id = message.get("id")
        if not isinstance(method, str):
            return self._error(request_id, -32600, "Missing request method")
        is_notification = "id" not in message
        params = message.get("params") or {}
        metadata = params.get("_meta") if isinstance(params, dict) else None
        request_version = (
            metadata.get("io.modelcontextprotocol/protocolVersion")
            if isinstance(metadata, dict)
            else None
        )

        if method == "server/discover":
            if request_version != MODERN_PROTOCOL_VERSION:
                return self._unsupported_version(request_id, request_version)
            return self._result(
                request_id,
                {
                    "resultType": "complete",
                    "supportedVersions": [MODERN_PROTOCOL_VERSION],
                    "capabilities": {"tools": {}},
                    "_meta": {
                        "io.modelcontextprotocol/serverInfo": {
                            "name": "locale-tui",
                            "version": "0.1.0",
                        }
                    },
                    "instructions": (
                        "translate_strings returns translations only. It does not edit resource files. "
                        "Use it only for explicitly requested translation or missing resource strings."
                    ),
                    "ttlMs": 3_600_000,
                    "cacheScope": "public",
                },
            )

        if method == "notifications/initialized":
            self.initialized = True
            return None
        if method in {"notifications/cancelled", "notifications/progress"} and is_notification:
            return None
        if method == "initialize":
            requested_version = params.get("protocolVersion") if isinstance(params, dict) else None
            protocol_version = (
                requested_version
                if requested_version in LEGACY_PROTOCOL_VERSIONS
                else LATEST_LEGACY_PROTOCOL_VERSION
            )
            return self._result(
                request_id,
                {
                    "protocolVersion": protocol_version,
                    "capabilities": {"tools": {"listChanged": False}},
                    "serverInfo": {"name": "locale-tui", "version": "0.1.0"},
                },
            )

        is_modern_request = request_version == MODERN_PROTOCOL_VERSION
        if request_version is not None and not is_modern_request:
            return self._unsupported_version(request_id, request_version)
        if not is_modern_request and not self.initialized:
            return self._error(request_id, -32002, "Server is not initialized")

        if method == "ping":
            return self._result(request_id, {})
        if method == "tools/list":
            return self._result(request_id, {"tools": [self._tool_definition()]})
        if method == "tools/call":
            params = message.get("params") or {}
            if not isinstance(params, dict):
                return self._tool_result_error(request_id, "Tool arguments must be an object")
            if params.get("name") != TOOL_NAME:
                return self._tool_result_error(request_id, "Unknown tool")
            arguments = params.get("arguments") or {}
            try:
                result = await self._translate(arguments)
            except TranslationError as error:
                return self._tool_result_error(request_id, str(error))
            return self._result(
                request_id,
                {
                    "content": [{"type": "text", "text": json.dumps(result, ensure_ascii=False)}],
                    "structuredContent": result,
                    "isError": False,
                },
            )
        if is_notification:
            return None
        return self._error(request_id, -32601, f"Method not found: {method}")

    async def _translate(self, arguments: object) -> dict:
        if not isinstance(arguments, dict):
            raise TranslationError("Tool arguments must be an object")
        target_language = arguments.get("target_language")
        if not isinstance(target_language, str):
            raise TranslationError("target_language must be a configured locale code")
        language_name, entries = validate_translation_request(
            self.config, target_language, arguments.get("entries")
        )

        translator = AITranslator(self.config)
        try:
            translations = await translator.translate_batch(entries, language_name)
        finally:
            await translator.aclose()
        return {"target_language": target_language, "translations": translations}

    @staticmethod
    def _result(request_id: object, result: dict) -> dict:
        return {"jsonrpc": "2.0", "id": request_id, "result": result}

    @staticmethod
    def _error(request_id: object, code: int, message: str) -> dict:
        return {
            "jsonrpc": "2.0",
            "id": request_id,
            "error": {"code": code, "message": message},
        }

    @staticmethod
    def _unsupported_version(request_id: object, requested: object) -> dict:
        return {
            "jsonrpc": "2.0",
            "id": request_id,
            "error": {
                "code": -32022,
                "message": "Unsupported protocol version",
                "data": {
                    "supported": [MODERN_PROTOCOL_VERSION],
                    "requested": requested,
                },
            },
        }

    @staticmethod
    def _tool_result_error(request_id: object, message: str) -> dict:
        return LocaleTranslationMcpServer._result(
            request_id,
            {"content": [{"type": "text", "text": message}], "isError": True},
        )


def run_stdio_server(config: "Config", input_stream: TextIO = sys.stdin, output_stream: TextIO = sys.stdout) -> None:
    """Run the MCP server over newline-delimited UTF-8 JSON-RPC stdio."""
    if hasattr(input_stream, "reconfigure"):
        input_stream.reconfigure(encoding="utf-8")
    if hasattr(output_stream, "reconfigure"):
        output_stream.reconfigure(encoding="utf-8")
    server = LocaleTranslationMcpServer(config)
    for line in input_stream:
        if len(line.encode("utf-8")) > MAX_MESSAGE_BYTES:
            print("locale-tui MCP message exceeded the size limit", file=sys.stderr, flush=True)
            continue
        try:
            message = json.loads(line)
            response = asyncio.run(server.handle(message))
        except json.JSONDecodeError:
            response = server._error(None, -32700, "Parse error")
        except Exception as error:
            print(f"locale-tui MCP request failed: {error}", file=sys.stderr, flush=True)
            continue
        if response is not None:
            output_stream.write(json.dumps(response, ensure_ascii=False, separators=(",", ":")) + "\n")
            output_stream.flush()
