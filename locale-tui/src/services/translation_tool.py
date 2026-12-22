"""Shared validation for the model-callable translation interface."""

from typing import TYPE_CHECKING

from services.translator import TranslationError

if TYPE_CHECKING:
    from config import Config


MAX_TRANSLATION_VALUE_CHARS = 12_000
MAX_TRANSLATION_BATCH_CHARS = 48_000


def validate_translation_request(
    config: "Config", target_language: str, entries: object
) -> tuple[str, dict[str, str]]:
    """Validate a bounded translation request and resolve its display language."""
    language = next(
        (
            item
            for item in config.languages
            if item.code == target_language and not item.is_source
        ),
        None,
    )
    if language is None:
        raise TranslationError("Target language must be a configured non-source locale")
    if not isinstance(entries, dict) or not entries:
        raise TranslationError("entries must be a non-empty JSON object")
    if len(entries) > config.batch_size:
        raise TranslationError(f"A request may contain at most {config.batch_size} entries")

    clean: dict[str, str] = {}
    total_chars = 0
    for key, value in entries.items():
        if not isinstance(key, str) or not key.strip():
            raise TranslationError("Translation keys must be non-empty strings")
        if not isinstance(value, str) or not value.strip():
            raise TranslationError(f"Source text for {key!r} must be a non-empty string")
        if len(value) > MAX_TRANSLATION_VALUE_CHARS:
            raise TranslationError(
                f"Source text for {key!r} exceeds {MAX_TRANSLATION_VALUE_CHARS} characters"
            )
        total_chars += len(key) + len(value)
        clean[key] = value

    if total_chars > MAX_TRANSLATION_BATCH_CHARS:
        raise TranslationError(
            f"The total request must not exceed {MAX_TRANSLATION_BATCH_CHARS} characters"
        )
    return language.name, clean
