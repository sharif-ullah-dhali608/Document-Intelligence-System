# AI-Powered Document Intelligence System — Project Progress & Roadmap

> **Submission Deadline:** 5 Days  
> **Stack:** Spring Boot 4.2.0 (Java 21) + MongoDB Atlas | Python FastAPI (`ai-service`) | React + Vite (`frontend`)

---

## Overall Status

| Area | Status | Notes |
| :--- | :--- | :--- |
| **Backend Core & MongoDB Atlas** | Done (Tasks 3, 4, 5) | Upload, Status, Keyword & Semantic Search, Manual Correction, Reprocess, Cross-Verification, AI Service integration |
| **AI Service (`ai-service`)** | Done (Tasks 1 & 2) | FastAPI app + PDF/OCR/Excel/CSV parsers + Gemini structured JSON & embeddings (`12/12` pytest passing) |
| **Frontend (`frontend`)** | Done (Task 6) | React + Vite dashboard (multi-file upload, live status polling, validation review, manual correction, keyword & semantic search) |
| **Testing & Evaluation** | Done (Task 7) | Backend `10/10` tests + AI Service `12/12` tests + `evaluate.py` + `EVALUATION_REPORT.md` |
| **Docs & Deliverables** | Done (Code & Docs) | `README.md`, `.gitignore`, `docs/ARCHITECTURE.md`, `docs/EVALUATION_REPORT.md` |

---

## Step-by-Step Assignment Checklist

### Task 1 — Document Processing (`ai-service`)
- [x] `ai-service/app/` folder structure (`routers/`, `schemas/`, `services/`) created
- [x] Set up Python virtual environment (`.venv`), FastAPI app (`app/main.py`), and dependencies (`requirements.txt`)
- [x] Digital PDF text extraction (`pymupdf` page-by-page iteration for large multi-page PDFs)
- [x] OCR pipeline for scanned PDFs & images (`JPG`, `PNG`, `TIFF` via `pytesseract` + `Pillow` grayscale/autocontrast/upscale preprocessing) *(note: requires `tesseract` system binary for live OCR)*
- [x] Spreadsheet parsing (`XLSX`, `XLS`, `CSV` via `pandas` + `openpyxl`/`xlrd`, including multiple sheets)
- [x] Corrupted / unsupported / empty file handling (graceful `FAILED` response with error message)
- [x] `POST /api/v1/documents/extract` & `GET /health` endpoints + `pytest` suite (`6/6` passing)

---

### Task 2 — AI Information Extraction (`ai-service`)
- [x] Define Pydantic output schema (`invoice_number`, `invoice_date`, `supplier_name`, `customer_name`, `subtotal`, `tax`, `total`, `currency`, `line_items`)
- [x] Integrate Gemini API (`google-genai`) for structured JSON extraction (`app/services/ai_extractor.py`)
- [x] Enforce strict "no hallucination / no invented values" rule (return `null` when missing or uncertain)
- [x] Generate text embeddings (`gemini-embedding-001`) for semantic search
- [x] Expose `POST /api/v1/documents/extract-invoice` and `POST /api/v1/documents/process` endpoints (`11/11` pytest passing)

---

### Task 3 — Data Validation & Cross-Verification (`backend` + `ai-service`)
- [x] Missing required field checks (`invoiceNumber`, `invoiceDate`, `supplierName`, `currency`, `total`)
- [x] Non-negative numeric checks (`subtotal`, `tax`, `total`)
- [x] Math consistency checks (`subtotal + tax == total`, `sum(lineItems.amount) == subtotal`)
- [x] Duplicate `invoiceNumber` detection in MongoDB
- [x] `needsManualReview` flag and `validationErrors` list stored on `Document`
- [x] **PDF ↔ PDF cross-verification** (total & supplier mismatch detection across matching invoice numbers)
- [x] **PDF ↔ Excel/CSV cross-verification** (matching invoice rows in completed spreadsheets)

---

