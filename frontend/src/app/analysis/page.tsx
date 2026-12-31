"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { ScanSearch, Sparkles, Check, X } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import {
  amendmentsApi, analysisApi, AnalysisDetail, documentsApi, DocumentSummary, SuggestedAmendment
} from "@/lib/api";

export default function AnalysisPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [selectedDocId, setSelectedDocId] = useState("");
  const [jurisdiction, setJurisdiction] = useState("California");
  const [running, setRunning] = useState(false);
  const [detail, setDetail] = useState<AnalysisDetail | null>(null);
  const [amendments, setAmendments] = useState<SuggestedAmendment[]>([]);
  const [concern, setConcern] = useState("");
  const [suggesting, setSuggesting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  useEffect(() => {
    if (!user) return;
    documentsApi.list().then((r) => {
      if (r.success && r.data) {
        const ready = r.data.filter((d) => d.searchable);
        setDocs(ready);
        if (ready.length > 0 && !selectedDocId) setSelectedDocId(ready[0].id);
      }
    });
  }, [user, selectedDocId]);

  useEffect(() => {
    if (user && selectedDocId) {
      amendmentsApi.list(selectedDocId).then((r) => r.success && r.data && setAmendments(r.data));
    }
  }, [user, selectedDocId]);

  const runAnalysis = async () => {
    if (!selectedDocId) return;
    setError(null);
    setRunning(true);
    try {
      const res = await analysisApi.analyze(selectedDocId, jurisdiction || undefined);
      if (res.success && res.data) {
        setDetail(res.data);
      } else {
        setError(res.error?.detail || res.message || "Contract analysis failed.");
      }
    } catch {
      setError("Request failed or timed out while waiting for the model.");
    } finally {
      setRunning(false);
    }
  };

  const suggestAmendment = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedDocId || !concern.trim()) return;
    setSuggesting(true);
    try {
      const res = await amendmentsApi.suggest(selectedDocId, concern);
      if (res.success && res.data) {
        setAmendments((prev) => [res.data!, ...prev]);
        setConcern("");
      }
    } finally {
      setSuggesting(false);
    }
  };

  const handleReview = async (id: string, wording: string, status: "APPROVED" | "REJECTED") => {
    const res = await amendmentsApi.review(id, wording, status);
    if (res.success && res.data) {
      setAmendments((prev) => prev.map((a) => (a.id === id ? res.data! : a)));
    }
  };

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        <div className="flex flex-wrap items-end justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex flex-wrap gap-3">
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Select Contract</label>
              <select
                value={selectedDocId}
                onChange={(e) => setSelectedDocId(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800"
              >
                {docs.map((d) => <option key={d.id} value={d.id}>{d.title}</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Jurisdiction</label>
              <input
                type="text"
                value={jurisdiction}
                onChange={(e) => setJurisdiction(e.target.value)}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
          </div>
          <button
            onClick={runAnalysis}
            disabled={running || !selectedDocId}
            className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50"
          >
            <ScanSearch className="h-4 w-4" />
            {running ? "Analyzing..." : "Run Contract Analysis"}
          </button>
        </div>

        {error && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-2.5 text-xs text-red-700">{error}</div>
        )}

        {detail && (
          <div className="space-y-6">
            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="text-sm font-semibold text-slate-900">Executive Summary</h2>
              <p className="mt-2 whitespace-pre-wrap text-sm leading-relaxed text-slate-700">
                {detail.analysis.executiveSummary}
              </p>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="text-sm font-semibold text-slate-900">
                Risk Findings ({detail.riskFindings.length})
              </h2>
              <div className="mt-3 space-y-3">
                {detail.riskFindings.map((r) => (
                  <div key={r.id} className="rounded-lg border border-slate-200 p-4">
                    <div className="flex items-center justify-between">
                      <span className="text-sm font-semibold text-slate-900">{r.riskTitle}</span>
                      <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                        r.riskBand === "CRITICAL" || r.riskBand === "HIGH"
                          ? "bg-red-100 text-red-800"
                          : "bg-amber-100 text-amber-800"
                      }`}>
                        {r.riskBand} · Score {r.riskScore}/25
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-slate-600">{r.explanation}</p>
                    {r.citationSnippet && (
                      <p className="mt-2 rounded bg-slate-50 p-2.5 text-xs text-slate-700">
                        <span className="font-medium">Evidence (p.{r.pageNumber}, {r.clauseId}):</span> {r.citationSnippet}
                      </p>
                    )}
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {/* Suggested Amendments */}
        <div className="rounded-xl border border-slate-200 bg-white p-5 space-y-4">
          <div className="flex items-center gap-2">
            <Sparkles className="h-4 w-4 text-blue-600" />
            <h2 className="text-sm font-semibold text-slate-900">Suggested Amendments (Human Approval Required)</h2>
          </div>

          <form onSubmit={suggestAmendment} className="flex gap-2">
            <input
              type="text"
              value={concern}
              onChange={(e) => setConcern(e.target.value)}
              placeholder="Describe a clause concern (e.g., unilateral termination without notice)..."
              className="flex-1 rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
            <button
              type="submit"
              disabled={suggesting || !selectedDocId}
              className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50"
            >
              {suggesting ? "Drafting..." : "Propose Wording"}
            </button>
          </form>

          <div className="space-y-3">
            {amendments.map((a) => (
              <div key={a.id} className="rounded-lg border border-slate-200 p-4 text-xs space-y-2">
                <div className="flex items-center justify-between">
                  <span className="font-semibold text-slate-900">Concern: {a.concern}</span>
                  <span className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${
                    a.approvalStatus === "APPROVED" ? "bg-emerald-100 text-emerald-800"
                      : a.approvalStatus === "REJECTED" ? "bg-red-100 text-red-800"
                      : "bg-amber-100 text-amber-800"
                  }`}>
                    {a.approvalStatus}
                  </span>
                </div>
                <p className="rounded bg-slate-50 p-2 text-slate-600"><strong>Original:</strong> {a.originalClause}</p>
                <p className="rounded bg-blue-50 p-2 text-blue-900"><strong>Suggested:</strong> {a.suggestedWording}</p>
                {a.approvalStatus === "PENDING" && (
                  <div className="flex gap-2 pt-1">
                    <button
                      onClick={() => handleReview(a.id, a.suggestedWording, "APPROVED")}
                      className="inline-flex items-center gap-1 rounded bg-emerald-600 px-3 py-1 text-white hover:bg-emerald-700"
                    >
                      <Check className="h-3.5 w-3.5" /> Approve
                    </button>
                    <button
                      onClick={() => handleReview(a.id, a.suggestedWording, "REJECTED")}
                      className="inline-flex items-center gap-1 rounded bg-slate-200 px-3 py-1 text-slate-700 hover:bg-slate-300"
                    >
                      <X className="h-3.5 w-3.5" /> Reject
                    </button>
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      </div>
    </AppShell>
  );
}
