from __future__ import annotations

import os
from typing import Any

from dotenv import load_dotenv
from google import genai
from google.genai import types

from app.schemas.document import ExtractedInvoice, InvoiceExtractResponse

load_dotenv()

DEFAULT_EXTRACTION_MODEL = os.getenv("GEMINI_MODEL", "gemini-3.5-flash-lite")
FALLBACK_EXTRACTION_MODELS = [
    DEFAULT_EXTRACTION_MODEL,
    "gemini-3.8-flash",
    "gemini-3.5-flash",
]
DEFAULT_EMBEDDING_MODEL = os.getenv("GEMINI_EMBEDDING_MODEL", "gemini-embedding-001")
MAX_EXTRACTION_CHARS = 30000
MAX_EMBEDDING_CHARS = 8000

EXTRACTION_SYSTEM_PROMPT = (
    "You are a precise financial document extraction engine. "
    "Extract invoice fields strictly from the provided document text. "
    "Rules:\n"
    "1. Only extract values explicitly present in the text.\n"
    "2. NEVER guess, infer, calculate, or invent missing values.\n"
    "3. If a field is missing, unreadable, or uncertain, return null (or [] for line_items).\n"
    "4. Return valid JSON matching the requested schema."
)


def extract_invoice_with_ai(
    text: str,
    include_embedding: bool = True,
    client: Any | None = None,
) -> InvoiceExtractResponse:
    """Extract structured invoice JSON and optional text embedding using Gemini."""
    cleaned = (text or "").strip()
    if not cleaned:
        return InvoiceExtractResponse(
            extraction_method="none",
            warnings=["No text available for AI extraction"],
        )

    api_key = os.getenv("GEMINI_API_KEY", "").strip()
    if client is None and not api_key:
        return InvoiceExtractResponse(
            extraction_method="none",
            warnings=["GEMINI_API_KEY is not set; skipped LLM extraction"],
        )

    active_client = client or genai.Client(
        api_key=api_key,
        http_options=types.HttpOptions(timeout=20000),
    )
    warnings: list[str] = []
    structured_data: ExtractedInvoice | None = None
    extraction_method = "none"

    candidate_models = list(dict.fromkeys(FALLBACK_EXTRACTION_MODELS))
    last_error: Exception | None = None

    for model_name in candidate_models:
        try:
            response = active_client.models.generate_content(
                model=model_name,
                contents=f"Document text:\n\n{cleaned[:MAX_EXTRACTION_CHARS]}",
                config=types.GenerateContentConfig(
                    system_instruction=EXTRACTION_SYSTEM_PROMPT,
                    temperature=0.0,
                    response_mime_type="application/json",
                    response_schema=ExtractedInvoice,
                ),
            )
            raw_json = (response.text or "").strip()
            if raw_json:
                structured_data = ExtractedInvoice.model_validate_json(raw_json)
                extraction_method = f"gemini:{model_name}"
                last_error = None
                break
            warnings.append(f"LLM ({model_name}) returned an empty response")
        except Exception as exc:
            last_error = exc
            err_str = str(exc)
            if any(code in err_str for code in ("503", "429", "404", "UNAVAILABLE", "RESOURCE_EXHAUSTED")):
                continue
            break

    if structured_data is None and last_error is not None:
        warnings.append(f"LLM extraction failed: {last_error}")

    embedding: list[float] | None = None
    if include_embedding:
        try:
            embed_resp = active_client.models.embed_content(
                model=DEFAULT_EMBEDDING_MODEL,
                contents=cleaned[:MAX_EMBEDDING_CHARS],
            )
            if embed_resp.embeddings:
                embedding = list(embed_resp.embeddings[0].values)
        except Exception as exc:
            warnings.append(f"Embedding generation failed: {exc}")

    return InvoiceExtractResponse(
        structured_data=structured_data,
        embedding=embedding,
        extraction_method=extraction_method,
        warnings=warnings,
    )


def embed_text_with_ai(text: str, client: Any | None = None) -> tuple[list[float] | None, list[str]]:
    """Generate a vector embedding for search queries or short text."""
    cleaned = (text or "").strip()
    if not cleaned:
        return None, ["No text provided for embedding"]

    api_key = os.getenv("GEMINI_API_KEY", "").strip()
    if client is None and not api_key:
        return None, ["GEMINI_API_KEY is not set; skipped embedding"]

    active_client = client or genai.Client(
        api_key=api_key,
        http_options=types.HttpOptions(timeout=20000),
    )
    try:
        embed_resp = active_client.models.embed_content(
            model=DEFAULT_EMBEDDING_MODEL,
            contents=cleaned[:MAX_EMBEDDING_CHARS],
        )
        if embed_resp.embeddings:
            return list(embed_resp.embeddings[0].values), []
        return None, ["Embedding model returned empty result"]
    except Exception as exc:
        return None, [f"Embedding generation failed: {exc}"]
