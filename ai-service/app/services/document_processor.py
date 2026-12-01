from __future__ import annotations

import io
from pathlib import Path
from typing import Iterable

import pymupdf
import pandas as pd
import pytesseract
from PIL import Image, ImageOps, ImageSequence

from app.schemas.document import DocumentProcessResponse

SUPPORTED_EXTENSIONS = {"pdf", "jpg", "jpeg", "png", "tiff", "tif", "xlsx", "xls", "csv"}
IMAGE_EXTENSIONS = {"jpg", "jpeg", "png", "tiff", "tif"}
SPREADSHEET_EXTENSIONS = {"xlsx", "xls", "csv"}
MIN_DIGITAL_TEXT_CHARS = 20


def process_document(file_name: str, content: bytes) -> DocumentProcessResponse:
    """Extract text from PDF, image (OCR), Excel, or CSV bytes with graceful error handling."""
    extension = Path(file_name).suffix.lstrip(".").lower()
    if extension not in SUPPORTED_EXTENSIONS:
        return DocumentProcessResponse(
            file_name=file_name,
            file_type=extension.upper() or "UNKNOWN",
            status="FAILED",
            error_message=f"Unsupported file type: {extension or 'none'}",
        )

    if not content:
        return DocumentProcessResponse(
            file_name=file_name,
            file_type=extension.upper(),
            status="FAILED",
            error_message="Uploaded file is empty",
        )

    try:
        if extension == "pdf":
            return _process_pdf(file_name, content)
        if extension in IMAGE_EXTENSIONS:
            return _process_image(file_name, extension, content)
        if extension in SPREADSHEET_EXTENSIONS:
            return _process_spreadsheet(file_name, extension, content)
    except Exception as exc:
        return DocumentProcessResponse(
            file_name=file_name,
            file_type=extension.upper(),
            status="FAILED",
            error_message=f"Corrupted or unreadable file: {exc}",
        )

    return DocumentProcessResponse(
        file_name=file_name,
        file_type=extension.upper(),
        status="FAILED",
        error_message="Unhandled file type",
    )


def _process_pdf(file_name: str, content: bytes) -> DocumentProcessResponse:
    warnings: list[str] = []
    ocr_used = False
    page_texts: list[str] = []

    with pymupdf.open(stream=content, filetype="pdf") as pdf:
        page_count = pdf.page_count
        if page_count == 0:
            return DocumentProcessResponse(
                file_name=file_name,
                file_type="PDF",
                status="FAILED",
                error_message="PDF has 0 pages",
            )

        for idx, page in enumerate(pdf):
            text = (page.get_text("text") or "").strip()
            if len(text) < MIN_DIGITAL_TEXT_CHARS:
                pix = page.get_pixmap(dpi=200)
                img = Image.open(io.BytesIO(pix.tobytes("png")))
                ocr_text, ocr_warning = _ocr_image(img)
                if ocr_warning:
                    warnings.append(f"Page {idx + 1}: {ocr_warning}")
                if ocr_text:
                    ocr_used = True
                    text = ocr_text
            if text:
                page_texts.append(f"--- Page {idx + 1} ---\n{text}")

    return DocumentProcessResponse(
        file_name=file_name,
        file_type="PDF",
        page_count=page_count,
        ocr_used=ocr_used,
        extracted_text="\n\n".join(page_texts),
        warnings=list(dict.fromkeys(warnings)),
        status="COMPLETED",
    )


def _process_image(file_name: str, extension: str, content: bytes) -> DocumentProcessResponse:
    warnings: list[str] = []
    texts: list[str] = []
    frame_count = 0

    with Image.open(io.BytesIO(content)) as img:
        for idx, frame in enumerate(_iter_image_frames(img)):
            frame_count += 1
            ocr_text, ocr_warning = _ocr_image(frame)
            if ocr_warning:
                warnings.append(f"Frame {idx + 1}: {ocr_warning}")
            if ocr_text:
                texts.append(ocr_text)

    return DocumentProcessResponse(
        file_name=file_name,
        file_type=extension.upper(),
        page_count=frame_count,
        ocr_used=True,
        extracted_text="\n\n".join(texts),
        warnings=list(dict.fromkeys(warnings)),
        status="COMPLETED",
    )


def _iter_image_frames(img: Image.Image) -> Iterable[Image.Image]:
    for frame in ImageSequence.Iterator(img):
        yield frame.copy()


def _ocr_image(img: Image.Image) -> tuple[str, str | None]:
    gray = ImageOps.grayscale(img)
    enhanced = ImageOps.autocontrast(gray)
    if enhanced.width < 1000:
        scale = 1000 / max(enhanced.width, 1)
        enhanced = enhanced.resize(
            (int(enhanced.width * scale), int(enhanced.height * scale)),
            Image.Resampling.LANCZOS,
        )

    try:
        text = pytesseract.image_to_string(enhanced).strip()
        return text, None
    except pytesseract.TesseractNotFoundError:
        return "", "Tesseract OCR binary not found on system PATH"
    except Exception as exc:
        return "", f"OCR error: {exc}"


def _process_spreadsheet(file_name: str, extension: str, content: bytes) -> DocumentProcessResponse:
    buffer = io.BytesIO(content)
    sheet_names: list[str] = []
    sections: list[str] = []

    if extension == "csv":
        try:
            df = pd.read_csv(buffer)
        except UnicodeDecodeError:
            buffer.seek(0)
            df = pd.read_csv(buffer, encoding="latin-1")
        sheet_names = ["csv"]
        sections.append(df.fillna("").to_string(index=False))
    else:
        sheets = pd.read_excel(buffer, sheet_name=None)
        for name, df in sheets.items():
            sheet_names.append(str(name))
            sections.append(f"--- Sheet: {name} ---\n{df.fillna('').to_string(index=False)}")

    return DocumentProcessResponse(
        file_name=file_name,
        file_type=extension.upper(),
        page_count=len(sheet_names),
        sheet_names=sheet_names,
        ocr_used=False,
        extracted_text="\n\n".join(sections),
        status="COMPLETED",
    )
