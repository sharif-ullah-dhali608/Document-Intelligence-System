import json
from types import SimpleNamespace

import pymupdf
from fastapi.testclient import TestClient

from app.main import app
from app.services.ai_extractor import extract_invoice_with_ai

client = TestClient(app)


class _FakeModels:
    def __init__(self, payload: dict, embedding: list[float] | None = None) -> None:
        self._payload = payload
        self._embedding = embedding or [0.1, 0.2, 0.3]

    def generate_content(self, **kwargs):
        return SimpleNamespace(text=json.dumps(self._payload))

    def embed_content(self, **kwargs):
        return SimpleNamespace(embeddings=[SimpleNamespace(values=self._embedding)])


class _FakeGenAIClient:
    def __init__(self, payload: dict, embedding: list[float] | None = None) -> None:
        self.models = _FakeModels(payload, embedding)


def test_extract_invoice_empty_text() -> None:
    result = extract_invoice_with_ai("   ")
    assert result.structured_data is None
    assert result.extraction_method == "none"
    assert "No text available" in result.warnings[0]


def test_extract_invoice_without_api_key(monkeypatch) -> None:
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)
    result = extract_invoice_with_ai("Invoice #INV-101 Total: 500 USD")
    assert result.structured_data is None
    assert result.extraction_method == "none"
    assert any("GEMINI_API_KEY" in w for w in result.warnings)


def test_extract_invoice_preserves_nulls_without_inventing() -> None:
    fake_payload = {
        "invoice_number": "INV-900",
        "invoice_date": "2026-12-01",
        "supplier_name": "CareGuide Corp",
        "customer_name": None,
        "subtotal": 200.0,
        "tax": None,
        "total": 200.0,
        "currency": "USD",
        "line_items": [
            {"description": "API Setup", "quantity": 1.0, "unit_price": 200.0, "amount": 200.0}
        ],
    }
    fake_client = _FakeGenAIClient(fake_payload, [0.25, 0.75])
    result = extract_invoice_with_ai("Invoice INV-900 CareGuide Corp 200 USD", client=fake_client)

    assert result.structured_data is not None
    assert result.structured_data.invoice_number == "INV-900"
    assert result.structured_data.customer_name is None
    assert result.structured_data.tax is None
    assert result.structured_data.total == 200.0
    assert len(result.structured_data.line_items) == 1
    assert result.embedding == [0.25, 0.75]
    assert result.extraction_method.startswith("gemini:")


def test_extract_invoice_endpoint(monkeypatch) -> None:
    fake_payload = {
        "invoice_number": "INV-55",
        "invoice_date": None,
        "supplier_name": "Acme Ltd",
        "customer_name": None,
        "subtotal": None,
        "tax": None,
        "total": 99.5,
        "currency": "USD",
        "line_items": [],
    }
    monkeypatch.setattr(
        "app.routers.documents.extract_invoice_with_ai",
        lambda text, include_embedding=True: extract_invoice_with_ai(
            text, include_embedding=include_embedding, client=_FakeGenAIClient(fake_payload)
        ),
    )

    response = client.post(
        "/api/v1/documents/extract-invoice",
        json={"text": "Invoice INV-55 from Acme Ltd Total 99.5 USD"},
    )
    assert response.status_code == 200
    body = response.json()
    assert body["structured_data"]["invoice_number"] == "INV-55"
    assert body["structured_data"]["tax"] is None
    assert body["structured_data"]["total"] == 99.5


def test_process_endpoint_full_pipeline(monkeypatch) -> None:
    fake_payload = {
        "invoice_number": "INV-777",
        "invoice_date": "2026-12-01",
        "supplier_name": "Dhaka Supplies",
        "customer_name": "CareGuide",
        "subtotal": 100.0,
        "tax": 15.0,
        "total": 115.0,
        "currency": "BDT",
        "line_items": [],
    }
    monkeypatch.setattr(
        "app.routers.documents.extract_invoice_with_ai",
        lambda text, include_embedding=True: extract_invoice_with_ai(
            text, include_embedding=include_embedding, client=_FakeGenAIClient(fake_payload)
        ),
    )

    pdf_doc = pymupdf.open()
    page = pdf_doc.new_page()
    page.insert_text((72, 72), "Invoice INV-777 Dhaka Supplies Total 115.0 BDT")
    pdf_bytes = pdf_doc.tobytes()
    pdf_doc.close()

    response = client.post(
        "/api/v1/documents/process",
        files={"file": ("invoice.pdf", pdf_bytes, "application/pdf")},
    )
    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "COMPLETED"
    assert body["structured_data"]["invoice_number"] == "INV-777"
    assert body["structured_data"]["total"] == 115.0
    assert body["embedding"] == [0.1, 0.2, 0.3]


def test_embed_endpoint(monkeypatch) -> None:
    monkeypatch.setattr(
        "app.routers.documents.embed_text_with_ai",
        lambda text: ([0.5, 0.6, 0.7], []),
    )
    response = client.post("/api/v1/documents/embed", json={"text": "watch invoice"})
    assert response.status_code == 200
    body = response.json()
    assert body["embedding"] == [0.5, 0.6, 0.7]
    assert body["warnings"] == []
