package com.careguide.document_intelligence.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@org.springframework.data.mongodb.core.mapping.Document(collection = "documents")
public class Document {

    @Id
    private String id;

    private String fileName;
    private String contentType;
    private String fileType;
    private long fileSize;
    private String storagePath;

    @Indexed
    @Builder.Default
    private ProcessingStatus status = ProcessingStatus.PENDING;

    private String errorMessage;

    private String extractedText;

    private ExtractedInvoice structuredData;

    @Builder.Default
    private List<ValidationError> validationErrors = new ArrayList<>();

    @Indexed
    @Builder.Default
    private boolean needsManualReview = false;

    @Builder.Default
    private List<ProcessingEvent> processingHistory = new ArrayList<>();

    private List<Double> embedding;

    private Instant uploadedAt;
    private Instant updatedAt;

    public enum ProcessingStatus {
        PENDING,
        PROCESSING,
        COMPLETED,
        FAILED
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExtractedInvoice {
        @Indexed
        private String invoiceNumber;
        private String invoiceDate;
        private String supplierName;
        private String customerName;
        private BigDecimal subtotal;
        private BigDecimal tax;
        private BigDecimal total;
        private String currency;
        @Builder.Default
        private List<LineItem> lineItems = new ArrayList<>();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LineItem {
        private String description;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private BigDecimal amount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidationError {
        private String field;
        private String code;
        private String message;
        private String severity;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProcessingEvent {
        private ProcessingStatus status;
        private String message;
        private Instant timestamp;
    }
}
