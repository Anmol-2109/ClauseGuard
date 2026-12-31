"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AlertTriangle, FileDown, FilePlus } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import {
  analysisApi, documentsApi, DocumentSummary, GeneratedReport, getStoredAccessToken, reportsApi, RiskFinding
} from "@/lib/api";

export default function RisksAndReportsPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [risks, setRisks] = useState<RiskFinding[]>([]);
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [reports, setReports] = useState<GeneratedReport[]>([]);
  const [selectedDocId, setSelectedDocId] = useState("");
  const [reportType, setReportType] = useState("FULL");
  const [generating, setGenerating] = useState(false);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  useEffect(() => {
    if (!user) return;
    analysisApi.allRisks().then((r) => r.success && r.data && setRisks(r.data));
    reportsApi.list().then((r) => r.success && r.data && setReports(r.data));
    documentsApi.list().then((r) => {
      if (r.success && r.data) {
        const ready = r.data.filter((d) => d.searchable);
        setDocs(ready);
        if (ready.length > 0 && !selectedDocId) setSelectedDocId(ready[0].id);
      }
    });
  }, [user, selectedDocId]);

  const generateReport = async () => {
    if (!selectedDocId) return;
    setGenerating(true);
    try {
      const res = await reportsApi.generate(selectedDocId, reportType);
      if (res.success && res.data) setReports((prev) => [res.data!, ...prev]);
    } finally {
      setGenerating(false);
    }
  };

  const downloadReport = async (r: GeneratedReport, format: "md" | "pdf" = "md") => {
    const token = getStoredAccessToken();
    const res = await fetch(reportsApi.downloadUrl(r.id, format), {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      credentials: "include",
    });
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `${r.title.replace(/[^a-zA-Z0-9._-]/g, "_")}.${format}`;
    a.click();
    URL.revokeObjectURL(url);
  };

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        {/* Generate Report Bar */}
        <div className="flex flex-wrap items-end justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex flex-wrap gap-3">
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Document</label>
              <select value={selectedDocId} onChange={(e) => setSelectedDocId(e.target.value)} className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
                {docs.map((d) => <option key={d.id} value={d.id}>{d.title}</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Report Type</label>
              <select value={reportType} onChange={(e) => setReportType(e.target.value)} className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
                <option value="FULL">Full Report</option>
                <option value="RISK">Risk Report</option>
                <option value="COMPLIANCE">Compliance Report</option>
                <option value="AMENDMENTS">Amendments Report</option>
              </select>
            </div>
          </div>
          <button
            onClick={generateReport}
            disabled={generating || !selectedDocId}
            className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50"
          >
            <FilePlus className="h-4 w-4" />
            {generating ? "Generating..." : "Generate Report"}
          </button>
        </div>

        {/* Risk Findings */}
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
            <AlertTriangle className="h-4 w-4 text-amber-500" />
            All Risk Findings ({risks.length})
          </h2>
          {risks.length === 0 ? (
            <p className="mt-3 text-xs text-slate-500">No risk findings recorded yet.</p>
          ) : (
            <div className="mt-3 space-y-2">
              {risks.map((r) => (
                <div key={r.id} className="flex items-center justify-between rounded-lg border border-slate-100 p-3 text-xs">
                  <div>
                    <p className="font-semibold text-slate-900">{r.riskTitle}</p>
                    <p className="text-slate-500">Clause {r.clauseId || "N/A"} · Page {r.pageNumber}</p>
                  </div>
                  <span className="rounded bg-amber-100 px-2.5 py-0.5 font-semibold text-amber-800">
                    {r.riskBand} ({r.riskScore}/25)
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Generated Reports */}
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <h2 className="text-sm font-semibold text-slate-900">Generated Reports ({reports.length})</h2>
          {reports.length === 0 ? (
            <p className="mt-3 text-xs text-slate-500">No reports generated yet.</p>
          ) : (
            <div className="mt-3 divide-y divide-slate-100">
              {reports.map((rep) => (
                <div key={rep.id} className="flex items-center justify-between py-3 text-sm">
                  <div>
                    <p className="font-medium text-slate-900">{rep.title}</p>
                    <p className="text-xs text-slate-500">{rep.reportType} · {new Date(rep.createdAt).toLocaleString()}</p>
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      onClick={() => downloadReport(rep, "md")}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
                    >
                      <FileDown className="h-4 w-4" /> .md
                    </button>
                    <button
                      onClick={() => downloadReport(rep, "pdf")}
                      className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800"
                    >
                      <FileDown className="h-4 w-4" /> .pdf
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </AppShell>
  );
}
