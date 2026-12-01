from fastapi import APIRouter, File, Query, UploadFile

from app.schemas.document import (
    DocumentProcessResponse,
    EmbedRequest,
    EmbedResponse,
    InvoiceExtractRequest,
    InvoiceExtractResponse,
)
from app.services.ai_extractor import embed_text_with_ai, extract_invoice_with_ai
from app.services.document_processor import process_document

router = APIRouter(prefix="/api/v1/documents", tags=["documents"])


@router.post("/extract", response_model=DocumentProcessResponse)
async def extract_document(file: UploadFile = File(...)) -> DocumentProcessResponse:
    content = await file.read()
    return process_document(file.filename or "unnamed", content)


@router.post("/extract-invoice", response_model=InvoiceExtractResponse)
def extract_invoice(request: InvoiceExtractRequest) -> InvoiceExtractResponse:
    return extract_invoice_with_ai(
        text=request.text,
        include_embedding=request.include_embedding,
    )


@router.post("/process", response_model=DocumentProcessResponse)
async def process_and_extract_document(
    file: UploadFile = File(...),
    include_embedding: bool = Query(default=True),
) -> DocumentProcessResponse:
    content = await file.read()
    doc_result = process_document(file.filename or "unnamed", content)
    if doc_result.status == "FAILED" or not doc_result.extracted_text.strip():
        return doc_result

    ai_result = extract_invoice_with_ai(
        text=doc_result.extracted_text,
        include_embedding=include_embedding,
    )
    doc_result.structured_data = ai_result.structured_data
    doc_result.embedding = ai_result.embedding
    doc_result.extraction_method = ai_result.extraction_method
    doc_result.warnings.extend(ai_result.warnings)
    return doc_result


@router.post("/embed", response_model=EmbedResponse)
def embed_text(request: EmbedRequest) -> EmbedResponse:
    embedding, warnings = embed_text_with_ai(request.text)
    return EmbedResponse(embedding=embedding, warnings=warnings)
