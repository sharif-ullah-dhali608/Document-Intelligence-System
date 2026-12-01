# AI-Powered Document Intelligence System — Project Progress & Roadmap

> **Submission Deadline:** 5 Days  
> **Stack:** Spring Boot 4.2.0 (Java 21) + MongoDB Atlas | Python FastAPI (`ai-service`) | React + Vite (`frontend`)

---

## Overall Status

| Area | Status | Notes |
| :--- | :--- | :--- |
| **Backend Core & MongoDB Atlas** | In Progress (Foundation Done) | Upload, Status, Search, Manual Correction, Reprocess APIs + MongoDB Atlas connected |
| **AI Service (`ai-service`)** | Not Started | Folder structure (`routers/`, `schemas/`, `services/`) ready |
| **Frontend (`frontend`)** | Starter Only | Vite + React template initialized |
| **Testing & Evaluation** | Initial | `DocumentIntelligenceApplicationTests.contextLoads()` passing |
| **Docs & Deliverables** | In Progress | `docs/PROJECT_PROGRESS.md` created |

---

## Step-by-Step Assignment Checklist

### Task 1 — Document Processing (`ai-service`)
- [x] `ai-service/app/` folder structure (`routers/`, `schemas/`, `services/`) created
- [ ] Set up Python virtual environment, FastAPI app, and dependencies (`requirements.txt`)
- [ ] Digital PDF text extraction (handle multi-page PDFs ~1000 pages safely via streaming/chunking)
- [ ] OCR pipeline for scanned PDFs & images (`JPG`, `PNG`, `TIFF`) with preprocessing for poor image quality
- [ ] Spreadsheet parsing (`XLSX`, `XLS`, `CSV`) including multiple sheets
- [ ] Corrupted / unreadable file handling (graceful failure reporting without crashing)

---

### Task 2 — AI Information Extraction (`ai-service`)
- [ ] Define Pydantic output schema (`invoice_number`, `invoice_date`, `supplier_name`, `customer_name`, `subtotal`, `tax`, `total`, `currency`, `line_items`)
- [ ] Integrate LLM API for structured JSON extraction
- [ ] Enforce strict "no hallucination / no invented values" rule (return `null` when missing or uncertain)
- [ ] Generate text embeddings for semantic search

---

### Task 3 — Data Validation & Cross-Verification (`backend` + `ai-service`)
- [x] Missing required field checks (`invoiceNumber`, `invoiceDate`, `supplierName`, `currency`, `total`)
- [x] Non-negative numeric checks (`subtotal`, `tax`, `total`)
- [x] Math consistency checks (`subtotal + tax == total`, `sum(lineItems.amount) == subtotal`)
- [x] Duplicate `invoiceNumber` detection in MongoDB
- [x] `needsManualReview` flag and `validationErrors` list stored on `Document`
- [ ] **PDF ↔ PDF cross-verification**
- [ ] **PDF ↔ Excel/CSV cross-verification**

---

### Task 4 — Backend API (`backend/document-intelligence`)
- [x] `POST /api/documents/upload` — Multi-file upload (`pdf`, `jpg`, `jpeg`, `png`, `tiff`, `tif`, `xlsx`, `xls`, `csv`)
- [x] `GET /api/documents` — List & filter by `status`, `keyword`, `needsReview`
- [x] `GET /api/documents/{id}` — Get full document & extracted results
- [x] `GET /api/documents/{id}/status` — Get processing status
- [x] `PATCH /api/documents/{id}` — Manual correction with re-validation
- [x] `POST /api/documents/{id}/reprocess` — Failed-job reprocessing
- [x] `@EnableAsync` background processing skeleton (`DocumentService.processDocumentAsync`)
- [ ] Connect `processDocumentAsync` to Python `ai-service` via HTTP (`RestClient`)
- [ ] *(Optional)* `DELETE /api/documents/{id}` and original file preview/download endpoint

---

### Task 5 — Database and Search (`backend` + MongoDB Atlas)
- [x] MongoDB Atlas connected (`spring.mongodb.uri` in `application.properties`)
- [x] `Document` collection schema (`metadata`, `status`, `extractedText`, `structuredData`, `validationErrors`, `needsManualReview`, `processingHistory`, `embedding`)
- [x] Keyword-based search (`DocumentRepository.searchByKeyword` regex across filename, extracted text, invoice number, supplier, customer)
- [ ] Semantic search endpoint (`GET /api/documents/search/semantic?q=...` using embeddings / vector similarity)

---

### Task 6 — Frontend (`frontend` — React + Vite)
- [x] Vite + React starter app initialized
- [ ] Multi-file drag-and-drop upload UI
- [ ] Live processing progress & status polling view
- [ ] Extracted invoice data & validation errors inspector
- [ ] Manual correction form (`PATCH /api/documents/{id}`) & reprocess button
- [ ] Keyword + semantic search interface

---

### Task 7 — Testing and Evaluation
- [x] Backend context load test (`./mvnw test` — `1/1` passing)
- [ ] Automated unit & integration tests for `backend` (`MockMvc`, validation rules, cross-verification, failure cases)
- [ ] Automated tests for `ai-service` (PDF, OCR, Excel/CSV, LLM extraction, corrupted files)
- [ ] Labeled dataset evaluation script & metrics report:
  - [ ] Extraction accuracy
  - [ ] Processing time
  - [ ] Document success rate
  - [ ] Failure rate

---

## Final Deliverables Checklist
- [ ] Root `.gitignore` (exclude `node_modules/`, `target/`, `.venv/`, `uploads/`, `.env`)
- [ ] Git repository with clean commits (and secrets moved to env vars like `${MONGODB_URI}`)
- [ ] `README.md` with setup & run instructions
- [ ] Architecture diagram & database schema (`docs/`)
- [ ] Working Backend API, AI Service, and Frontend
- [ ] Automated tests & test results
- [ ] Evaluation report with measured metrics
- [ ] Recorded walkthrough video of the working application
- [ ] AI prompts & disclosure of AI-assisted development

---

## Implemented Backend Files Reference
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/DocumentIntelligenceApplication.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/model/Document.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/repository/DocumentRepository.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/service/DocumentService.java`
- `backend/document-intelligence/src/main/java/com/careguide/document_intelligence/controller/DocumentController.java`
- `backend/document-intelligence/src/main/resources/application.properties`
