# AI-Powered Document Intelligence System

An automated document processing, AI information extraction, validation, and search system for business financial documents (invoices, receipts, scanned PDFs, images, Excel spreadsheets, and CSV files).

---

## Architecture Overview

```text
document-intelligence-system/
├── backend/
│   └── document-intelligence/   # Spring Boot 4.2.0 (Java 21) REST API + MongoDB Atlas
├── ai-service/                  # Python FastAPI service for OCR, PDF/Excel parsing & LLM extraction
├── frontend/                    # React + Vite web interface
└── docs/
    └── PROJECT_PROGRESS.md      # Step-by-step assignment progress & checklist
```

---

## Tech Stack

- **Backend:** Java 21, Spring Boot 4.2.0, Spring Data MongoDB, Lombok, Maven
- **Database:** MongoDB Atlas (`doc_intelligence`)
- **AI Service:** Python 3.13, FastAPI, PyMuPDF, Pillow, pytesseract, pandas, openpyxl, xlrd, Google GenAI (`gemini-3.8-flash` & `gemini-embedding-001`)
- **Frontend:** React 19, Vite 8, Lucide Icons (`http://localhost:5173` with `/api` proxy to `:8080`)

---

## Setup & Running Locally

### 1. Prerequisites
- Java 21+
- Maven Wrapper (`./mvnw`, included)
- Node.js 18+ & npm
- Python 3.10+ (for `ai-service`)
- MongoDB Atlas connection URI

### 2. Backend (`backend/document-intelligence`)

Configure MongoDB in `backend/document-intelligence/src/main/resources/application.properties` (or via environment variable `SPRING_MONGODB_URI`):

```properties
spring.application.name=document-intelligence
spring.mongodb.uri=mongodb+srv://<username>:<password>@<cluster-url>/doc_intelligence?retryWrites=true&w=majority
spring.servlet.multipart.max-file-size=50MB
spring.servlet.multipart.max-request-size=100MB
app.upload.dir=uploads
```

Run the backend:
```bash
cd backend/document-intelligence
./mvnw spring-boot:run
```

Run backend tests:
```bash
cd backend/document-intelligence
./mvnw test
```

### 3. AI Service (`ai-service`)
```bash
cd ai-service
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
export GEMINI_API_KEY="your-gemini-api-key"
.venv/bin/uvicorn app.main:app --reload --port 8000
```
*(For live OCR on scanned PDFs/images, install Tesseract OCR on macOS: `brew install tesseract`.)*

AI Service endpoints (`http://localhost:8000`):
- `GET /health` — Health check
- `POST /api/v1/documents/extract` — Extract raw text from PDF, image, Excel, or CSV
- `POST /api/v1/documents/extract-invoice` — Extract structured invoice JSON & embedding from text
- `POST /api/v1/documents/process` — Full pipeline: upload file -> text/OCR -> structured invoice JSON & embedding
- `POST /api/v1/documents/embed` — Generate vector embedding for semantic search queries

Run AI Service tests:
```bash
cd ai-service
.venv/bin/pytest -v
```

### 4. Frontend (`frontend`)
```bash
cd frontend
npm install
npm run dev
```

---

## Backend REST API Endpoints

Base URL: `http://localhost:8080/api/documents`

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/documents/upload` | Upload one or more files (`multipart/form-data`, key: `files`) |
| `GET` | `/api/documents` | List documents (optional query params: `status`, `keyword`, `needsReview`) |
| `GET` | `/api/documents/search` | Keyword search (`q`) across filename, extracted text, invoice number, supplier, customer |
| `GET` | `/api/documents/search/semantic` | Semantic search (`q`, optional `limit`) using vector embeddings with keyword fallback |
| `GET` | `/api/documents/{id}` | Get full document details and extracted data |
| `GET` | `/api/documents/{id}/status` | Get processing status of a document |
| `GET` | `/api/documents/{id}/results` | Get extracted text, structured data, and validation errors |
| `PATCH` / `PUT` | `/api/documents/{id}` or `/api/documents/{id}/corrections` | Submit manual corrections for extracted invoice fields & re-validate |
| `POST` | `/api/documents/{id}/reprocess` | Reprocess a failed or existing document |
| `POST` | `/api/documents/{id}/cross-verify` | Run PDF↔PDF and PDF↔Excel/CSV cross-verification |
| `DELETE` | `/api/documents/{id}` | Delete a document and its stored file |

Supported file formats: `PDF`, `JPG`, `JPEG`, `PNG`, `TIFF`, `XLSX`, `XLS`, `CSV`.

---

## Documentation & Deliverables

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — System architecture diagram, MongoDB schema, AI prompts & disclosure
- [docs/EVALUATION_REPORT.md](docs/EVALUATION_REPORT.md) — Automated test results & labeled dataset evaluation metrics
- [docs/PROJECT_PROGRESS.md](docs/PROJECT_PROGRESS.md) — Task-by-task implementation checklist
