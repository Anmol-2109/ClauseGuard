"use client";

import React, { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { FileText, Upload, Trash2, RefreshCw, Search, Eye, PlusCircle } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import { DocumentDetail, documentsApi, DocumentSummary } from "@/lib/api";

export default function DocumentsPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [search, setSearch] = useState("");
  const [docTypeFilter, setDocTypeFilter] = useState("");
  const [uploading, setUploading] = useState(false);
  const [uploadType, setUploadType] = useState("CONTRACT");
  const [selectedDoc, setSelectedDoc] = useState<DocumentDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  const loadDocs = useCallback(async () => {
    const res = await documentsApi.list(search || undefined, docTypeFilter || undefined);
    if (res.success && res.data) setDocs(res.data);
  }, [search, docTypeFilter]);

  useEffect(() => {
    if (user) loadDocs();
  }, [user, loadDocs]);

  // Poll in-progress documents every 2s
  useEffect(() => {
    const hasPending = docs.some((d) => d.status !== "COMPLETED" && d.status !== "FAILED");
    if (!hasPending) return;
    const timer = setInterval(loadDocs, 2000);
    return () => clearInterval(timer);
  }, [docs, loadDocs]);

  const validateFile = (file: File): string | null => {
    const lower = file.name.toLowerCase();
    if (!lower.endsWith(".pdf") && !lower.endsWith(".docx")) {
      return "Only .pdf and .docx files are supported.";
    }
    if (file.size === 0) {
      return "Selected file is empty.";
    }
    if (file.size > 25 * 1024 * 1024) {
      return "File exceeds the 25 MB maximum size limit.";
    }
    return null;
  };

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const validationErr = validateFile(file);
    if (validationErr) {
      setError(validationErr);
      e.target.value = "";
      return;
    }
    setError(null);
    setUploading(true);
    try {
      const res = await documentsApi.upload(file, undefined, uploadType);
      if (!res.success) setError(res.error?.detail || res.message || "Upload failed");
      await loadDocs();
    } finally {
      setUploading(false);
      e.target.value = "";
    }
  };

  const handleVersionUpload = async (docId: string, e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setError(null);
    const res = await documentsApi.uploadVersion(docId, file);
    if (!res.success) setError(res.error?.detail || res.message || "Version upload failed");
    await loadDocs();
    e.target.value = "";
  };

  const openDetail = async (id: string) => {
    const res = await documentsApi.get(id);
    if (res.success && res.data) setSelectedDoc(res.data);
  };

  const handleDelete = async (id: string) => {
    await documentsApi.delete(id);
    if (selectedDoc?.id === id) setSelectedDoc(null);
    await loadDocs();
  };

  const handleRetry = async (id: string) => {
    await documentsApi.retry(id);
    await loadDocs();
  };

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-xl font-semibold text-slate-900">My Documents</h1>
            <p className="text-xs text-slate-500">Upload PDF or DOCX contracts, policies, or regulatory references.</p>
          </div>
          <div className="flex items-center gap-2">
            <select
              value={uploadType}
              onChange={(e) => setUploadType(e.target.value)}
              className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-medium text-slate-700"
            >
              <option value="CONTRACT">Contract</option>
              <option value="POLICY">Policy</option>
              <option value="REGULATORY">Regulatory</option>
              <option value="TEMPLATE">Template</option>
            </select>
            <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-xs font-medium text-white hover:bg-blue-700">
              <Upload className="h-4 w-4" />
              {uploading ? "Uploading..." : "Upload PDF / DOCX"}
              <input type="file" accept=".pdf,.docx" className="hidden" onChange={handleUpload} disabled={uploading} />
            </label>
          </div>
        </div>

        {error && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-2.5 text-xs text-red-700">{error}</div>
        )}

        <div className="flex flex-wrap gap-3">
          <div className="relative flex-1 min-w-[220px]">
            <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search documents..."
              className="w-full rounded-lg border border-slate-300 bg-white py-2 pl-9 pr-3 text-sm focus:border-blue-500 focus:outline-none"
            />
          </div>
          <select
            value={docTypeFilter}
            onChange={(e) => setDocTypeFilter(e.target.value)}
            className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-700"
          >
            <option value="">All Types</option>
            <option value="CONTRACT">Contract</option>
            <option value="POLICY">Policy</option>
            <option value="REGULATORY">Regulatory</option>
            <option value="TEMPLATE">Template</option>
          </select>
        </div>

        <div className="grid gap-6 lg:grid-cols-3">
          <div className="lg:col-span-2 space-y-3">
            {docs.length === 0 ? (
              <div className="rounded-xl border border-dashed border-slate-300 bg-white p-10 text-center">
                <FileText className="mx-auto h-8 w-8 text-slate-400" />
                <p className="mt-2 text-sm font-medium text-slate-700">No documents found</p>
                <p className="mt-1 text-xs text-slate-500">Upload a PDF or DOCX agreement to begin analysis.</p>
              </div>
            ) : (
              docs.map((doc) => (
                <div key={doc.id} className="flex items-center justify-between rounded-xl border border-slate-200 bg-white p-4 shadow-xs">
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <p className="truncate text-sm font-semibold text-slate-900">{doc.title}</p>
                      <span className="rounded bg-slate-100 px-2 py-0.5 text-[10px] font-medium text-slate-600">
                        {doc.documentType}
                      </span>
                      <span className={`rounded-full px-2 py-0.5 text-[10px] font-medium ${
                        doc.status === "COMPLETED" ? "bg-emerald-50 text-emerald-700"
                          : doc.status === "FAILED" ? "bg-red-50 text-red-700"
                          : "bg-amber-50 text-amber-700"
                      }`}>
                        {doc.status}
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-slate-500">
                      {doc.agreementType || "Agreement"} · v{doc.latestVersionNumber} · {doc.pageCount} page(s)
                    </p>
                  </div>
                  <div className="flex items-center gap-1.5">
                    <button onClick={() => openDetail(doc.id)} title="Inspect" className="rounded-lg p-2 text-slate-500 hover:bg-slate-100 hover:text-blue-600">
                      <Eye className="h-4 w-4" />
                    </button>
                    <label title="Upload new version" className="cursor-pointer rounded-lg p-2 text-slate-500 hover:bg-slate-100 hover:text-blue-600">
                      <PlusCircle className="h-4 w-4" />
                      <input type="file" accept=".pdf,.docx" className="hidden" onChange={(e) => handleVersionUpload(doc.id, e)} />
                    </label>
                    {doc.status === "FAILED" && (
                      <button onClick={() => handleRetry(doc.id)} title="Retry ingestion" className="rounded-lg p-2 text-amber-600 hover:bg-amber-50">
                        <RefreshCw className="h-4 w-4" />
                      </button>
                    )}
                    <button onClick={() => handleDelete(doc.id)} title="Delete" className="rounded-lg p-2 text-slate-400 hover:bg-red-50 hover:text-red-600">
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>

          {/* Metadata & Preview Panel */}
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            {selectedDoc ? (
              <div className="space-y-4">
                <div>
                  <h2 className="text-sm font-semibold text-slate-900">{selectedDoc.title}</h2>
                  <p className="text-xs text-slate-500">
                    v{selectedDoc.currentVersion?.versionNumber} · {selectedDoc.currentVersion?.originalFilename}
                  </p>
                </div>
                {selectedDoc.metadata && (
                  <div className="space-y-1.5 rounded-lg bg-slate-50 p-3 text-xs">
                    <p><span className="font-medium text-slate-600">Type:</span> {selectedDoc.metadata.agreementType || "N/A"}</p>
                    <p><span className="font-medium text-slate-600">Jurisdiction:</span> {selectedDoc.metadata.governingJurisdiction || "N/A"}</p>
                    <p><span className="font-medium text-slate-600">Effective:</span> {selectedDoc.metadata.effectiveDate || "N/A"}</p>
                    <p><span className="font-medium text-slate-600">Parties:</span> {selectedDoc.metadata.parties?.join(", ") || "N/A"}</p>
                  </div>
                )}
                <div>
                  <h3 className="mb-2 text-xs font-semibold text-slate-700">Extracted Pages ({selectedDoc.pages.length})</h3>
                  <div className="max-h-80 space-y-2 overflow-y-auto pr-1">
                    {selectedDoc.pages.map((p) => (
                      <div key={p.pageNumber} className="rounded-lg border border-slate-100 p-2.5 text-xs">
                        <p className="font-semibold text-slate-700">Page {p.pageNumber} {p.heading ? `— ${p.heading}` : ""}</p>
                        <p className="mt-1 whitespace-pre-wrap text-slate-600 line-clamp-4">{p.content}</p>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            ) : (
              <p className="text-xs text-slate-500">Select a document to inspect extracted metadata and page previews.</p>
            )}
          </div>
        </div>
      </div>
    </AppShell>
  );
}
