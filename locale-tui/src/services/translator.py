"""OpenAI-compatible translation service with optional bearer authentication."""

import json
import re
from collections import Counter
from urllib.parse import urlparse
from typing import Optional, Callable, TYPE_CHECKING

import httpx

if TYPE_CHECKING:
    from config import Config
    from models.entry import TranslationEntry


_FORMAT_PLACEHOLDER = re.compile(r"%(?:\d+\$)?[-#+ 0,(<]*\d*(?:\.\d+)?[tT]?[a-zA-Z%]")


class TranslationError(Exception):
    """Translation error."""

    pass


class AITranslator:
    """OpenAI-compatible chat-completions translator.

    API keys are optional for endpoints that do not require authentication. No
    placeholder Authorization header is sent when the configured key is empty.
    """

    def __init__(self, config: "Config", client: httpx.AsyncClient | None = None):
        self.config = config
        self._owns_client = client is None
        self.endpoint_url = config.openai_base_url.rstrip("/") + "/chat/completions"
        headers = {}
        if config.openai_api_key:
            headers["Authorization"] = f"Bearer {config.openai_api_key}"
        if client is not None:
            self.client = client
            if config.openai_api_key:
                self.client.headers["Authorization"] = headers["Authorization"]
            else:
                self.client.headers.pop("Authorization", None)
        else:
            self.client = httpx.AsyncClient(
                headers=headers,
                timeout=httpx.Timeout(120.0, connect=15.0),
            )

    async def aclose(self) -> None:
        """Close the internally created HTTP client."""
        if self._owns_client:
            await self.client.aclose()

    def _validate_endpoint(self) -> None:
        if not self.config.translation_model.strip():
            raise TranslationError("No translation model is configured")
        if self.config.openai_api_key:
            return

        hostname = (urlparse(self.config.openai_base_url).hostname or "").lower()
        if hostname == "api.openai.com":
            raise TranslationError(
                "OPENAI_API_KEY is required by the official OpenAI endpoint. "
                "Set a key or configure an OpenAI-compatible endpoint that allows keyless requests."
            )

    async def test_connection(self) -> str | None:
        """Test whether the configured AI service is reachable."""
        try:
            self._validate_endpoint()
            response = await self.client.post(
                self.endpoint_url,
                json={
                    "model": self.config.translation_model,
                    "messages": [{
                        "role": "user",
                        "content": "Reply exactly with OK to confirm the connection.",
                    }],
                    "temperature": 0,
                    "max_tokens": 16,
                },
            )
            payload = self._read_response(response)
            content = self._message_content(payload)
            return content.strip() if content else None
        except Exception as e:
            if isinstance(e, TranslationError):
                raise
            raise TranslationError(f"Connection test failed: {e}")

    async def translate_batch(
        self,
        entries: dict[str, str],  # {key: source_text}
        target_language: str,
    ) -> dict[str, str]:
        """Translate a batch of entries."""
        prompt = self.config.translation_prompt.format(
            target_language=target_language,
            source_strings=json.dumps(entries, ensure_ascii=False, indent=2),
        )

        try:
            self._validate_endpoint()
            response = await self.client.post(
                self.endpoint_url,
                json={
                    "model": self.config.translation_model,
                    "messages": [{"role": "user", "content": prompt}],
                    "temperature": 1.0,
                },
            )
            payload = self._read_response(response)
            content = self._message_content(payload)
            if not content:
                raise TranslationError("Empty response from API")

            # Parse JSON response - handle potential markdown code blocks
            content = content.strip()
            if content.startswith("```"):
                # Remove markdown code block
                lines = content.split("\n")
                content = "\n".join(lines[1:-1])

            result = json.loads(content)
            if not isinstance(result, dict):
                raise TranslationError("Translation response must be a JSON object")
            if set(result) != set(entries):
                raise TranslationError("Translation response keys do not match the request")
            if any(not isinstance(value, str) or not value.strip() for value in result.values()):
                raise TranslationError("Translation response contains an empty or non-text value")
            for key, source in entries.items():
                if Counter(_FORMAT_PLACEHOLDER.findall(source)) != Counter(
                    _FORMAT_PLACEHOLDER.findall(result[key])
                ):
                    raise TranslationError(
                        f"Translation response changed formatting placeholders for {key!r}"
                    )
            return result

        except TranslationError:
            raise
        except json.JSONDecodeError as e:
            raise TranslationError(f"Failed to parse response: {e}")
        except Exception as e:
            raise TranslationError(f"Translation failed: {e}")

    @staticmethod
    def _read_response(response: httpx.Response) -> dict:
        if response.is_error:
            raise TranslationError(f"Translation endpoint returned HTTP {response.status_code}")
        try:
            payload = response.json()
        except ValueError as e:
            raise TranslationError("Translation endpoint returned invalid JSON") from e
        if not isinstance(payload, dict):
            raise TranslationError("Translation endpoint response must be a JSON object")
        return payload

    @staticmethod
    def _message_content(payload: dict) -> str | None:
        choices = payload.get("choices")
        if not isinstance(choices, list) or not choices:
            raise TranslationError("No choices in API response")
        choice = choices[0]
        message = choice.get("message") if isinstance(choice, dict) else None
        content = message.get("content") if isinstance(message, dict) else None
        if isinstance(content, str):
            return content
        if isinstance(content, list):
            return "".join(
                part.get("text", "")
                for part in content
                if isinstance(part, dict) and isinstance(part.get("text", ""), str)
            )
        return None

    async def translate_all_missing(
        self,
        entries: list["TranslationEntry"],
        target_languages: list[str],
        progress_callback: Optional[Callable[[str, int, int, str], None]] = None,
    ) -> int:
        """Translate all missing entries."""
        total_translated = 0
        batch_size = self.config.batch_size

        for lang_code in target_languages:
            if lang_code == "values":
                continue

            lang_name = self.config.get_language_name(lang_code)

            # Collect entries missing for this language
            missing_entries = {}
            for entry in entries:
                source = entry.get_translation("values")
                if source and not entry.get_translation(lang_code):
                    missing_entries[entry.key] = source

            if not missing_entries:
                continue

            # Translate in batches
            keys = list(missing_entries.keys())
            for i in range(0, len(keys), batch_size):
                batch_keys = keys[i : i + batch_size]
                batch = {k: missing_entries[k] for k in batch_keys}

                if progress_callback:
                    progress_callback(
                        lang_code,
                        i,
                        len(keys),
                        f"Translating to {lang_name}... ({i}/{len(keys)})",
                    )

                try:
                    translations = await self.translate_batch(batch, lang_name)

                    # Update entries
                    for entry in entries:
                        if entry.key in translations:
                            entry.set_translation(lang_code, translations[entry.key])
                            total_translated += 1
                except TranslationError:
                    # Continue with other batches on error
                    continue

        return total_translated
