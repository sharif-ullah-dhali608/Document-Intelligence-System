# System Architecture, Database Schema & AI Disclosure

## 1. System Architecture

```mermaid
flowchart LR
    User["User / Reviewer (Browser)"] -->|HTTP :5173| Frontend["React + Vite Frontend"]
    Frontend -->|/api proxy :8080| Backend["Spring Boot 4.2.0 Backend"]
    Backend -->|Async RestClient :8000| AIService["Python FastAPI AI Service"]
    AIService -->|PyMuPDF / Tesseract / Pandas| Parsers["Document & OCR Parsers"]
    AIService -->|google-genai| Gemini["Gemini API (Flash & Embedding)"]
    Backend -->|Spring Data MongoDB| MongoDB[("MongoDB Atlas: doc_intelligence")]
```

---

## 2. MongoDB Database Schema (`documents` collection)

| Field | Type | Description |
| :--- | :--- | :--- |
| `_id` | `String` | Unique document ID |
| `fileName`, `contentType`, `fileType`, `fileSize`, `storagePath` | `String` / `Number` | File metadata and local storage path |
| `status` | `Enum` | `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED` |
| `errorMessage` | `String` | Error reason when processing fails |
| `extractedText` | `String` | Raw digital PDF, OCR, or spreadsheet text |
| `structuredData` | `Object` (`ExtractedInvoice`) | `invoiceNumber`, `invoiceDate`, `supplierName`, `customerName`, `subtotal`, `tax`, `total`, `currency`, `lineItems[]` |
| `validationErrors` | `Array` (`ValidationError`) | `field`, `code`, `message`, `severity` (`ERROR` / `WARNING`) |
| `needsManualReview` | `Boolean` | `true` if any validation or cross-verification error exists |
| `processingHistory` | `Array` (`ProcessingEvent`) | `status`, `message`, `timestamp` audit trail |
| `embedding` | `Array<Double>` | `3072`-dim vector from `gemini-embedding-001` for semantic search |
| `uploadedAt`, `updatedAt` | `Instant` | Timestamps |

---

## 3. AI Prompts & AI-Assisted Development Disclosure

### Extraction System Prompt (`ai-service/app/services/ai_extractor.py`)
```text
You are a precise financial document extraction engine.
Extract invoice fields strictly from the provided document text.
Rules:
1. Only extract values explicitly present in the text.
2. NEVER guess, infer, calculate, or invent missing values.
3. If a field is missing, unreadable, or uncertain, return null (or [] for line_items).
4. Return valid JSON matching the requested schema.
```

### AI-Assisted Development Disclosure
- **AI Coding Assistant:** Used for scaffolding Spring Boot REST/MongoDB boilerplate, FastAPI document/OCR/Gemini pipelines, React + Vite dashboard components, unit tests, and documentation.
- **Runtime AI Models:** Google Gemini (`gemini-3.5-flash-lite` / `gemini-3.8-flash` / `gemini-3.5-flash` fallback chain) for structured JSON extraction and `gemini-embedding-001` for semantic search embeddings.
