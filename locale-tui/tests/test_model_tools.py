"""Offline tests for keyless translation and model-callable CLI/MCP contracts."""

import sys
from pathlib import Path

import httpx
import pytest

sys.path.insert(0, str(Path(__file__).parent.parent / "src"))

from config import Config, LanguageConfig
from services.mcp_server import LocaleTranslationMcpServer
from services.translator import AITranslator, TranslationError
from services.translation_tool import validate_translation_request


def make_config(*, api_key: str = "", base_url: str = "http://localhost:8000/v1") -> Config:
    return Config(
        openai_api_key=api_key,
        openai_base_url=base_url,
        project_root=Path("."),
        modules=[],
        languages=[
            LanguageConfig("values", "English", is_source=True),
            LanguageConfig("values-zh-rTW", "Chinese (Traditional, Taiwan)"),
        ],
        translation_model="translator-test",
        translation_prompt="Translate to {target_language}: {source_strings}",
        batch_size=3,
        column_widths={"key": 30, "translation": 25},
        page_size=50,
    )


@pytest.mark.asyncio
async def test_keyless_endpoint_sends_no_authorization_header():
    observed = {}

    async def handler(request: httpx.Request) -> httpx.Response:
        observed["authorization"] = request.headers.get("authorization")
        observed["path"] = request.url.path
        return httpx.Response(
            200,
            json={"choices": [{"message": {"content": '{"greeting":"你好"}'}}]},
        )

    client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    translator = AITranslator(make_config(), client=client)
    try:
        result = await translator.translate_batch({"greeting": "Hello"}, "Chinese (Traditional, Taiwan)")
    finally:
        await client.aclose()

    assert result == {"greeting": "你好"}
    assert observed == {"authorization": None, "path": "/v1/chat/completions"}


@pytest.mark.asyncio
async def test_configured_api_key_is_sent_as_bearer_auth():
    observed = {}

    async def handler(request: httpx.Request) -> httpx.Response:
        observed["authorization"] = request.headers.get("authorization")
        return httpx.Response(
            200,
            json={"choices": [{"message": {"content": '{"greeting":"Hello"}'}}]},
        )

    client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    translator = AITranslator(make_config(api_key="test-secret"), client=client)
    try:
        await translator.translate_batch({"greeting": "Hello"}, "Chinese (Traditional, Taiwan)")
    finally:
        await client.aclose()

    assert observed["authorization"] == "Bearer test-secret"


@pytest.mark.asyncio
async def test_official_openai_endpoint_still_requires_real_key():
    translator = AITranslator(make_config(base_url="https://api.openai.com/v1"))
    try:
        with pytest.raises(TranslationError, match="OPENAI_API_KEY is required"):
            await translator.translate_batch({"greeting": "Hello"}, "Chinese (Traditional, Taiwan)")
    finally:
        await translator.aclose()


@pytest.mark.asyncio
async def test_translation_rejects_changed_android_placeholders():
    async def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={"choices": [{"message": {"content": '{"greeting":"你好"}'}}]},
        )

    client = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    translator = AITranslator(make_config(), client=client)
    try:
        with pytest.raises(TranslationError, match="formatting placeholders"):
            await translator.translate_batch(
                {"greeting": "Welcome, %1$s"}, "Chinese (Traditional, Taiwan)"
            )
    finally:
        await client.aclose()


def test_translation_request_is_bounded_and_rejects_source_locale():
    config = make_config()
    language, entries = validate_translation_request(
        config, "values-zh-rTW", {"greeting": "Hello"}
    )
    assert language == "Chinese (Traditional, Taiwan)"
    assert entries == {"greeting": "Hello"}

    with pytest.raises(TranslationError, match="non-source locale"):
        validate_translation_request(config, "values", {"greeting": "Hello"})
    with pytest.raises(TranslationError, match="at most 3"):
        validate_translation_request(
            config,
            "values-zh-rTW",
            {"one": "1", "two": "2", "three": "3", "four": "4"},
        )


