const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api/documents';

async function handleResponse(response) {
  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    try {
      const err = await response.json();
      message = err.message || err.error || message;
    } catch {
      // ignore JSON parse failure on non-JSON error responses
    }
    throw new Error(message);
  }
  if (response.status === 204) {
    return null;
  }
  return response.json();
}

export async function uploadDocuments(files) {
  const formData = new FormData();
  for (const file of files) {
    formData.append('files', file);
  }
  const response = await fetch(`${API_BASE}/upload`, {
    method: 'POST',
    body: formData,
  });
  return handleResponse(response);
}

export async function fetchDocuments({ status = '', keyword = '', needsReview = false } = {}) {
  const params = new URLSearchParams();
  if (status) params.set('status', status);
  if (keyword) params.set('keyword', keyword);
  if (needsReview) params.set('needsReview', 'true');
  const queryString = params.toString();
  const url = queryString ? `${API_BASE}?${queryString}` : API_BASE;
  const response = await fetch(url);
  return handleResponse(response);
}

export async function semanticSearchDocuments(query, limit = 15) {
  const params = new URLSearchParams({ q: query, limit: String(limit) });
  const response = await fetch(`${API_BASE}/search/semantic?${params.toString()}`);
  return handleResponse(response);
}

export async function fetchDocumentById(id) {
  const response = await fetch(`${API_BASE}/${id}`);
  return handleResponse(response);
}

export async function saveManualCorrection(id, correctedInvoice) {
  const response = await fetch(`${API_BASE}/${id}/corrections`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(correctedInvoice),
  });
  return handleResponse(response);
}

export async function reprocessDocument(id) {
  const response = await fetch(`${API_BASE}/${id}/reprocess`, {
    method: 'POST',
  });
  return handleResponse(response);
}

export async function crossVerifyDocument(id) {
  const response = await fetch(`${API_BASE}/${id}/cross-verify`, {
    method: 'POST',
  });
  return handleResponse(response);
}

export async function deleteDocument(id) {
  const response = await fetch(`${API_BASE}/${id}`, {
    method: 'DELETE',
  });
  return handleResponse(response);
}
