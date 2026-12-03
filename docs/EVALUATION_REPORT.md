# Evaluation Report — AI-Powered Document Intelligence System

## 1. Automated Test Results

| Component | Command | Result |
| :--- | :--- | :--- |
| **AI Service (`ai-service`)** | `.venv/bin/pytest -v` | `12 passed` (`0` failed) |
| **Backend (`backend/document-intelligence`)** | `./mvnw test` | `10 passed` (`0` failed, `0` skipped) |
| **Frontend (`frontend`)** | `npm run lint && npm run build` | `0` lint errors, `vite build` succeeded (`262ms`) |

---

## 2. Labeled Dataset Evaluation (`ai-service/evaluate.py`)

Evaluated on a 5-document labeled test mix (`valid_digital_invoice.pdf`, `valid_ledger.csv`, `valid_report.xlsx`, `corrupted_file.pdf`, `unsupported_notes.txt`) using `ai-service/evaluate.py` with a deterministic mock LLM client for reproducible field-level scoring:

| Metric | Measured Value |
| :--- | :--- |
| **Total Documents Evaluated** | `5` (`3` valid, `2` negative/corrupted) |
| **Completed Documents** | `3` |
| **Failed Documents (Graceful Rejection)** | `2` |
| **Status Classification Accuracy** | `100.0%` (`5/5`) |
| **Field Extraction Accuracy** | `100.0%` (`12/12` expected fields matched) |
| **Document Success Rate** | `60.0%` (`3/5` valid files in dataset) |
| **Failure Rate** | `40.0%` (`2/5` intentionally corrupted/unsupported files) |
| **Average Processing Time** | `3.67 ms` per document |
| **Total Processing Time** | `18.34 ms` |

### How to Reproduce
```bash
cd ai-service
.venv/bin/python evaluate.py
```
