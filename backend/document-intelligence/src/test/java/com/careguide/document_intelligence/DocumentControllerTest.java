package com.careguide.document_intelligence;

import com.careguide.document_intelligence.controller.DocumentController;
import com.careguide.document_intelligence.model.Document;
import com.careguide.document_intelligence.model.Document.ExtractedInvoice;
import com.careguide.document_intelligence.model.Document.ProcessingStatus;
import com.careguide.document_intelligence.service.DocumentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class DocumentControllerTest {

    private MockMvc mockMvc;

    @Mock
    private DocumentService documentService;

    @InjectMocks
    private DocumentController documentController;

    private Document sampleDoc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(documentController).build();
        sampleDoc = Document.builder()
                .id("doc-1")
                .fileName("invoice.pdf")
                .fileType("PDF")
                .status(ProcessingStatus.COMPLETED)
                .extractedText("Invoice INV-100")
                .structuredData(ExtractedInvoice.builder()
                        .invoiceNumber("INV-100")
                        .supplierName("LuxuryStore")
                        .total(new BigDecimal("110.00"))
                        .build())
                .needsManualReview(false)
                .build();
    }

    @Test
    void getDocuments_returnsList() throws Exception {
        when(documentService.getAllDocuments(null, null, null)).thenReturn(List.of(sampleDoc));

        mockMvc.perform(get("/api/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("doc-1"))
                .andExpect(jsonPath("$[0].fileName").value("invoice.pdf"));
    }

    @Test
    void searchDocuments_returnsMatches() throws Exception {
        when(documentService.getAllDocuments(null, "LuxuryStore", null)).thenReturn(List.of(sampleDoc));

        mockMvc.perform(get("/api/documents/search").param("q", "LuxuryStore"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].structuredData.supplierName").value("LuxuryStore"));
    }

    @Test
    void getDocumentResults_returnsStructuredAndText() throws Exception {
        when(documentService.getDocumentById("doc-1")).thenReturn(sampleDoc);

        mockMvc.perform(get("/api/documents/doc-1/results"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("doc-1"))
                .andExpect(jsonPath("$.structuredData.invoiceNumber").value("INV-100"));
    }

    @Test
    void updateCorrections_returnsUpdatedDocument() throws Exception {
        when(documentService.updateManualCorrection(eq("doc-1"), any(ExtractedInvoice.class))).thenReturn(sampleDoc);

        mockMvc.perform(put("/api/documents/doc-1/corrections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"invoiceNumber\":\"INV-100\",\"total\":110.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.structuredData.invoiceNumber").value("INV-100"));
    }

    @Test
    void crossVerifyAndDelete_returnExpectedStatuses() throws Exception {
        when(documentService.runCrossVerification("doc-1")).thenReturn(sampleDoc);
        doNothing().when(documentService).deleteDocument("doc-1");

        mockMvc.perform(post("/api/documents/doc-1/cross-verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("doc-1"));

        mockMvc.perform(delete("/api/documents/doc-1"))
                .andExpect(status().isNoContent());
    }
}
