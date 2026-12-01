package com.careguide.document_intelligence;

import com.careguide.document_intelligence.model.Document;
import com.careguide.document_intelligence.model.Document.ExtractedInvoice;
import com.careguide.document_intelligence.model.Document.LineItem;
import com.careguide.document_intelligence.model.Document.ProcessingStatus;
import com.careguide.document_intelligence.repository.DocumentRepository;
import com.careguide.document_intelligence.service.DocumentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private ObjectProvider<DocumentService> selfProvider;

    @InjectMocks
    private DocumentService documentService;

    @Test
    void validateDocument_flagsTotalAndLineItemMismatches() {
        Document doc = Document.builder()
                .id("doc-1")
                .fileName("invoice.pdf")
                .structuredData(ExtractedInvoice.builder()
                        .invoiceNumber("INV-100")
                        .invoiceDate("2026-12-01")
                        .supplierName("LuxuryStore")
                        .currency("USD")
                        .subtotal(new BigDecimal("100.00"))
                        .tax(new BigDecimal("10.00"))
                        .total(new BigDecimal("125.00"))
                        .lineItems(List.of(LineItem.builder()
                                .description("Watch")
                                .amount(new BigDecimal("90.00"))
                                .build()))
                        .build())
                .build();

        when(documentRepository.findByStructuredDataInvoiceNumber("INV-100")).thenReturn(List.of(doc));

        documentService.validateDocument(doc);

        assertTrue(doc.isNeedsManualReview());
        assertTrue(doc.getValidationErrors().stream().anyMatch(e -> "TOTAL_MISMATCH".equals(e.getCode())));
        assertTrue(doc.getValidationErrors().stream().anyMatch(e -> "LINE_ITEMS_MISMATCH".equals(e.getCode())));
    }

    @Test
    void crossVerifyDocument_flagsPdfAndSpreadsheetMismatches() {
        Document pdfDoc = Document.builder()
                .id("pdf-1")
                .fileName("invoice.pdf")
                .fileType("PDF")
                .status(ProcessingStatus.COMPLETED)
                .structuredData(ExtractedInvoice.builder()
                        .invoiceNumber("INV-200")
                        .invoiceDate("2026-12-01")
                        .supplierName("LuxuryStore")
                        .currency("USD")
                        .total(new BigDecimal("110.67"))
                        .build())
                .build();

        Document otherPdf = Document.builder()
                .id("pdf-2")
                .fileName("duplicate.pdf")
                .fileType("PDF")
                .status(ProcessingStatus.COMPLETED)
                .structuredData(ExtractedInvoice.builder()
                        .invoiceNumber("INV-200")
                        .supplierName("OtherStore")
                        .total(new BigDecimal("120.00"))
                        .build())
                .build();

        Document excelDoc = Document.builder()
                .id("xls-1")
                .fileName("ledger.xlsx")
                .fileType("XLSX")
                .status(ProcessingStatus.COMPLETED)
                .extractedText("INV-200 | LuxuryStore | 115.00")
                .build();

        when(documentRepository.findByStructuredDataInvoiceNumber("INV-200")).thenReturn(List.of(pdfDoc, otherPdf));
        when(documentRepository.findByFileTypeInAndStatus(List.of("XLSX", "XLS", "CSV"), ProcessingStatus.COMPLETED))
                .thenReturn(List.of(excelDoc));

        documentService.crossVerifyDocument(pdfDoc);

        assertTrue(pdfDoc.isNeedsManualReview());
        assertTrue(pdfDoc.getValidationErrors().stream().anyMatch(e -> "CROSS_VERIFICATION_TOTAL_MISMATCH".equals(e.getCode())));
        assertTrue(pdfDoc.getValidationErrors().stream().anyMatch(e -> "CROSS_VERIFICATION_SUPPLIER_MISMATCH".equals(e.getCode())));
        assertTrue(pdfDoc.getValidationErrors().stream().anyMatch(e -> "CROSS_VERIFICATION_SPREADSHEET_MISMATCH".equals(e.getCode())));
    }

    @Test
    void updateManualCorrection_clearsErrorsWhenValid() {
        Document existing = Document.builder()
                .id("doc-2")
                .fileName("invoice.pdf")
                .status(ProcessingStatus.COMPLETED)
                .needsManualReview(true)
                .build();

        ExtractedInvoice validFix = ExtractedInvoice.builder()
                .invoiceNumber("INV-300")
                .invoiceDate("2026-12-01")
                .supplierName("LuxuryStore")
                .currency("USD")
                .subtotal(new BigDecimal("100.00"))
                .tax(new BigDecimal("10.00"))
                .total(new BigDecimal("110.00"))
                .build();

        when(documentRepository.findById("doc-2")).thenReturn(Optional.of(existing));
        when(documentRepository.findByStructuredDataInvoiceNumber("INV-300")).thenReturn(List.of(existing));
        when(documentRepository.findByFileTypeInAndStatus(any(), any())).thenReturn(List.of());
        when(documentRepository.save(any(Document.class))).thenAnswer(inv -> inv.getArgument(0));

        Document updated = documentService.updateManualCorrection("doc-2", validFix);

        assertFalse(updated.isNeedsManualReview());
        assertTrue(updated.getValidationErrors().isEmpty());
    }

    @Test
    void cosineSimilarity_ranksIdenticalVectorsAsOne() {
        double same = DocumentService.cosineSimilarity(List.of(1.0, 0.0), List.of(1.0, 0.0));
        double orthogonal = DocumentService.cosineSimilarity(List.of(1.0, 0.0), List.of(0.0, 1.0));
        assertEquals(1.0, same, 1e-6);
        assertEquals(0.0, orthogonal, 1e-6);
    }
}