### Task 4 — Backend API (`backend/document-intelligence`)
- [x] `POST /api/documents/upload` — Multi-file upload (`pdf`, `jpg`, `jpeg`, `png`, `tiff`, `tif`, `xlsx`, `xls`, `csv`)
- [x] `GET /api/documents` — List & filter by `status`, `keyword`, `needsReview`
- [x] `GET /api/documents/{id}` — Get full document & extracted results
- [x] `GET /api/documents/{id}/status` — Get processing status
- [x] `PATCH /api/documents/{id}` — Manual correction with re-validation & cross-verification
- [x] `POST /api/documents/{id}/reprocess` — Failed-job reprocessing
- [x] `POST /api/documents/{id}/cross-verify` & `DELETE /api/documents/{id}`
- [x] `@EnableAsync` background processing connected to Python `ai-service` via `RestClient` (`/api/v1/documents/process`)

---

### Task 5 — Database and Search (`backend` + MongoDB Atlas)
- [x] MongoDB Atlas connected (`spring.mongodb.uri` in `application.properties` / `application-local.properties`)
- [x] `Document` collection schema (`metadata`, `status`, `extractedText`, `structuredData`, `validationErrors`, `needsManualReview`, `processingHistory`, `embedding`)
- [x] Keyword-based search (`DocumentRepository.searchByKeyword` regex across filename, extracted text, invoice number, supplier, customer)
- [x] Semantic search endpoint (`GET /api/documents/search/semantic?q=...` using cosine similarity over embeddings with keyword fallback)

---

### Task 6 — Frontend (`frontend` — React + Vite)
- [x] Vite + React starter app initialized
- [x] Multi-file drag-and-drop upload UI (`PDF`, `JPG`, `PNG`, `TIFF`, `XLSX`, `XLS`, `CSV`)
- [x] Live processing progress & auto-polling view (`PENDING` / `PROCESSING` -> `COMPLETED` / `FAILED`)
- [x] Extracted invoice data & validation errors inspector (`ERROR` & `WARNING` banners + OCR raw text + timeline)
- [x] Manual correction form (`PUT /api/documents/{id}/corrections`), line items editor, Cross-Verify, Reprocess & Delete actions
- [x] Keyword + Semantic AI search interface with similarity score badges (`vite build` passing)

---

### Task 7 — Testing and Evaluation
- [x] Backend context load, service & MockMvc controller tests (`./mvnw test` — `10/10` passing)
- [x] Automated unit & API tests for `ai-service` (`pytest -v` — `12/12` passing: PDF, Excel/CSV, LLM extraction, embeddings, corrupted/unsupported files)
- [x] Labeled dataset evaluation script (`ai-service/evaluate.py`) & metrics report (`docs/EVALUATION_REPORT.md`):
  - [x] Extraction accuracy (`100.0%` on labeled fields)
  - [x] Processing time (`3.67 ms` avg per document)
  - [x] Document success rate (`60.0%` on 3 valid / 2 negative mix)
  - [x] Failure rate (`40.0%` graceful rejection on corrupted/unsupported)

---

## Final Deliverables Checklist
- [x] Root `.gitignore` (exclude `node_modules/`, `target/`, `.venv/`, `uploads/`, `.env`)
- [x] Git repository with clean commits (secrets in gitignored `application-local.properties` & `ai-service/.env`)
- [x] `README.md` with setup & run instructions
- [x] Architecture diagram & database schema (`docs/ARCHITECTURE.md`)
- [x] Working Backend API, AI Service, and Frontend
- [x] Automated tests & test results
- [x] Evaluation report with measured metrics (`docs/EVALUATION_REPORT.md`)
- [ ] Recorded walkthrough video of the working application
- [x] AI prompts & disclosure of AI-assisted development (`docs/ARCHITECTURE.md`)

---

## Implemented Backend Files Reference
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/DocumentIntelligenceApplication.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/model/Document.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/repository/DocumentRepository.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/service/DocumentService.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/controller/DocumentController.java`
- `backend/document-intelligence/src/main/resources/application.properties`
