package com.careguide.document_intelligence.repository;

import com.careguide.document_intelligence.model.Document;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DocumentRepository extends MongoRepository<Document, String> {

    List<Document> findByStatusOrderByUploadedAtDesc(Document.ProcessingStatus status);

    List<Document> findByNeedsManualReviewTrueOrderByUploadedAtDesc();

    List<Document> findAllByOrderByUploadedAtDesc();

    List<Document> findByStructuredDataInvoiceNumber(String invoiceNumber);

    List<Document> findByFileTypeInAndStatus(List<String> fileTypes, Document.ProcessingStatus status);

    List<Document> findByEmbeddingIsNotNull();

    @Query("{ '$or': [ " +
           "{ 'fileName': { '$regex': ?0, '$options': 'i' } }, " +
           "{ 'extractedText': { '$regex': ?0, '$options': 'i' } }, " +
           "{ 'structuredData.invoiceNumber': { '$regex': ?0, '$options': 'i' } }, " +
           "{ 'structuredData.supplierName': { '$regex': ?0, '$options': 'i' } }, " +
           "{ 'structuredData.customerName': { '$regex': ?0, '$options': 'i' } } " +
           "] }")
    List<Document> searchByKeyword(String keyword);
}
