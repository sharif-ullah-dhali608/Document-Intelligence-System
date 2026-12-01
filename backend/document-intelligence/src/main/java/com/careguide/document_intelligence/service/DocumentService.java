package com.careguide.document_intelligence.service;

import com.careguide.document_intelligence.model.Document;
import com.careguide.document_intelligence.model.Document.ExtractedInvoice;
import com.careguide.document_intelligence.model.Document.LineItem;
import com.careguide.document_intelligence.model.Document.ProcessingEvent;
import com.careguide.document_intelligence.model.Document.ProcessingStatus;
import com.careguide.document_intelligence.model.Document.ValidationError;
import com.careguide.document_intelligence.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            "pdf", "jpg", "jpeg", "png", "tiff", "tif", "xlsx", "xls", "csv"
    );
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.01");

    private final DocumentRepository documentRepository;
    private final ObjectProvider<DocumentService> selfProvider;

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    public List<Document> uploadDocuments(MultipartFile[] files) {
        if (files == null || files.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one file is required");
        }

        Path uploadPath = Paths.get(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(uploadPath);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not create upload directory", ex);
        }

        List<Document> savedDocuments = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            Document saved = storeAndQueueFile(file, uploadPath);
            savedDocuments.add(saved);
        }

        if (savedDocuments.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No valid non-empty files were provided");
        }

        return savedDocuments;
    }

    private Document storeAndQueueFile(MultipartFile file, Path uploadPath) {
        String originalName = StringUtils.cleanPath(file.getOriginalFilename() != null ? file.getOriginalFilename() : "unnamed");
        String extension = extractExtension(originalName);
        Instant now = Instant.now();

        if (!SUPPORTED_EXTENSIONS.contains(extension)) {
            Document failedDoc = Document.builder()
                    .fileName(originalName)
                    .contentType(file.getContentType())
                    .fileType(extension.toUpperCase(Locale.ROOT))
                    .fileSize(file.getSize())
                    .status(ProcessingStatus.FAILED)
                    .errorMessage("Unsupported file type: " + extension)
                    .needsManualReview(true)
                    .uploadedAt(now)
                    .updatedAt(now)
                    .build();
            failedDoc.getProcessingHistory().add(new ProcessingEvent(ProcessingStatus.FAILED, failedDoc.getErrorMessage(), now));
            return documentRepository.save(failedDoc);
        }

        String storedFileName = UUID.randomUUID() + "_" + originalName;
        Path targetPath = uploadPath.resolve(storedFileName);

        try {
            Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to store file: " + originalName, ex);
        }

        Document document = Document.builder()
                .fileName(originalName)
                .contentType(file.getContentType())
                .fileType(extension.toUpperCase(Locale.ROOT))
                .fileSize(file.getSize())
                .storagePath(targetPath.toString())
                .status(ProcessingStatus.PENDING)
                .uploadedAt(now)
                .updatedAt(now)
                .build();
        document.getProcessingHistory().add(new ProcessingEvent(ProcessingStatus.PENDING, "File uploaded and queued", now));

        Document saved = documentRepository.save(document);
        selfProvider.getObject().processDocumentAsync(saved.getId());
        return saved;
    }

    @Async
    public void processDocumentAsync(String documentId) {
        Document document = documentRepository.findById(documentId).orElse(null);
        if (document == null) {
            log.warn("Document {} not found for async processing", documentId);
            return;
        }

        try {
            updateStatus(document, ProcessingStatus.PROCESSING, "Started document processing");

            // TODO: Integrate Python ai-service (OCR / PDF / Spreadsheet + LLM extraction)
            // Keeping extracted/structured data intact if already present; otherwise mark completed for pipeline integration.
            if (document.getStructuredData() != null) {
                validateDocument(document);
            }

            updateStatus(document, ProcessingStatus.COMPLETED, "Document processing completed");
        } catch (Exception ex) {
            log.error("Failed processing document {}", documentId, ex);
            document.setErrorMessage(ex.getMessage());
            document.setNeedsManualReview(true);
            updateStatus(document, ProcessingStatus.FAILED, "Processing failed: " + ex.getMessage());
        }
    }

    public List<Document> getAllDocuments(ProcessingStatus status, String keyword, Boolean needsReview) {
        if (StringUtils.hasText(keyword)) {
            return documentRepository.searchByKeyword(keyword.trim());
        }
        if (Boolean.TRUE.equals(needsReview)) {
            return documentRepository.findByNeedsManualReviewTrueOrderByUploadedAtDesc();
        }
        if (status != null) {
            return documentRepository.findByStatusOrderByUploadedAtDesc(status);
        }
        return documentRepository.findAllByOrderByUploadedAtDesc();
    }

    public Document getDocumentById(String id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found: " + id));
    }

    public Document updateManualCorrection(String id, ExtractedInvoice correctedData) {
        Document document = getDocumentById(id);
        document.setStructuredData(correctedData);
        validateDocument(document);

        Instant now = Instant.now();
        document.setUpdatedAt(now);
        document.getProcessingHistory().add(new ProcessingEvent(
                document.getStatus(),
                "Manual correction applied" + (document.isNeedsManualReview() ? " (validation issues remain)" : " (validated)"),
                now
        ));

        return documentRepository.save(document);
    }

    public Document reprocessDocument(String id) {
        Document document = getDocumentById(id);
        document.setErrorMessage(null);
        updateStatus(document, ProcessingStatus.PENDING, "Reprocessing requested");
        selfProvider.getObject().processDocumentAsync(document.getId());
        return document;
    }

    public void validateDocument(Document document) {
        List<ValidationError> errors = new ArrayList<>();
        ExtractedInvoice data = document.getStructuredData();

        if (data == null) {
            errors.add(new ValidationError("structuredData", "MISSING_DATA", "No extracted invoice data found", "ERROR"));
            document.setValidationErrors(errors);
            document.setNeedsManualReview(true);
            return;
        }

        if (!StringUtils.hasText(data.getInvoiceNumber())) {
            errors.add(new ValidationError("invoiceNumber", "MISSING_FIELD", "Invoice number is missing", "ERROR"));
        } else {
            List<Document> duplicates = documentRepository.findByStructuredDataInvoiceNumber(data.getInvoiceNumber());
            boolean hasDuplicate = duplicates.stream().anyMatch(other -> !other.getId().equals(document.getId()));
            if (hasDuplicate) {
                errors.add(new ValidationError("invoiceNumber", "DUPLICATE_INVOICE", "Duplicate invoice number detected: " + data.getInvoiceNumber(), "WARNING"));
            }
        }

        if (!StringUtils.hasText(data.getInvoiceDate())) {
            errors.add(new ValidationError("invoiceDate", "MISSING_FIELD", "Invoice date is missing", "ERROR"));
        }
        if (!StringUtils.hasText(data.getSupplierName())) {
            errors.add(new ValidationError("supplierName", "MISSING_FIELD", "Supplier name is missing", "ERROR"));
        }
        if (!StringUtils.hasText(data.getCurrency())) {
            errors.add(new ValidationError("currency", "MISSING_FIELD", "Currency is missing", "WARNING"));
        }
        if (data.getTotal() == null) {
            errors.add(new ValidationError("total", "MISSING_FIELD", "Total amount is missing", "ERROR"));
        }

        checkNonNegative(errors, "subtotal", data.getSubtotal());
        checkNonNegative(errors, "tax", data.getTax());
        checkNonNegative(errors, "total", data.getTotal());

        if (data.getSubtotal() != null && data.getTax() != null && data.getTotal() != null) {
            BigDecimal expectedTotal = data.getSubtotal().add(data.getTax());
            if (expectedTotal.subtract(data.getTotal()).abs().compareTo(AMOUNT_TOLERANCE) > 0) {
                errors.add(new ValidationError(
                        "total",
                        "TOTAL_MISMATCH",
                        "Subtotal (" + data.getSubtotal() + ") + Tax (" + data.getTax() + ") does not equal Total (" + data.getTotal() + ")",
                        "ERROR"
                ));
            }
        }

        if (data.getLineItems() != null && !data.getLineItems().isEmpty() && data.getSubtotal() != null) {
            BigDecimal lineSum = data.getLineItems().stream()
                    .map(LineItem::getAmount)
                    .filter(amount -> amount != null)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (lineSum.subtract(data.getSubtotal()).abs().compareTo(AMOUNT_TOLERANCE) > 0) {
                errors.add(new ValidationError(
                        "lineItems",
                        "LINE_ITEMS_MISMATCH",
                        "Sum of line items (" + lineSum + ") does not equal Subtotal (" + data.getSubtotal() + ")",
                        "ERROR"
                ));
            }
        }

        document.setValidationErrors(errors);
        document.setNeedsManualReview(!errors.isEmpty());
    }

    private void checkNonNegative(List<ValidationError> errors, String field, BigDecimal value) {
        if (value != null && value.compareTo(BigDecimal.ZERO) < 0) {
            errors.add(new ValidationError(field, "NEGATIVE_VALUE", field + " cannot be negative: " + value, "ERROR"));
        }
    }

    private void updateStatus(Document document, ProcessingStatus status, String message) {
        Instant now = Instant.now();
        document.setStatus(status);
        document.setUpdatedAt(now);
        document.getProcessingHistory().add(new ProcessingEvent(status, message, now));
        documentRepository.save(document);
    }

    private String extractExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot < 0 || lastDot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(lastDot + 1).toLowerCase(Locale.ROOT);
    }
}
