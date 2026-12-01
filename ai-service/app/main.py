from fastapi import FastAPI

from app.routers import documents

app = FastAPI(
    title="Document Intelligence AI Service",
    description="Document processing, OCR, spreadsheet parsing, and AI extraction service",
    version="0.1.0",
)

app.include_router(documents.router)


@app.get("/health")
def health_check() -> dict[str, str]:
    return {"status": "ok"}
