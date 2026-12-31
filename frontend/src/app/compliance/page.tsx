"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { ShieldCheck } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import { complianceApi, documentsApi, DocumentSummary } from "@/lib/api";

interface MatrixRow {
  requirement: string;
  finding: string;
  contractEvidence: string;
  pageNumber?: number;
  clauseId?: string;
  explanation: string;
}

export default function CompliancePage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [selectedDocId, setSelectedDocId] = useState("");
  const [jurisdiction, setJurisdiction] = useState("California");
  const [reqText, setReqText] = useState(
    "Clear termination notice period\nReasonable limitation of liability cap\nMutual confidentiality obligations\nData protection and privacy safeguards"
  );
  const [running, setRunning] = useState(false);
  const [rows, setRows] = useState<MatrixRow[]>([]);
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

  const runCheck = async () => {
    if (!selectedDocId) return;
    setError(null);
    setRunning(true);
    try {
      const reqs = reqText.split("\n").map((s) => s.trim()).filter(Boolean);
      const res = await complianceApi.check(selectedDocId, jurisdiction, reqs);
      if (res.success && res.data) {
        setRows(JSON.parse(res.data.matrixJson));
      } else {
        setError(res.error?.detail || res.message || "Compliance check failed.");
      }
    } catch {
      setError("Request failed or timed out while waiting for the model.");
    } finally {
      setRunning(false);
    }
  };

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        <div className="rounded-xl border border-slate-200 bg-white p-5 space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Contract</label>
              <select value={selectedDocId} onChange={(e) => setSelectedDocId(e.target.value)} className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
                {docs.map((d) => <option key={d.id} value={d.id}>{d.title}</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Jurisdiction</label>
              <input type="text" value={jurisdiction} onChange={(e) => setJurisdiction(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
          </div>
          <div>
            <label className="mb-1 block text-xs font-medium text-slate-600">Requirements (one per line)</label>
            <textarea rows={4} value={reqText} onChange={(e) => setReqText(e.target.value)} className="w-full rounded-lg border border-slate-300 p-3 text-sm" />
          </div>
          <button
            onClick={runCheck}
            disabled={running || !selectedDocId}
            className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50"
          >
            <ShieldCheck className="h-4 w-4" />
            {running ? "Checking..." : "Run Compliance Matrix"}
          </button>
        </div>

        {error && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-4 py-2.5 text-xs text-red-700">{error}</div>
        )}

        {rows.length > 0 && (
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-slate-200 bg-slate-50 text-slate-600">
                <tr>
                  <th className="px-4 py-3 font-semibold">Requirement</th>
                  <th className="px-4 py-3 font-semibold">Finding</th>
                  <th className="px-4 py-3 font-semibold">Contract Evidence</th>
                  <th className="px-4 py-3 font-semibold">Explanation</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {rows.map((r, idx) => (
                  <tr key={idx}>
                    <td className="px-4 py-3 font-medium text-slate-900">{r.requirement}</td>
                    <td className="px-4 py-3">
                      <span className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                        r.finding === "MEETS" ? "bg-emerald-100 text-emerald-800"
                          : r.finding === "POTENTIAL_GAP" ? "bg-red-100 text-red-800"
                          : "bg-amber-100 text-amber-800"
                      }`}>
                        {r.finding}
                      </span>
                    </td>
                    <td className="px-4 py-3 max-w-md text-slate-600">{r.contractEvidence}</td>
                    <td className="px-4 py-3 text-slate-500">{r.explanation}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </AppShell>
  );
}
