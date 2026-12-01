package com.careguide.document_intelligence.controller;

import com.careguide.document_intelligence.model.Document;
import com.careguide.document_intelligence.model.Document.ExtractedInvoice;
import com.careguide.document_intelligence.model.Document.ProcessingStatus;
import com.careguide.document_intelligence.service.DocumentService;
import com.careguide.document_intelligence.service.DocumentService.SemanticSearchResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/documents")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<Document>> uploadDocuments(@RequestParam("files") MultipartFile[] files) {
        List<Document> uploaded = documentService.uploadDocuments(files);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(uploaded);
    }

    @GetMapping
    public ResponseEntity<List<Document>> getDocuments(
            @RequestParam(required = false) ProcessingStatus status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean needsReview) {
        return ResponseEntity.ok(documentService.getAllDocuments(status, keyword, needsReview));
    }

    @GetMapping("/search")
    public ResponseEntity<List<Document>> searchDocuments(@RequestParam("q") String query) {
        return ResponseEntity.ok(documentService.getAllDocuments(null, query, null));
    }

    @GetMapping("/search/semantic")
    public ResponseEntity<List<SemanticSearchResult>> semanticSearch(
            @RequestParam("q") String query,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(documentService.semanticSearch(query, limit));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Document> getDocumentById(@PathVariable String id) {
        return ResponseEntity.ok(documentService.getDocumentById(id));
    }

    @GetMapping("/{id}/results")
    public ResponseEntity<Map<String, Object>> getDocumentResults(@PathVariable String id) {
        Document document = documentService.getDocumentById(id);
        return ResponseEntity.ok(Map.of(
                "id", document.getId(),
                "fileName", document.getFileName(),
                "status", document.getStatus(),
                "extractedText", document.getExtractedText() != null ? document.getExtractedText() : "",
                "structuredData", document.getStructuredData() != null ? document.getStructuredData() : Map.of(),
                "validationErrors", document.getValidationErrors(),
                "needsManualReview", document.isNeedsManualReview()
        ));
    }

    @GetMapping("/{id}/status")
    public ResponseEntity<Map<String, Object>> getDocumentStatus(@PathVariable String id) {
        Document document = documentService.getDocumentById(id);
        return ResponseEntity.ok(Map.of(
                "id", document.getId(),
                "fileName", document.getFileName(),
                "status", document.getStatus(),
                "needsManualReview", document.isNeedsManualReview(),
                "errorMessage", document.getErrorMessage() != null ? document.getErrorMessage() : "",
                "updatedAt", document.getUpdatedAt()
        ));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Document> updateManualCorrection(
            @PathVariable String id,
            @RequestBody ExtractedInvoice correctedData) {
        return ResponseEntity.ok(documentService.updateManualCorrection(id, correctedData));
    }

    @PutMapping("/{id}/corrections")
    public ResponseEntity<Document> updateCorrections(
            @PathVariable String id,
            @RequestBody ExtractedInvoice correctedData) {
        return ResponseEntity.ok(documentService.updateManualCorrection(id, correctedData));
    }

    @PostMapping("/{id}/reprocess")
    public ResponseEntity<Document> reprocessDocument(@PathVariable String id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(documentService.reprocessDocument(id));
    }

    @PostMapping("/{id}/cross-verify")
    public ResponseEntity<Document> crossVerifyDocument(@PathVariable String id) {
        return ResponseEntity.ok(documentService.runCrossVerification(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteDocument(@PathVariable String id) {
        documentService.deleteDocument(id);
        return ResponseEntity.noContent().build();
    }
}
