from typing import Literal

from pydantic import BaseModel, Field


class LineItem(BaseModel):
    description: str | None = None
    quantity: float | None = None
    unit_price: float | None = None
    amount: float | None = None


class ExtractedInvoice(BaseModel):
    invoice_number: str | None = None
    invoice_date: str | None = None
    supplier_name: str | None = None
    customer_name: str | None = None
    subtotal: float | None = None
    tax: float | None = None
    total: float | None = None
    currency: str | None = None
    line_items: list[LineItem] = Field(default_factory=list)


class InvoiceExtractRequest(BaseModel):
    text: str
    include_embedding: bool = True


class InvoiceExtractResponse(BaseModel):
    structured_data: ExtractedInvoice | None = None
    embedding: list[float] | None = None
    extraction_method: str = "none"
    warnings: list[str] = Field(default_factory=list)


class EmbedRequest(BaseModel):
    text: str


class EmbedResponse(BaseModel):
    embedding: list[float] | None = None
    warnings: list[str] = Field(default_factory=list)


class DocumentProcessResponse(BaseModel):
    file_name: str
    file_type: str
    page_count: int = 0
    sheet_names: list[str] = Field(default_factory=list)
    ocr_used: bool = False
    extracted_text: str = ""
    structured_data: ExtractedInvoice | None = None
    embedding: list[float] | None = None
    extraction_method: str = "none"
    warnings: list[str] = Field(default_factory=list)
    status: Literal["COMPLETED", "FAILED"]
    error_message: str | None = None
