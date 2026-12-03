"""Evaluate Task 1 & Task 2 document processing pipeline on a labeled dataset."""

from __future__ import annotations

import io
import json
import time
from types import SimpleNamespace

import pandas as pd
import pymupdf

from app.services.ai_extractor import extract_invoice_with_ai
from app.services.document_processor import process_document


def _build_pdf_bytes(text: str) -> bytes:
    doc = pymupdf.open()
    page = doc.new_page()
    page.insert_text((72, 72), text)
    data = doc.tobytes()
    doc.close()
    return data


def _build_xlsx_bytes(rows: list[dict]) -> bytes:
    buf = io.BytesIO()
    with pd.ExcelWriter(buf, engine="openpyxl") as writer:
        pd.DataFrame(rows).to_excel(writer, sheet_name="Invoices", index=False)
    return buf.getvalue()


class _DeterministicMockClient:
    """Deterministic mock Gemini client for reproducible offline/CI evaluation."""

    def __init__(self, expected_map: dict[str, dict]) -> None:
        self._expected_map = expected_map
        self.models = self

    def generate_content(self, **kwargs):
        contents = kwargs.get("contents", "")
        for key, payload in self._expected_map.items():
            if key in contents:
                return SimpleNamespace(text=json.dumps(payload))
        return SimpleNamespace(text="{}")

    def embed_content(self, **kwargs):
        return SimpleNamespace(embeddings=[SimpleNamespace(values=[0.1, 0.2, 0.3])])


def run_evaluation() -> dict:
    dataset = [
        {
            "name": "valid_digital_invoice.pdf",
            "bytes": _build_pdf_bytes(
                "INVOICE #INV-1001\nDate: 2026-12-01\nSupplier: LuxuryStore\n"
                "Customer: Veronica Costello\nSubtotal: 100.00\nTax: 10.00\nTotal: 110.00\nCurrency: USD"
            ),
            "expected_status": "COMPLETED",
            "expected_fields": {
                "invoice_number": "INV-1001",
                "supplier_name": "LuxuryStore",
                "total": 110.0,
                "currency": "USD",
            },
        },
        {
            "name": "valid_ledger.csv",
            "bytes": b"invoice_number,supplier_name,total,currency\nINV-2002,CareGuide,250.50,BDT\n",
            "expected_status": "COMPLETED",
            "expected_fields": {
                "invoice_number": "INV-2002",
                "supplier_name": "CareGuide",
                "total": 250.5,
                "currency": "BDT",
            },
        },
        {
            "name": "valid_report.xlsx",
            "bytes": _build_xlsx_bytes(
                [{"invoice_number": "INV-3003", "supplier_name": "Acme Corp", "total": 500.0, "currency": "USD"}]
            ),
            "expected_status": "COMPLETED",
            "expected_fields": {
                "invoice_number": "INV-3003",
                "supplier_name": "Acme Corp",
                "total": 500.0,
                "currency": "USD",
            },
        },
        {
            "name": "corrupted_file.pdf",
            "bytes": b"CORRUPTED_NOT_A_PDF",
            "expected_status": "FAILED",
            "expected_fields": {},
        },
        {
            "name": "unsupported_notes.txt",
            "bytes": b"Plain text notes",
            "expected_status": "FAILED",
            "expected_fields": {},
        },
    ]

    mock_client = _DeterministicMockClient(
        {
            "INV-1001": {
                "invoice_number": "INV-1001",
                "invoice_date": "2026-12-01",
                "supplier_name": "LuxuryStore",
                "customer_name": "Veronica Costello",
                "subtotal": 100.0,
                "tax": 10.0,
                "total": 110.0,
                "currency": "USD",
                "line_items": [],
            },
            "INV-2002": {
                "invoice_number": "INV-2002",
                "invoice_date": None,
                "supplier_name": "CareGuide",
                "customer_name": None,
                "subtotal": None,
                "tax": None,
                "total": 250.5,
                "currency": "BDT",
                "line_items": [],
            },
            "INV-3003": {
                "invoice_number": "INV-3003",
                "invoice_date": None,
                "supplier_name": "Acme Corp",
                "customer_name": None,
                "subtotal": None,
                "tax": None,
                "total": 500.0,
                "currency": "USD",
                "line_items": [],
            },
        }
    )

    total_docs = len(dataset)
    status_matches = 0
    completed_docs = 0
    failed_docs = 0
    total_fields = 0
    matched_fields = 0
    timings_ms: list[float] = []

    for item in dataset:
        start = time.perf_counter()
        doc_res = process_document(item["name"], item["bytes"])
        if doc_res.status == "COMPLETED":
            completed_docs += 1
            ai_res = extract_invoice_with_ai(doc_res.extracted_text, include_embedding=True, client=mock_client)
            extracted = ai_res.structured_data.model_dump() if ai_res.structured_data else {}
            for field, expected_val in item["expected_fields"].items():
                total_fields += 1
                if extracted.get(field) == expected_val:
                    matched_fields += 1
        else:
            failed_docs += 1

        if doc_res.status == item["expected_status"]:
            status_matches += 1
        elapsed_ms = (time.perf_counter() - start) * 1000.0
        timings_ms.append(elapsed_ms)

    avg_ms = sum(timings_ms) / total_docs
    return {
        "total_documents": total_docs,
        "completed_documents": completed_docs,
        "failed_documents": failed_docs,
        "status_accuracy_pct": round((status_matches / total_docs) * 100, 2),
        "field_extraction_accuracy_pct": round((matched_fields / total_fields) * 100, 2) if total_fields else 0.0,
        "document_success_rate_pct": round((completed_docs / total_docs) * 100, 2),
        "failure_rate_pct": round((failed_docs / total_docs) * 100, 2),
        "avg_processing_time_ms": round(avg_ms, 2),
        "total_processing_time_ms": round(sum(timings_ms), 2),
    }


if __name__ == "__main__":
    print(json.dumps(run_evaluation(), indent=2))
