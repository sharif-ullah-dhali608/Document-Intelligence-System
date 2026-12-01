import io

import pymupdf
import pandas as pd
from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health_check() -> None:
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_extract_digital_multipage_pdf() -> None:
    pdf_doc = pymupdf.open()
    page1 = pdf_doc.new_page()
    page1.insert_text((72, 72), "Invoice Number: INV-1001\nSupplier: CareGuide Corp\nTotal: 250.00 USD")
    page2 = pdf_doc.new_page()
    page2.insert_text((72, 72), "Page 2 Line Items: Consulting Service 250.00 USD")
    pdf_bytes = pdf_doc.tobytes()
    pdf_doc.close()

    response = client.post(
        "/api/v1/documents/extract",
        files={"file": ("invoice.pdf", pdf_bytes, "application/pdf")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "COMPLETED"
    assert data["file_type"] == "PDF"
    assert data["page_count"] == 2
    assert data["ocr_used"] is False
    assert "INV-1001" in data["extracted_text"]
    assert "Page 2 Line Items" in data["extracted_text"]


def test_extract_csv() -> None:
    csv_bytes = b"invoice_number,total,currency\nINV-2001,500.00,USD\n"
    response = client.post(
        "/api/v1/documents/extract",
        files={"file": ("invoices.csv", csv_bytes, "text/csv")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "COMPLETED"
    assert data["file_type"] == "CSV"
    assert data["sheet_names"] == ["csv"]
    assert "INV-2001" in data["extracted_text"]


def test_extract_multisheet_xlsx() -> None:
    buffer = io.BytesIO()
    with pd.ExcelWriter(buffer, engine="openpyxl") as writer:
        pd.DataFrame([{"invoice": "INV-1", "total": 100}]).to_excel(writer, sheet_name="Summary", index=False)
        pd.DataFrame([{"item": "Paper", "amount": 100}]).to_excel(writer, sheet_name="LineItems", index=False)

    response = client.post(
        "/api/v1/documents/extract",
        files={"file": ("report.xlsx", buffer.getvalue(), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "COMPLETED"
    assert data["file_type"] == "XLSX"
    assert data["sheet_names"] == ["Summary", "LineItems"]
    assert "INV-1" in data["extracted_text"]
    assert "Paper" in data["extracted_text"]


def test_corrupted_pdf_returns_failed() -> None:
    response = client.post(
        "/api/v1/documents/extract",
        files={"file": ("broken.pdf", b"not-a-valid-pdf", "application/pdf")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "FAILED"
    assert data["error_message"] is not None


def test_unsupported_extension_returns_failed() -> None:
    response = client.post(
        "/api/v1/documents/extract",
        files={"file": ("notes.txt", b"hello", "text/plain")},
    )
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "FAILED"
    assert "Unsupported file type" in data["error_message"]
