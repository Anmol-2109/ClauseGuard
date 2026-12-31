"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { GitCompare } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import { compareApi, ComparisonResponse, documentsApi, DocumentSummary } from "@/lib/api";

export default function ComparePage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [baseId, setBaseId] = useState("");
  const [targetId, setTargetId] = useState("");
  const [comparing, setComparing] = useState(false);
  const [result, setResult] = useState<ComparisonResponse | null>(null);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  useEffect(() => {
    if (!user) return;
    documentsApi.list().then((r) => {
      if (r.success && r.data) {
        const ready = r.data.filter((d) => d.searchable);
        setDocs(ready);
        if (ready.length >= 1) setBaseId(ready[0].id);
        if (ready.length >= 2) setTargetId(ready[1].id);
      }
    });
  }, [user]);

  const runCompare = async () => {
    if (!baseId || !targetId) return;
    setComparing(true);
    try {
      const res = await compareApi.compare(baseId, targetId);
      if (res.success && res.data) setResult(res.data);
    } finally {
      setComparing(false);
    }
  };

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        <div className="flex flex-wrap items-end justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex flex-wrap gap-4">
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Base Agreement</label>
              <select value={baseId} onChange={(e) => setBaseId(e.target.value)} className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
                {docs.map((d) => <option key={d.id} value={d.id}>{d.title}</option>)}
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs font-medium text-slate-600">Revised / Target Agreement</label>
              <select value={targetId} onChange={(e) => setTargetId(e.target.value)} className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
                {docs.map((d) => <option key={d.id} value={d.id}>{d.title}</option>)}
              </select>
            </div>
          </div>
          <button
            onClick={runCompare}
            disabled={comparing || !baseId || !targetId}
            className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50"
          >
            <GitCompare className="h-4 w-4" />
            {comparing ? "Comparing..." : "Compare Clauses"}
          </button>
        </div>

        {result && (
          <div className="space-y-4">
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              <div className="rounded-lg border border-emerald-200 bg-emerald-50 p-3 text-xs font-semibold text-emerald-800">
                Added: {result.addedCount}
              </div>
              <div className="rounded-lg border border-red-200 bg-red-50 p-3 text-xs font-semibold text-red-800">
                Removed: {result.removedCount}
              </div>
              <div className="rounded-lg border border-amber-200 bg-amber-50 p-3 text-xs font-semibold text-amber-800">
                Modified: {result.modifiedCount}
              </div>
              <div className="rounded-lg border border-slate-200 bg-white p-3 text-xs font-semibold text-slate-700">
                Unchanged: {result.unchangedCount}
              </div>
            </div>

            <div className="space-y-3">
              {result.diffs.map((d, i) => (
                <div key={i} className="rounded-xl border border-slate-200 bg-white p-4">
                  <div className="flex items-center justify-between">
                    <span className="text-sm font-semibold text-slate-900">{d.clauseKey}</span>
                    <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                      d.diffType === "ADDED" ? "bg-emerald-100 text-emerald-800"
                        : d.diffType === "REMOVED" ? "bg-red-100 text-red-800"
                        : d.diffType === "MODIFIED" ? "bg-amber-100 text-amber-800"
                        : "bg-slate-100 text-slate-600"
                    }`}>
                      {d.diffType}
                    </span>
                  </div>
                  <p className="mt-1 text-xs text-slate-500">{d.significanceExplanation}</p>
                  <div className="mt-3 grid gap-3 md:grid-cols-2">
                    <div className="rounded-lg bg-slate-50 p-3 text-xs text-slate-700">
                      <p className="mb-1 font-semibold text-slate-500">Base ({result.baseTitle})</p>
                      <p className="whitespace-pre-wrap">{d.baseContent || "—"}</p>
                    </div>
                    <div className="rounded-lg bg-slate-50 p-3 text-xs text-slate-700">
                      <p className="mb-1 font-semibold text-slate-500">Target ({result.targetTitle})</p>
                      <p className="whitespace-pre-wrap">{d.targetContent || "—"}</p>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </AppShell>
  );
}
