import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  FileSpreadsheet,
  FileText,
  Image as ImageIcon,
  Layers,
  Plus,
  RefreshCw,
  Save,
  Search,
  ShieldCheck,
  Sparkles,
  Trash2,
  UploadCloud,
  XCircle,
} from 'lucide-react';
import {
  crossVerifyDocument,
  deleteDocument,
  fetchDocumentById,
  fetchDocuments,
  reprocessDocument,
  saveManualCorrection,
  semanticSearchDocuments,
  uploadDocuments,
} from './api/documentsApi';
import './App.css';

const EMPTY_INVOICE = {
  invoiceNumber: '',
  invoiceDate: '',
  supplierName: '',
  customerName: '',
  subtotal: '',
  tax: '',
  total: '',
  currency: '',
  lineItems: [],
};

function getFileIcon(fileType = '') {
  const upper = fileType.toUpperCase();
  if (['PNG', 'JPG', 'JPEG', 'TIFF', 'TIF'].includes(upper)) {
    return <ImageIcon size={16} color="#38bdf8" />;
  }
  if (['XLSX', 'XLS', 'CSV'].includes(upper)) {
    return <FileSpreadsheet size={16} color="#10b981" />;
  }
  return <FileText size={16} color="#a78bfa" />;
}

function getStatusBadgeClass(status) {
  switch (status) {
    case 'COMPLETED':
      return 'badge badge-completed';
    case 'FAILED':
      return 'badge badge-failed';
    case 'PROCESSING':
      return 'badge badge-processing';
    default:
      return 'badge badge-pending';
  }
}

function toEditableInvoice(structured) {
  if (!structured) return { ...EMPTY_INVOICE, lineItems: [] };
  return {
    invoiceNumber: structured.invoiceNumber ?? '',
    invoiceDate: structured.invoiceDate ?? '',
    supplierName: structured.supplierName ?? '',
    customerName: structured.customerName ?? '',
    subtotal: structured.subtotal ?? '',
    tax: structured.tax ?? '',
    total: structured.total ?? '',
    currency: structured.currency ?? '',
    lineItems: (structured.lineItems || []).map((item) => ({
      description: item.description ?? '',
      quantity: item.quantity ?? '',
      unitPrice: item.unitPrice ?? '',
      amount: item.amount ?? '',
    })),
  };
}

function toPayloadNumber(val) {
  if (val === '' || val === null || val === undefined) return null;
  const num = Number(val);
  return Number.isNaN(num) ? null : num;
}

