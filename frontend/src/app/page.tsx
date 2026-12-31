"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  Cpu, FileText, ShieldCheck, MessageSquare, CheckCircle2,
  AlertCircle, AlertTriangle, ArrowRight, Upload
} from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import {
  AiStatusResponse, analysisApi, documentsApi, DocumentSummary, RiskFinding, systemApi
} from "@/lib/api";

export default function DashboardPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [aiStatus, setAiStatus] = useState<AiStatusResponse | null>(null);
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [risks, setRisks] = useState<RiskFinding[]>([]);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  useEffect(() => {
    if (!user) return;
    systemApi.aiStatus().then((r) => r.success && r.data && setAiStatus(r.data));
    documentsApi.list().then((r) => r.success && r.data && setDocs(r.data));
    analysisApi.allRisks().then((r) => r.success && r.data && setRisks(r.data));
  }, [user]);

  if (loading || !user) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 text-sm text-slate-500">
        Loading workspace...
      </div>
    );
  }

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-semibold tracking-tight text-slate-900">
              Welcome back, {user.fullName}
            </h1>
            <p className="mt-1 text-sm text-slate-500">
              Upload agreements, ask grounded questions, detect risks, and verify compliance.
            </p>
          </div>
          <Link
            href="/documents"
            className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700"
          >
            <Upload className="h-4 w-4" />
            Upload Agreement
          </Link>
        </div>

        {/* AI Runtime Provider Card */}
        <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <Cpu className="h-5 w-5 text-blue-600" />
              <h2 className="text-sm font-semibold text-slate-900">Active AI Provider Configuration</h2>
            </div>
            <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-medium text-slate-600">
              Provider-Agnostic
            </span>
          </div>

          {aiStatus ? (
            <div className="mt-4 grid gap-4 sm:grid-cols-2">
              <div className="rounded-lg border border-slate-100 bg-slate-50 p-3.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-medium text-slate-500">LLM Chat / Reasoning</span>
                  {aiStatus.llmConfigured ? (
                    <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700">
                      <CheckCircle2 className="h-3.5 w-3.5" /> Ready
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 text-xs font-medium text-amber-700">
                      <AlertCircle className="h-3.5 w-3.5" /> Key Needed
                    </span>
                  )}
                </div>
                <p className="mt-1 text-sm font-semibold text-slate-900">
                  {aiStatus.llmProvider} / {aiStatus.llmModel}
                </p>
              </div>
              <div className="rounded-lg border border-slate-100 bg-slate-50 p-3.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-medium text-slate-500">Embeddings</span>
                  {aiStatus.embeddingConfigured ? (
                    <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700">
                      <CheckCircle2 className="h-3.5 w-3.5" /> Ready
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 text-xs font-medium text-amber-700">
                      <AlertCircle className="h-3.5 w-3.5" /> Key Needed
                    </span>
                  )}
                </div>
                <p className="mt-1 text-sm font-semibold text-slate-900">
                  {aiStatus.embeddingProvider} / {aiStatus.embeddingModel} ({aiStatus.embeddingDimensions}d)
                </p>
              </div>
            </div>
          ) : (
            <p className="mt-3 text-xs text-slate-500">Checking backend AI status...</p>
          )}
        </div>

        {/* Quick Actions */}
        <div className="grid gap-4 md:grid-cols-3">
          <Link href="/documents" className="group rounded-xl border border-slate-200 bg-white p-5 shadow-xs hover:border-blue-300">
            <FileText className="h-5 w-5 text-blue-600" />
            <h3 className="mt-3 flex items-center justify-between text-sm font-semibold text-slate-900">
              My Documents ({docs.length})
              <ArrowRight className="h-4 w-4 text-slate-400 group-hover:text-blue-600" />
            </h3>
            <p className="mt-1 text-xs text-slate-500">Upload PDF or DOCX contracts, inspect metadata &amp; versions.</p>
          </Link>
          <Link href="/chat" className="group rounded-xl border border-slate-200 bg-white p-5 shadow-xs hover:border-blue-300">
            <MessageSquare className="h-5 w-5 text-blue-600" />
            <h3 className="mt-3 flex items-center justify-between text-sm font-semibold text-slate-900">
              Ask AI Assistant
              <ArrowRight className="h-4 w-4 text-slate-400 group-hover:text-blue-600" />
            </h3>
            <p className="mt-1 text-xs text-slate-500">Ask plain-language questions with interactive source citations.</p>
          </Link>
          <Link href="/compliance" className="group rounded-xl border border-slate-200 bg-white p-5 shadow-xs hover:border-blue-300">
            <ShieldCheck className="h-5 w-5 text-blue-600" />
            <h3 className="mt-3 flex items-center justify-between text-sm font-semibold text-slate-900">
              Compliance &amp; Risk
              <ArrowRight className="h-4 w-4 text-slate-400 group-hover:text-blue-600" />
            </h3>
            <p className="mt-1 text-xs text-slate-500">Deterministic risk scoring &amp; jurisdiction-aware matrices.</p>
          </Link>
        </div>

        {/* Recent Documents & Top Risks */}
        <div className="grid gap-6 lg:grid-cols-2">
          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <h2 className="text-sm font-semibold text-slate-900">Recent Contracts</h2>
            {docs.length === 0 ? (
              <p className="mt-4 text-xs text-slate-500">No documents uploaded yet.</p>
            ) : (
              <ul className="mt-3 divide-y divide-slate-100">
                {docs.slice(0, 5).map((d) => (
                  <li key={d.id} className="flex items-center justify-between py-2.5 text-sm">
                    <div>
                      <p className="font-medium text-slate-800">{d.title}</p>
                      <p className="text-xs text-slate-500">{d.agreementType || d.documentType} · v{d.latestVersionNumber}</p>
                    </div>
                    <span className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${
                      d.status === "COMPLETED" ? "bg-emerald-50 text-emerald-700"
                        : d.status === "FAILED" ? "bg-red-50 text-red-700"
                        : "bg-amber-50 text-amber-700"
                    }`}>
                      {d.status}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs">
            <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
              <AlertTriangle className="h-4 w-4 text-amber-500" />
              High-Priority Risk Findings
            </h2>
            {risks.length === 0 ? (
              <p className="mt-4 text-xs text-slate-500">Run a Contract Analysis to view detected risks.</p>
            ) : (
              <ul className="mt-3 divide-y divide-slate-100">
                {risks.slice(0, 5).map((r) => (
                  <li key={r.id} className="py-2.5">
                    <div className="flex items-center justify-between">
                      <span className="text-sm font-medium text-slate-800">{r.riskTitle}</span>
                      <span className="rounded bg-amber-100 px-2 py-0.5 text-[11px] font-semibold text-amber-800">
                        {r.riskBand} ({r.riskScore}/25)
                      </span>
                    </div>
                    <p className="mt-0.5 text-xs text-slate-500">Clause {r.clauseId || "N/A"} · Page {r.pageNumber}</p>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      </div>
    </AppShell>
  );
}
