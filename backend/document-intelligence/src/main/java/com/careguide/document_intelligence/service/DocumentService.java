package com.careguide.document_intelligence.service;

import com.careguide.document_intelligence.model.Document;
import com.careguide.document_intelligence.model.Document.ExtractedInvoice;
import com.careguide.document_intelligence.model.Document.LineItem;
import com.careguide.document_intelligence.model.Document.ProcessingEvent;
import com.careguide.document_intelligence.model.Document.ProcessingStatus;
import com.careguide.document_intelligence.model.Document.ValidationError;
import com.careguide.document_intelligence.repository.DocumentRepository;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            "pdf", "jpg", "jpeg", "png", "tiff", "tif", "xlsx", "xls", "csv"
    );
    private static final List<String> SPREADSHEET_TYPES = List.of("XLSX", "XLS", "CSV");
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.01");

    private final DocumentRepository documentRepository;
    private final ObjectProvider<DocumentService> selfProvider;

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    @Value("${ai.service.url:http://127.0.0.1:8000}")
    private String aiServiceUrl;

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
            savedDocuments.add(storeAndQueueFile(file, uploadPath));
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
            updateStatus(document, ProcessingStatus.PROCESSING, "Sent document to AI processing pipeline");

            AiProcessResponse aiResponse = callAiProcessEndpoint(document.getStoragePath());
            if (aiResponse == null) {
                throw new IllegalStateException("Empty response from AI service");
            }
            if ("FAILED".equalsIgnoreCase(aiResponse.getStatus())) {
                String reason = StringUtils.hasText(aiResponse.getErrorMessage())
                        ? aiResponse.getErrorMessage()
                        : "AI service failed to process document";
                document.setErrorMessage(reason);
                document.setNeedsManualReview(true);
                updateStatus(document, ProcessingStatus.FAILED, reason);
                return;
            }

            document.setExtractedText(aiResponse.getExtractedText());
            document.setEmbedding(aiResponse.getEmbedding());
            if (aiResponse.getStructuredData() != null) {
                document.setStructuredData(toExtractedInvoice(aiResponse.getStructuredData()));
            }

            if (aiResponse.getWarnings() != null && !aiResponse.getWarnings().isEmpty()) {
                document.getProcessingHistory().add(new ProcessingEvent(
                        ProcessingStatus.PROCESSING,
                        "AI warnings: " + String.join("; ", aiResponse.getWarnings()),
                        Instant.now()
                ));
            }

            validateDocument(document);
            crossVerifyDocument(document);

            updateStatus(document, ProcessingStatus.COMPLETED, "Document processing and validation completed");
        } catch (Exception ex) {
            log.error("Failed processing document {}", documentId, ex);
            document.setErrorMessage(ex.getMessage());
            document.setNeedsManualReview(true);
            updateStatus(document, ProcessingStatus.FAILED, "Processing failed: " + ex.getMessage());
        }
    }

    private AiProcessResponse callAiProcessEndpoint(String storagePath) {
        if (!StringUtils.hasText(storagePath)) {
            throw new IllegalStateException("Document storage path is missing");
        }
        Path filePath = Paths.get(storagePath);
        if (!Files.exists(filePath)) {
            throw new IllegalStateException("Stored file not found: " + storagePath);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new FileSystemResource(filePath));

        RestClient restClient = RestClient.builder()
                .baseUrl(aiServiceUrl)
                .requestFactory(new SimpleClientHttpRequestFactory())
                .build();
        return restClient.post()
                .uri("/api/v1/documents/process?include_embedding=true")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(AiProcessResponse.class);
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
        crossVerifyDocument(document);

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

    public Document runCrossVerification(String id) {
        Document document = getDocumentById(id);
        validateDocument(document);
        crossVerifyDocument(document);
        document.setUpdatedAt(Instant.now());
        return documentRepository.save(document);
    }

    public void deleteDocument(String id) {
        Document document = getDocumentById(id);
        if (StringUtils.hasText(document.getStoragePath())) {
            try {
                Files.deleteIfExists(Paths.get(document.getStoragePath()));
            } catch (IOException ex) {
                log.warn("Could not delete stored file {}: {}", document.getStoragePath(), ex.getMessage());
            }
        }
        documentRepository.delete(document);
    }

    public List<SemanticSearchResult> semanticSearch(String query, int limit) {
        if (!StringUtils.hasText(query)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search query 'q' is required");
        }
        int safeLimit = Math.max(1, Math.min(limit, 50));

        List<Double> queryEmbedding = fetchQueryEmbedding(query.trim());
        if (queryEmbedding != null && !queryEmbedding.isEmpty()) {
            List<Document> candidates = documentRepository.findByEmbeddingIsNotNull();
            List<SemanticSearchResult> scored = candidates.stream()
                    .map(doc -> new SemanticSearchResult(doc, cosineSimilarity(queryEmbedding, doc.getEmbedding())))
                    .filter(result -> result.score() > 0.0)
                    .sorted(Comparator.comparingDouble(SemanticSearchResult::score).reversed())
                    .limit(safeLimit)
                    .toList();
            if (!scored.isEmpty()) {
                return scored;
            }
        }

        // Fallback to keyword search if embedding service is unavailable or no embeddings exist yet
        return documentRepository.searchByKeyword(query.trim()).stream()
                .limit(safeLimit)
                .map(doc -> new SemanticSearchResult(doc, 1.0))
                .toList();
    }

    private List<Double> fetchQueryEmbedding(String query) {
        try {
            RestClient restClient = RestClient.builder().baseUrl(aiServiceUrl).build();
            AiEmbedResponse resp = restClient.post()
                    .uri("/api/v1/documents/embed")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", query))
                    .retrieve()
                    .body(AiEmbedResponse.class);
            return resp != null ? resp.getEmbedding() : null;
        } catch (Exception ex) {
            log.warn("Semantic embedding unavailable, falling back to keyword search: {}", ex.getMessage());
            return null;
        }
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

    public void crossVerifyDocument(Document document) {
        ExtractedInvoice data = document.getStructuredData();
        if (data == null || !StringUtils.hasText(data.getInvoiceNumber())) {
            return;
        }

        List<ValidationError> errors = new ArrayList<>(document.getValidationErrors());
        errors.removeIf(err -> err.getCode() != null && err.getCode().startsWith("CROSS_VERIFICATION_"));

        String invoiceNo = data.getInvoiceNumber().trim();

        // 1. PDF <-> PDF (or any structured document with matching invoiceNumber)
        List<Document> matchingDocs = documentRepository.findByStructuredDataInvoiceNumber(invoiceNo);
        for (Document other : matchingDocs) {
            if (other.getId().equals(document.getId()) || other.getStructuredData() == null) {
                continue;
            }
            ExtractedInvoice otherData = other.getStructuredData();
            boolean mismatchFound = false;

            if (data.getTotal() != null && otherData.getTotal() != null
                    && data.getTotal().subtract(otherData.getTotal()).abs().compareTo(AMOUNT_TOLERANCE) > 0) {
                errors.add(new ValidationError(
                        "total",
                        "CROSS_VERIFICATION_TOTAL_MISMATCH",
                        "Total (" + data.getTotal() + ") does not match " + other.getFileName() + " (" + otherData.getTotal() + ")",
                        "ERROR"
                ));
                mismatchFound = true;
            }

            if (StringUtils.hasText(data.getSupplierName()) && StringUtils.hasText(otherData.getSupplierName())
                    && !data.getSupplierName().trim().equalsIgnoreCase(otherData.getSupplierName().trim())) {
                errors.add(new ValidationError(
                        "supplierName",
                        "CROSS_VERIFICATION_SUPPLIER_MISMATCH",
                        "Supplier (" + data.getSupplierName() + ") differs from " + other.getFileName() + " (" + otherData.getSupplierName() + ")",
                        "WARNING"
                ));
                mismatchFound = true;
            }

            if (!mismatchFound) {
                document.getProcessingHistory().add(new ProcessingEvent(
                        document.getStatus(),
                        "Cross-verified with " + other.getFileName() + ": MATCHED",
                        Instant.now()
                ));
            }
        }

        // 2. PDF <-> Excel/CSV cross-verification via extracted spreadsheet text
        List<Document> spreadsheets = documentRepository.findByFileTypeInAndStatus(SPREADSHEET_TYPES, ProcessingStatus.COMPLETED);
        for (Document sheet : spreadsheets) {
            if (sheet.getId().equals(document.getId()) || !StringUtils.hasText(sheet.getExtractedText())) {
                continue;
            }
            String[] lines = sheet.getExtractedText().split("\\R");
            for (String line : lines) {
                if (line.toLowerCase(Locale.ROOT).contains(invoiceNo.toLowerCase(Locale.ROOT))) {
                    if (data.getTotal() != null) {
                        String plainTotal = data.getTotal().stripTrailingZeros().toPlainString();
                        String twoDecimalTotal = String.format(Locale.US, "%.2f", data.getTotal());
                        if (!line.contains(plainTotal) && !line.contains(twoDecimalTotal)) {
                            errors.add(new ValidationError(
                                    "total",
                                    "CROSS_VERIFICATION_SPREADSHEET_MISMATCH",
                                    "Invoice " + invoiceNo + " found in " + sheet.getFileName() + ", but total " + twoDecimalTotal + " did not match row: " + line.trim(),
                                    "ERROR"
                            ));
                        } else {
                            document.getProcessingHistory().add(new ProcessingEvent(
                                    document.getStatus(),
                                    "Cross-verified with spreadsheet " + sheet.getFileName() + ": MATCHED",
                                    Instant.now()
                            ));
                        }
                    }
                    break;
                }
            }
        }

        document.setValidationErrors(errors);
        document.setNeedsManualReview(!errors.isEmpty());
    }

    public static double cosineSimilarity(List<Double> v1, List<Double> v2) {
        if (v1 == null || v2 == null || v1.isEmpty() || v1.size() != v2.size()) {
            return 0.0;
        }
        double dot = 0.0;
        double norm1 = 0.0;
        double norm2 = 0.0;
        for (int i = 0; i < v1.size(); i++) {
            double a = v1.get(i);
            double b = v2.get(i);
            dot += a * b;
            norm1 += a * a;
            norm2 += b * b;
        }
        double denom = Math.sqrt(norm1) * Math.sqrt(norm2);
        return denom == 0.0 ? 0.0 : dot / denom;
    }

    private ExtractedInvoice toExtractedInvoice(AiExtractedInvoice ai) {
        List<LineItem> items = new ArrayList<>();
        if (ai.getLineItems() != null) {
            for (AiLineItem item : ai.getLineItems()) {
                items.add(LineItem.builder()
                        .description(item.getDescription())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .amount(item.getAmount())
                        .build());
            }
        }
        return ExtractedInvoice.builder()
                .invoiceNumber(ai.getInvoiceNumber())
                .invoiceDate(ai.getInvoiceDate())
                .supplierName(ai.getSupplierName())
                .customerName(ai.getCustomerName())
                .subtotal(ai.getSubtotal())
                .tax(ai.getTax())
                .total(ai.getTotal())
                .currency(ai.getCurrency())
                .lineItems(items)
                .build();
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

    public record SemanticSearchResult(Document document, double score) {
    }

    @Data
    private static class AiProcessResponse {
        @JsonProperty("extracted_text")
        private String extractedText;
        @JsonProperty("structured_data")
        private AiExtractedInvoice structuredData;
        private List<Double> embedding;
        private List<String> warnings;
        private String status;
        @JsonProperty("error_message")
        private String errorMessage;
    }

    @Data
    private static class AiExtractedInvoice {
        @JsonProperty("invoice_number")
        private String invoiceNumber;
        @JsonProperty("invoice_date")
        private String invoiceDate;
        @JsonProperty("supplier_name")
        private String supplierName;
        @JsonProperty("customer_name")
        private String customerName;
        private BigDecimal subtotal;
        private BigDecimal tax;
        private BigDecimal total;
        private String currency;
        @JsonProperty("line_items")
        private List<AiLineItem> lineItems;
    }

    @Data
    private static class AiLineItem {
        private String description;
        private BigDecimal quantity;
        @JsonProperty("unit_price")
        private BigDecimal unitPrice;
        private BigDecimal amount;
    }

    @Data
    private static class AiEmbedResponse {
        private List<Double> embedding;
        private List<String> warnings;
    }
}