export default function App() {
  const [documents, setDocuments] = useState([]);
  const [scoreMap, setScoreMap] = useState({});
  const [selectedId, setSelectedId] = useState(null);
  const [selectedDoc, setSelectedDoc] = useState(null);
  const [formState, setFormState] = useState(EMPTY_INVOICE);
  const [activeTab, setActiveTab] = useState('structured');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [searchQuery, setSearchQuery] = useState('');
  const [searchMode, setSearchMode] = useState('keyword');
  const [isDragging, setIsDragging] = useState(false);
  const [isUploading, setIsUploading] = useState(false);
  const [isBusy, setIsBusy] = useState(false);
  const [crossVerifyBanner, setCrossVerifyBanner] = useState(null);
  const [toast, setToast] = useState(null);

  const fileInputRef = useRef(null);

  const showToast = useCallback((message) => {
    setToast(message);
    setTimeout(() => setToast((curr) => (curr === message ? null : curr)), 3500);
  }, []);

  const loadDocuments = useCallback(async () => {
    try {
      const trimmed = searchQuery.trim();
      if (trimmed && searchMode === 'semantic') {
        const results = await semanticSearchDocuments(trimmed, 20);
        const docs = results.map((r) => r.document);
        const scores = {};
        for (const r of results) {
          scores[r.document.id] = r.score;
        }
        setScoreMap(scores);
        setDocuments(docs);
        return;
      }

      setScoreMap({});
      const queryParams = {};
      if (trimmed) queryParams.keyword = trimmed;
      if (statusFilter === 'REVIEW') queryParams.needsReview = true;
      else if (statusFilter !== 'ALL') queryParams.status = statusFilter;

      const list = await fetchDocuments(queryParams);
      setDocuments(list);
    } catch (err) {
      showToast(`Error loading documents: ${err.message}`);
    }
  }, [searchQuery, searchMode, statusFilter, showToast]);

  useEffect(() => {
    loadDocuments();
  }, [loadDocuments]);

  const hasActiveJobs = useMemo(
    () => documents.some((d) => d.status === 'PENDING' || d.status === 'PROCESSING'),
    [documents],
  );

  useEffect(() => {
    if (!hasActiveJobs) return;
    const timer = setInterval(() => {
      loadDocuments();
      if (selectedId) {
        fetchDocumentById(selectedId).then(setSelectedDoc).catch(() => {});
      }
    }, 2500);
    return () => clearInterval(timer);
  }, [hasActiveJobs, loadDocuments, selectedId]);

  useEffect(() => {
    if (!selectedId) {
      if (documents.length > 0) {
        setSelectedId(documents[0].id);
      }
      return;
    }
    const found = documents.find((d) => d.id === selectedId);
    if (found) {
      setSelectedDoc(found);
      setFormState(toEditableInvoice(found.structuredData));
    }
  }, [documents, selectedId]);

  const handleSelectDocument = async (doc) => {
    setSelectedId(doc.id);
    setSelectedDoc(doc);
    setCrossVerifyBanner(null);
    setFormState(toEditableInvoice(doc.structuredData));
    try {
      const fresh = await fetchDocumentById(doc.id);
      setSelectedDoc(fresh);
      setFormState(toEditableInvoice(fresh.structuredData));
    } catch {
      // keep list copy if single fetch fails
    }
  };

  const handleUploadFiles = async (fileList) => {
    const files = Array.from(fileList || []);
    if (files.length === 0) return;

    setIsUploading(true);
    try {
      const uploaded = await uploadDocuments(files);
      showToast(`Uploaded ${uploaded.length} file(s). Processing in background...`);
      await loadDocuments();
      if (uploaded[0]?.id) {
        setSelectedId(uploaded[0].id);
      }
    } catch (err) {
      showToast(`Upload failed: ${err.message}`);
    } finally {
      setIsUploading(false);
    }
  };

  const handleSaveCorrection = async (e) => {
    e.preventDefault();
    if (!selectedDoc) return;
    setIsBusy(true);
    try {
      const payload = {
        invoiceNumber: formState.invoiceNumber || null,
        invoiceDate: formState.invoiceDate || null,
        supplierName: formState.supplierName || null,
        customerName: formState.customerName || null,
        subtotal: toPayloadNumber(formState.subtotal),
        tax: toPayloadNumber(formState.tax),
        total: toPayloadNumber(formState.total),
        currency: formState.currency || null,
        lineItems: formState.lineItems.map((item) => ({
          description: item.description || null,
          quantity: toPayloadNumber(item.quantity),
          unitPrice: toPayloadNumber(item.unitPrice),
          amount: toPayloadNumber(item.amount),
        })),
      };
      const updated = await saveManualCorrection(selectedDoc.id, payload);
      setSelectedDoc(updated);
      setFormState(toEditableInvoice(updated.structuredData));
      await loadDocuments();
      showToast(
        updated.needsManualReview
          ? 'Saved corrections (some validation warnings remain).'
          : 'Corrections saved and validated!',
      );
    } catch (err) {
      showToast(`Save failed: ${err.message}`);
    } finally {
      setIsBusy(false);
    }
  };

  const handleReprocess = async () => {
    if (!selectedDoc) return;
    setIsBusy(true);
    try {
      const updated = await reprocessDocument(selectedDoc.id);
      setSelectedDoc(updated);
      await loadDocuments();
      showToast('Reprocessing queued.');
    } catch (err) {
      showToast(`Reprocess failed: ${err.message}`);
    } finally {
      setIsBusy(false);
    }
  };

  const handleCrossVerify = async () => {
    if (!selectedDoc) return;
    setIsBusy(true);
    try {
      const updated = await crossVerifyDocument(selectedDoc.id);
      setSelectedDoc(updated);
      await loadDocuments();
      setCrossVerifyBanner('Cross-verification completed! Check warnings or History tab for details.');
      showToast('Cross-verification completed!');
    } catch (err) {
      showToast(`Cross-verify failed: ${err.message}`);
    } finally {
      setIsBusy(false);
    }
  };

  const handleDelete = async () => {
    if (!selectedDoc) return;
    setIsBusy(true);
    try {
      await deleteDocument(selectedDoc.id);
      setSelectedId(null);
      setSelectedDoc(null);
      await loadDocuments();
      showToast('Document deleted.');
    } catch (err) {
      showToast(`Delete failed: ${err.message}`);
    } finally {
      setIsBusy(false);
    }
  };

  const updateLineItem = (index, field, value) => {
    setFormState((prev) => {
      const next = [...prev.lineItems];
      next[index] = { ...next[index], [field]: value };
      return { ...prev, lineItems: next };
    });
  };

  const addLineItem = () => {
    setFormState((prev) => ({
      ...prev,
      lineItems: [...prev.lineItems, { description: '', quantity: '', unitPrice: '', amount: '' }],
    }));
  };

  const removeLineItem = (index) => {
    setFormState((prev) => ({
      ...prev,
      lineItems: prev.lineItems.filter((_, i) => i !== index),
    }));
  };

  const kpis = useMemo(() => {
    const total = documents.length;
    const completed = documents.filter((d) => d.status === 'COMPLETED').length;
    const processing = documents.filter((d) => d.status === 'PENDING' || d.status === 'PROCESSING').length;
    const review = documents.filter((d) => d.needsManualReview).length;
    const failed = documents.filter((d) => d.status === 'FAILED').length;
    return { total, completed, processing, review, failed };
  }, [documents]);

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <div className="brand-icon">
            <Layers size={22} />
          </div>
          <div>
            <h1>DocuMind AI</h1>
            <p>Financial Document Extraction, Validation & Cross-Verification</p>
          </div>
        </div>
        <div className="topbar-actions">
          {hasActiveJobs && (
            <span className="live-pill">
              <span className="pulse-dot" />
              Live Processing
            </span>
          )}
          <button className="btn" type="button" onClick={loadDocuments}>
            <RefreshCw size={14} />
            Refresh
          </button>
        </div>
      </header>

      <section className="kpi-grid">
        <div className="kpi-card">
          <div>
            <div className="kpi-label">Documents</div>
            <div className="kpi-value">{kpis.total}</div>
          </div>
          <Layers size={20} color="#94a3b8" />
        </div>
        <div className="kpi-card">
          <div>
            <div className="kpi-label">Completed</div>
            <div className="kpi-value" style={{ color: '#34d399' }}>{kpis.completed}</div>
          </div>
          <CheckCircle2 size={20} color="#34d399" />
        </div>
        <div className="kpi-card">
          <div>
            <div className="kpi-label">In Queue</div>
            <div className="kpi-value" style={{ color: '#38bdf8' }}>{kpis.processing}</div>
          </div>
          <Clock size={20} color="#38bdf8" />
        </div>
        <div className="kpi-card">
          <div>
            <div className="kpi-label">Needs Review</div>
            <div className="kpi-value" style={{ color: '#fbbf24' }}>{kpis.review}</div>
          </div>
          <AlertTriangle size={20} color="#fbbf24" />
        </div>
        <div className="kpi-card">
          <div>
            <div className="kpi-label">Failed</div>
            <div className="kpi-value" style={{ color: '#f87171' }}>{kpis.failed}</div>
          </div>
          <XCircle size={20} color="#f87171" />
        </div>
      </section>

      <section
        className={`upload-zone ${isDragging ? 'dragging' : ''}`}
        onClick={() => fileInputRef.current?.click()}
        onDragOver={(e) => {
          e.preventDefault();
          setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={(e) => {
          e.preventDefault();
          setIsDragging(false);
          handleUploadFiles(e.dataTransfer.files);
        }}
      >
        <input
          ref={fileInputRef}
          type="file"
          multiple
          accept=".pdf,.jpg,.jpeg,.png,.tiff,.tif,.xlsx,.xls,.csv"
          style={{ display: 'none' }}
          onChange={(e) => {
            handleUploadFiles(e.target.files);
            e.target.value = '';
          }}
        />
        <div className="upload-left">
          <div className="upload-badge">
            <UploadCloud size={22} />
          </div>
          <div>
            <h3>{isUploading ? 'Uploading files...' : 'Drop invoices, scanned PDFs, images, or Excel/CSV files here'}</h3>
            <p>Supports multi-file batch upload: PDF, JPG, PNG, TIFF, XLSX, XLS, CSV</p>
          </div>
        </div>
        <button className="btn btn-primary" type="button" disabled={isUploading}>
          <UploadCloud size={15} />
          {isUploading ? 'Uploading...' : 'Select Files'}
        </button>
      </section>

      <section className="toolbar">
        <form
          className="search-form"
          onSubmit={(e) => {
            e.preventDefault();
            loadDocuments();
          }}
        >
          <div className="search-input-wrap">
            <Search size={15} />
            <input
              className="search-input"
              type="text"
              placeholder={
                searchMode === 'semantic'
                  ? 'Semantic AI search (e.g. watch and backpack order)...'
                  : 'Search by invoice #, supplier, customer, or text...'
              }
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </div>
          <div className="mode-toggle">
            <button
              type="button"
              className={`mode-btn ${searchMode === 'keyword' ? 'active' : ''}`}
              onClick={() => setSearchMode('keyword')}
            >
              <Search size={13} />
              Keyword
            </button>
            <button
              type="button"
              className={`mode-btn ${searchMode === 'semantic' ? 'active' : ''}`}
              onClick={() => setSearchMode('semantic')}
            >
              <Sparkles size={13} />
              Semantic AI
            </button>
          </div>
          <button type="submit" className="btn">
            Search
          </button>
        </form>

        <div className="filter-pills">
          {[
            { id: 'ALL', label: 'All' },
            { id: 'COMPLETED', label: 'Completed' },
            { id: 'REVIEW', label: 'Needs Review' },
            { id: 'PROCESSING', label: 'Processing' },
            { id: 'FAILED', label: 'Failed' },
          ].map((pill) => (
            <button
              key={pill.id}
              type="button"
              className={`pill ${statusFilter === pill.id ? 'active' : ''}`}
              onClick={() => setStatusFilter(pill.id)}
            >
              {pill.label}
            </button>
          ))}
        </div>
      </section>

      <main className="workspace">
        <section className="panel">
          <div className="panel-header">
            <h2>Documents ({documents.length})</h2>
          </div>
          <div className="doc-list">
            {documents.length === 0 ? (
              <div className="empty-state">No documents found. Upload a file to begin.</div>
            ) : (
              documents.map((doc) => (
                <div
                  key={doc.id}
                  className={`doc-item ${selectedDoc?.id === doc.id ? 'selected' : ''}`}
                  onClick={() => handleSelectDocument(doc)}
                >
                  <div className="doc-item-top">
                    <div className="doc-title">
                      {getFileIcon(doc.fileType)}
                      <span>{doc.fileName}</span>
                    </div>
                    <span className={getStatusBadgeClass(doc.status)}>{doc.status}</span>
                  </div>
                  <div className="doc-meta">
                    <span>
                      {doc.structuredData?.invoiceNumber
                        ? `#${doc.structuredData.invoiceNumber}`
                        : doc.fileType || 'FILE'}
                      {doc.structuredData?.total != null
                        ? ` · ${doc.structuredData.currency || ''}${doc.structuredData.total}`
                        : ''}
                    </span>
                    <span style={{ display: 'inline-flex', gap: '6px' }}>
                      {scoreMap[doc.id] != null && (
                        <span className="badge badge-processing">
                          {(scoreMap[doc.id] * 100).toFixed(0)}% match
                        </span>
                      )}
                      {doc.needsManualReview && (
                        <span className="badge badge-warning">Review</span>
                      )}
                    </span>
                  </div>
                </div>
              ))
            )}
          </div>
        </section>

        <section className="panel">
          {!selectedDoc ? (
            <div className="empty-state">Select a document from the left list to inspect extracted data and validation results.</div>
          ) : (
            <>
              <div className="panel-header">
                <div style={{ minWidth: 0 }}>
                  <h2 style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                    {selectedDoc.fileName}
                  </h2>
                </div>
                <div className="action-bar">
                  <button className="btn" type="button" onClick={handleCrossVerify} disabled={isBusy}>
                    <ShieldCheck size={14} />
                    Cross-Verify
                  </button>
                  <button className="btn" type="button" onClick={handleReprocess} disabled={isBusy}>
                    <RefreshCw size={14} />
                    Reprocess
                  </button>
                  <button className="btn btn-danger" type="button" onClick={handleDelete} disabled={isBusy}>
                    <Trash2 size={14} />
                    Delete
                  </button>
                </div>
              </div>

              <div className="inspector-body">
                {crossVerifyBanner && (
                  <div className="alert-row success">
                    <ShieldCheck size={16} style={{ flexShrink: 0, marginTop: 2 }} />
                    <div>{crossVerifyBanner}</div>
                  </div>
                )}

                {(() => {
                  const matchedEvents = (selectedDoc.processingHistory || []).filter(
                    (ev) => ev.message && ev.message.startsWith('Cross-verified with '),
                  );
                  if (matchedEvents.length === 0) return null;
                  const uniqueMessages = Array.from(new Set(matchedEvents.map((ev) => ev.message)));
                  return (
                    <div className="cross-badges">
                      {uniqueMessages.map((msg) => (
                        <span key={msg} className="badge badge-completed">
                          <ShieldCheck size={12} />
                          {msg}
                        </span>
                      ))}
                    </div>
                  );
                })()}

                {selectedDoc.errorMessage && (
                  <div className="alert-row error">
                    <XCircle size={16} style={{ flexShrink: 0, marginTop: 2 }} />
                    <div>
                      <strong>Processing Error:</strong> {selectedDoc.errorMessage}
                    </div>
                  </div>
                )}

                {selectedDoc.validationErrors && selectedDoc.validationErrors.length > 0 && (
                  <div className="alerts-box">
                    {selectedDoc.validationErrors.map((err, idx) => (
                      <div
                        key={`${err.code}-${idx}`}
                        className={`alert-row ${err.severity === 'ERROR' ? 'error' : 'warning'}`}
                      >
                        <AlertTriangle size={16} style={{ flexShrink: 0, marginTop: 2 }} />
                        <div>
                          <strong>{err.code}</strong> ({err.field}): {err.message}
                        </div>
                      </div>
                    ))}
                  </div>
                )}

                <div className="tabs">
                  <button
                    type="button"
                    className={`tab-btn ${activeTab === 'structured' ? 'active' : ''}`}
                    onClick={() => setActiveTab('structured')}
                  >
                    Extracted & Manual Correction
                  </button>
                  <button
                    type="button"
                    className={`tab-btn ${activeTab === 'text' ? 'active' : ''}`}
                    onClick={() => setActiveTab('text')}
                  >
                    OCR / Raw Text
                  </button>
                  <button
                    type="button"
                    className={`tab-btn ${activeTab === 'history' ? 'active' : ''}`}
                    onClick={() => setActiveTab('history')}
                  >
                    History & JSON
                  </button>
                </div>

                {activeTab === 'structured' && (
                  <form onSubmit={handleSaveCorrection} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
                    <div className="form-grid">
                      <div className="field">
                        <label>Invoice Number</label>
                        <input
                          value={formState.invoiceNumber}
                          onChange={(e) => setFormState({ ...formState, invoiceNumber: e.target.value })}
                          placeholder="e.g. 6000000001"
                        />
                      </div>
                      <div className="field">
                        <label>Invoice Date</label>
                        <input
                          value={formState.invoiceDate}
                          onChange={(e) => setFormState({ ...formState, invoiceDate: e.target.value })}
                          placeholder="e.g. 2026-12-01"
                        />
                      </div>
                      <div className="field">
                        <label>Supplier Name</label>
                        <input
                          value={formState.supplierName}
                          onChange={(e) => setFormState({ ...formState, supplierName: e.target.value })}
                        />
                      </div>
                      <div className="field">
                        <label>Customer Name</label>
                        <input
                          value={formState.customerName}
                          onChange={(e) => setFormState({ ...formState, customerName: e.target.value })}
                        />
                      </div>
                      <div className="field">
                        <label>Subtotal</label>
                        <input
                          type="number"
                          step="any"
                          value={formState.subtotal}
                          onChange={(e) => setFormState({ ...formState, subtotal: e.target.value })}
                        />
                      </div>
                      <div className="field">
                        <label>Tax</label>
                        <input
                          type="number"
                          step="any"
                          value={formState.tax}
                          onChange={(e) => setFormState({ ...formState, tax: e.target.value })}
                        />
                      </div>
                      <div className="field">
                        <label>Total</label>
                        <input
                          type="number"
                          step="any"
                          value={formState.total}
                          onChange={(e) => setFormState({ ...formState, total: e.target.value })}
                        />
                      </div>
                      <div className="field">
                        <label>Currency</label>
                        <input
                          value={formState.currency}
                          onChange={(e) => setFormState({ ...formState, currency: e.target.value })}
                          placeholder="USD / $ / BDT"
                        />
                      </div>
                    </div>

                    <div className="line-items-wrap">
                      <div className="line-items-header">
                        <span>Line Items ({formState.lineItems.length})</span>
                        <button type="button" className="btn" onClick={addLineItem}>
                          <Plus size={13} />
                          Add Row
                        </button>
                      </div>
                      {formState.lineItems.length > 0 && (
                        <table className="line-items-table">
                          <thead>
                            <tr>
                              <th>Description</th>
                              <th style={{ width: 80 }}>Qty</th>
                              <th style={{ width: 100 }}>Unit Price</th>
                              <th style={{ width: 100 }}>Amount</th>
                              <th style={{ width: 46 }} />
                            </tr>
                          </thead>
                          <tbody>
                            {formState.lineItems.map((item, idx) => (
                              <tr key={idx}>
                                <td>
                                  <input
                                    value={item.description}
                                    onChange={(e) => updateLineItem(idx, 'description', e.target.value)}
                                  />
                                </td>
                                <td>
                                  <input
                                    type="number"
                                    step="any"
                                    value={item.quantity}
                                    onChange={(e) => updateLineItem(idx, 'quantity', e.target.value)}
                                  />
                                </td>
                                <td>
                                  <input
                                    type="number"
                                    step="any"
                                    value={item.unitPrice}
                                    onChange={(e) => updateLineItem(idx, 'unitPrice', e.target.value)}
                                  />
                                </td>
                                <td>
                                  <input
                                    type="number"
                                    step="any"
                                    value={item.amount}
                                    onChange={(e) => updateLineItem(idx, 'amount', e.target.value)}
                                  />
                                </td>
                                <td>
                                  <button
                                    type="button"
                                    className="btn btn-danger"
                                    style={{ padding: '5px 8px' }}
                                    onClick={() => removeLineItem(idx)}
                                  >
                                    <Trash2 size={12} />
                                  </button>
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      )}
                    </div>

                    <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                      <button type="submit" className="btn btn-primary" disabled={isBusy}>
                        <Save size={15} />
                        {isBusy ? 'Saving...' : 'Save & Re-Validate'}
                      </button>
                    </div>
                  </form>
                )}

                {activeTab === 'text' && (
                  <pre className="code-block">
                    {selectedDoc.extractedText || 'No extracted text available yet.'}
                  </pre>
                )}

                {activeTab === 'history' && (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
                    <div className="timeline">
                      {(selectedDoc.processingHistory || []).map((ev, idx) => (
                        <div key={idx} className="timeline-item">
                          <div>
                            <span className={getStatusBadgeClass(ev.status)} style={{ marginRight: 8 }}>
                              {ev.status}
                            </span>
                            <span>{ev.message}</span>
                          </div>
                          <span style={{ color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                            {ev.timestamp ? new Date(ev.timestamp).toLocaleTimeString() : ''}
                          </span>
                        </div>
                      ))}
                    </div>
                    <pre className="code-block">
                      {JSON.stringify(selectedDoc.structuredData ?? {}, null, 2)}
                    </pre>
                  </div>
                )}
              </div>
            </>
          )}
        </section>
      </main>

      {toast && <div className="toast">{toast}</div>}
    </div>
  );
}