@pytest.mark.asyncio
async def test_mcp_exposes_and_calls_only_read_only_translate_tool(monkeypatch):
    config = make_config()
    server = LocaleTranslationMcpServer(config)
    initialized = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 1,
            "method": "initialize",
            "params": {"protocolVersion": "2025-11-25"},
        }
    )
    assert initialized["result"]["capabilities"] == {"tools": {"listChanged": False}}
    await server.handle({"jsonrpc": "2.0", "method": "notifications/initialized"})

    tools = await server.handle({"jsonrpc": "2.0", "id": 2, "method": "tools/list"})
    assert [tool["name"] for tool in tools["result"]["tools"]] == ["translate_strings"]
    assert tools["result"]["tools"][0]["annotations"]["readOnlyHint"] is True

    class StubTranslator:
        async def translate_batch(self, entries, target_language):
            assert target_language == "Chinese (Traditional, Taiwan)"
            return {key: "已翻譯" for key in entries}

        async def aclose(self):
            return None

    monkeypatch.setattr("services.mcp_server.AITranslator", lambda _: StubTranslator())
    result = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 3,
            "method": "tools/call",
            "params": {
                "name": "translate_strings",
                "arguments": {
                    "target_language": "values-zh-rTW",
                    "entries": {"greeting": "Hello"},
                },
            },
        }
    )
    assert result["result"]["structuredContent"] == {
        "target_language": "values-zh-rTW",
        "translations": {"greeting": "已翻譯"},
    }
    assert result["result"]["isError"] is False


@pytest.mark.asyncio
async def test_mcp_reports_invalid_tool_arguments_as_tool_errors():
    server = LocaleTranslationMcpServer(make_config())
    await server.handle({"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {}})
    await server.handle({"jsonrpc": "2.0", "method": "notifications/initialized"})
    result = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 2,
            "method": "tools/call",
            "params": {
                "name": "translate_strings",
                "arguments": {"target_language": "values", "entries": {"x": "text"}},
            },
        }
    )
    assert result["result"]["isError"] is True
    assert "non-source locale" in result["result"]["content"][0]["text"]


@pytest.mark.asyncio
async def test_mcp_supports_modern_stateless_discovery_and_tool_calls(monkeypatch):
    server = LocaleTranslationMcpServer(make_config())
    meta = {
        "io.modelcontextprotocol/protocolVersion": "2026-07-28",
        "io.modelcontextprotocol/clientInfo": {"name": "test", "version": "1"},
        "io.modelcontextprotocol/clientCapabilities": {},
    }
    discovery = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 1,
            "method": "server/discover",
            "params": {"_meta": meta},
        }
    )
    assert discovery["result"]["supportedVersions"] == ["2026-07-28"]

    tool_list = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 2,
            "method": "tools/list",
            "params": {"_meta": meta},
        }
    )
    assert [tool["name"] for tool in tool_list["result"]["tools"]] == ["translate_strings"]

    class StubTranslator:
        async def translate_batch(self, entries, target_language):
            assert target_language == "Chinese (Traditional, Taiwan)"
            return {key: "已翻譯" for key in entries}

        async def aclose(self):
            return None

    monkeypatch.setattr("services.mcp_server.AITranslator", lambda _: StubTranslator())
    tool_result = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 3,
            "method": "tools/call",
            "params": {
                "_meta": meta,
                "name": "translate_strings",
                "arguments": {
                    "target_language": "values-zh-rTW",
                    "entries": {"greeting": "Hello"},
                },
            },
        }
    )
    assert tool_result["result"]["structuredContent"]["translations"] == {
        "greeting": "已翻譯"
    }


@pytest.mark.asyncio
async def test_mcp_rejects_unknown_modern_protocol_version_with_supported_versions():
    server = LocaleTranslationMcpServer(make_config())
    result = await server.handle(
        {
            "jsonrpc": "2.0",
            "id": 1,
            "method": "server/discover",
            "params": {
                "_meta": {"io.modelcontextprotocol/protocolVersion": "2099-01-01"}
            },
        }
    )
    assert result["error"]["code"] == -32022
    assert result["error"]["data"]["supported"] == ["2026-07-28"]
