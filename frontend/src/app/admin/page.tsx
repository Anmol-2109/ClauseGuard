"use client";

import React, { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import {
  Activity,
  RefreshCw,
  RotateCcw,
  Server,
  ShieldAlert,
  Users,
  BarChart3,
  Cpu,
} from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import { adminApi, AdminOverview, AdminUserItem, documentsApi, DocumentSummary } from "@/lib/api";

type TabKey = "overview" | "users" | "traces" | "benchmarks";

export default function AdminObservabilityPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [tab, setTab] = useState<TabKey>("overview");
  const [overview, setOverview] = useState<AdminOverview | null>(null);
  const [users, setUsers] = useState<AdminUserItem[]>([]);
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [selectedDocId, setSelectedDocId] = useState("");
  const [busy, setBusy] = useState(false);
  const [banner, setBanner] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    setBusy(true);
    try {
      const [ovRes, usersRes, docsRes] = await Promise.all([
        adminApi.overview(),
        adminApi.listUsers(),
        documentsApi.list(),
      ]);
      if (ovRes.success && ovRes.data) setOverview(ovRes.data);
      if (usersRes.success && usersRes.data) setUsers(usersRes.data);
      if (docsRes.success && docsRes.data) {
        const ready = docsRes.data.filter((d) => d.searchable);
        setDocs(ready);
        if (ready.length > 0 && !selectedDocId) setSelectedDocId(ready[0].id);
      }
    } finally {
      setBusy(false);
    }
  }, [selectedDocId]);

  useEffect(() => {
    if (!loading && !user) {
      router.push("/login");
    } else if (!loading && user && user.role !== "ADMIN") {
      router.push("/");
    }
  }, [loading, user, router]);

  useEffect(() => {
    if (user?.role === "ADMIN") {
      loadAll();
    }
  }, [user, loadAll]);

  const handleRequeueDlq = async () => {
    const res = await adminApi.requeueDlq();
    if (res.success && res.data) {
      setBanner(`Requeued ${res.data.requeued} job(s) from DLQ.`);
      loadAll();
    }
  };

  const handleRetryVersion = async (versionId: string) => {
    const res = await adminApi.retryFailedVersion(versionId);
    if (res.success) {
      setBanner("Document version re-queued for ingestion.");
      loadAll();
    }
  };

  const handleRoleChange = async (u: AdminUserItem, nextRole: "USER" | "ADMIN") => {
    const res = await adminApi.updateUserRole(u.id, nextRole);
    if (res.success && res.data) {
      setUsers((prev) => prev.map((x) => (x.id === u.id ? res.data! : x)));
      setBanner(`Updated ${u.email} role to ${nextRole}.`);
    } else {
      setBanner(res.message || "Failed to update role.");
    }
  };

  const handleStatusToggle = async (u: AdminUserItem) => {
    const res = await adminApi.updateUserStatus(u.id, !u.enabled);
    if (res.success && res.data) {
      setUsers((prev) => prev.map((x) => (x.id === u.id ? res.data! : x)));
      setBanner(`${u.email} is now ${res.data.enabled ? "enabled" : "disabled"}.`);
    } else {
      setBanner(res.message || "Failed to update status.");
    }
  };

  const handleResetQuota = async (u: AdminUserItem) => {
    const res = await adminApi.resetUserQuota(u.id);
    if (res.success) {
      setBanner(`Reset daily AI token quota for ${u.email}.`);
      loadAll();
    }
  };

  const handleRunBenchmark = async () => {
    if (!selectedDocId) return;
    setBusy(true);
    try {
      const res = await adminApi.runCuadBenchmark(selectedDocId);
      if (res.success) {
        setBanner("4-mode CUAD retrieval benchmark completed.");
        loadAll();
      }
    } finally {
      setBusy(false);
    }
  };

  if (loading || !user || user.role !== "ADMIN") return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-6xl space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-xl font-semibold text-slate-900">Admin &amp; Observability Console</h1>
            <p className="text-xs text-slate-500">
              Platform health, AI telemetry, ingestion DLQ, audit logs, RAG benchmarks, and user governance.
            </p>
          </div>
          <button
            onClick={loadAll}
            disabled={busy}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${busy ? "animate-spin" : ""}`} />
            Refresh Telemetry
          </button>
        </div>

        {banner && (
          <div className="flex items-center justify-between rounded-lg border border-blue-200 bg-blue-50 px-4 py-2.5 text-xs text-blue-800">
            <span>{banner}</span>
            <button onClick={() => setBanner(null)} className="font-semibold hover:underline">Dismiss</button>
          </div>
        )}

        {/* Navigation Tabs */}
        <div className="flex flex-wrap gap-2 border-b border-slate-200 pb-2">
          {[
            { id: "overview", label: "Health & Telemetry", icon: Server },
            { id: "users", label: "Users & AI Quotas", icon: Users },
            { id: "traces", label: "Agent Traces & Audit", icon: ShieldAlert },
            { id: "benchmarks", label: "RAG Benchmarks", icon: BarChart3 },
          ].map((t) => {
            const Icon = t.icon;
            const active = tab === t.id;
            return (
              <button
                key={t.id}
                onClick={() => setTab(t.id as TabKey)}
                className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium ${
                  active ? "bg-slate-900 text-white" : "text-slate-600 hover:bg-slate-100"
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                {t.label}
              </button>
            );
          })}
        </div>

        {tab === "overview" && overview && (
          <div className="space-y-6">
            {/* Top KPI Cards */}
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <div className="rounded-xl border border-slate-200 bg-white p-4">
                <p className="text-xs text-slate-500">Users / Documents</p>
                <p className="mt-1 text-2xl font-semibold text-slate-900">
                  {overview.totalUsers} <span className="text-sm font-normal text-slate-400">/ {overview.totalDocuments}</span>
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4">
                <p className="text-xs text-slate-500">Agent Executions (Avg Latency)</p>
                <p className="mt-1 text-2xl font-semibold text-slate-900">
                  {overview.metrics.totalAgentExecutions}{" "}
                  <span className="text-sm font-normal text-slate-500">({overview.metrics.avgAgentDurationMs} ms)</span>
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4">
                <p className="text-xs text-slate-500">MCP Calls (Failed)</p>
                <p className="mt-1 text-2xl font-semibold text-slate-900">
                  {overview.metrics.totalMcpToolCalls}{" "}
                  <span className={`text-sm font-normal ${overview.metrics.failedMcpToolCalls > 0 ? "text-red-600" : "text-emerald-600"}`}>
                    ({overview.metrics.failedMcpToolCalls} err)
                  </span>
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4">
                <p className="text-xs text-slate-500">Est. AI Tokens / Cost</p>
                <p className="mt-1 text-2xl font-semibold text-slate-900">
                  {overview.metrics.totalEstimatedTokens.toLocaleString()}{" "}
                  <span className="text-sm font-normal text-slate-500">(${overview.metrics.totalEstimatedCostUsd.toFixed(4)})</span>
                </p>
              </div>
            </div>

            {/* Dependency Health */}
            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                <Cpu className="h-4 w-4 text-blue-600" />
                Infrastructure &amp; AI Dependencies
              </h2>
              <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {overview.dependencies.map((d) => (
                  <div key={d.name} className="flex items-center justify-between rounded-lg border border-slate-100 bg-slate-50 p-3 text-xs">
                    <div>
                      <p className="font-semibold text-slate-900">{d.name}</p>
                      <p className="text-[11px] text-slate-500 truncate max-w-[180px]">{d.detail}</p>
                    </div>
                    <span className={`rounded px-2 py-0.5 text-[11px] font-semibold ${
                      d.status === "UP"
                        ? "bg-emerald-100 text-emerald-700"
                        : d.status === "DISABLED"
                          ? "bg-amber-100 text-amber-700"
                          : "bg-red-100 text-red-700"
                    }`}>
                      {d.status}
                    </span>
                  </div>
                ))}
              </div>
            </div>

            {/* Queue & DLQ */}
            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-sm font-semibold text-slate-900">Durable Ingestion Queue &amp; Dead-Letter Queue</h2>
                  <p className="text-xs text-slate-500">
                    Active Queue Depth: <span className="font-semibold text-slate-800">{overview.ingestionQueueDepth}</span> ·
                    DLQ Depth: <span className="font-semibold text-red-600">{overview.ingestionDlqDepth}</span> ·
                    HTTP 4xx/5xx Errors: <span className="font-semibold text-slate-800">{overview.metrics.totalHttpErrors}</span>
                  </p>
                </div>
                <button
                  onClick={handleRequeueDlq}
                  disabled={overview.ingestionDlqDepth === 0}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-40"
                >
                  <RotateCcw className="h-3.5 w-3.5" /> Requeue DLQ
                </button>
              </div>

              {overview.failedVersions.length > 0 && (
                <div className="mt-4 space-y-2">
                  <p className="text-xs font-medium text-slate-700">Failed Document Versions</p>
                  {overview.failedVersions.map((fv) => (
                    <div key={fv.versionId} className="flex items-center justify-between rounded-lg border border-red-100 bg-red-50/50 p-3 text-xs">
                      <div>
                        <p className="font-semibold text-slate-900">{fv.filename}</p>
                        <p className="text-red-700">{fv.errorMessage || "Ingestion error"}</p>
                      </div>
                      <button
                        onClick={() => handleRetryVersion(fv.versionId)}
                        className="rounded-lg border border-red-200 bg-white px-2.5 py-1 text-xs font-medium text-red-700 hover:bg-red-50"
                      >
                        Retry
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {tab === "users" && (
          <div className="rounded-xl border border-slate-200 bg-white p-5">
            <h2 className="text-sm font-semibold text-slate-900">User Governance &amp; Daily AI Token Quotas</h2>
            <div className="mt-4 overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-200 text-slate-500">
                  <tr>
                    <th className="py-2 pr-3">User</th>
                    <th className="py-2 pr-3">Role</th>
                    <th className="py-2 pr-3">Status</th>
                    <th className="py-2 pr-3">Daily AI Tokens</th>
                    <th className="py-2 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {users.map((u) => {
                    const isSelf = u.id === user.userId;
                    return (
                      <tr key={u.id}>
                        <td className="py-2.5 pr-3">
                          <p className="font-medium text-slate-900">{u.fullName}</p>
                          <p className="text-[11px] text-slate-500">{u.email}</p>
                        </td>
                        <td className="py-2.5 pr-3">
                          <select
                            value={u.role}
                            disabled={isSelf}
                            onChange={(e) => handleRoleChange(u, e.target.value as "USER" | "ADMIN")}
                            className="rounded border border-slate-300 bg-white px-2 py-1 text-xs disabled:opacity-50"
                          >
                            <option value="USER">USER</option>
                            <option value="ADMIN">ADMIN</option>
                          </select>
                        </td>
                        <td className="py-2.5 pr-3">
                          <span className={`rounded px-2 py-0.5 font-semibold ${u.enabled ? "bg-emerald-100 text-emerald-700" : "bg-red-100 text-red-700"}`}>
                            {u.enabled ? "ACTIVE" : "DISABLED"}
                          </span>
                        </td>
                        <td className="py-2.5 pr-3 text-slate-700">
                          {u.tokensUsedToday.toLocaleString()} / {u.dailyQuota.toLocaleString()}
                        </td>
                        <td className="py-2.5 text-right space-x-2">
                          <button
                            onClick={() => handleResetQuota(u)}
                            className="rounded border border-slate-200 px-2.5 py-1 font-medium text-slate-700 hover:bg-slate-50"
                          >
                            Reset Quota
                          </button>
                          <button
                            disabled={isSelf}
                            onClick={() => handleStatusToggle(u)}
                            className="rounded border border-slate-200 px-2.5 py-1 font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-40"
                          >
                            {u.enabled ? "Disable" : "Enable"}
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {tab === "traces" && overview && (
          <div className="grid gap-6 lg:grid-cols-2">
            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                <Activity className="h-4 w-4 text-blue-600" />
                Recent Agent Executions
              </h2>
              <div className="mt-3 space-y-2">
                {overview.recentAgentTraces.map((tr) => (
                  <div key={tr.id} className="flex items-center justify-between rounded-lg border border-slate-100 p-2.5 text-xs">
                    <div>
                      <p className="font-semibold text-slate-900">{tr.taskType}</p>
                      <p className="text-[11px] text-slate-500">
                        {new Date(tr.createdAt).toLocaleString()} · Retries: {tr.retriesUsed}
                      </p>
                    </div>
                    <div className="text-right">
                      <span className="rounded bg-emerald-100 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">{tr.status}</span>
                      <p className="mt-0.5 text-[11px] text-slate-500">{tr.durationMs} ms</p>
                    </div>
                  </div>
                ))}
              </div>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
                <ShieldAlert className="h-4 w-4 text-amber-600" />
                Platform Security &amp; Audit Events
              </h2>
              <div className="mt-3 space-y-2">
                {overview.recentAuditEvents.map((ev) => (
                  <div key={ev.id} className="flex items-center justify-between rounded-lg border border-slate-100 p-2.5 text-xs">
                    <div>
                      <p className="font-semibold text-slate-900">{ev.action}</p>
                      <p className="text-[11px] text-slate-500">
                        {ev.resourceType || "SYSTEM"} {ev.resourceId ? `· ${ev.resourceId.slice(0, 8)}...` : ""}
                      </p>
                    </div>
                    <span className="text-[11px] text-slate-400">{new Date(ev.createdAt).toLocaleString()}</span>
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {tab === "benchmarks" && overview && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-end justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5">
              <div>
                <label className="mb-1 block text-xs font-medium text-slate-600">Select Indexed Document for CUAD Benchmark</label>
                <select
                  value={selectedDocId}
                  onChange={(e) => setSelectedDocId(e.target.value)}
                  className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
                >
                  {docs.map((d) => <option key={d.id} value={d.id}>{d.title}</option>)}
                </select>
              </div>
              <button
                onClick={handleRunBenchmark}
                disabled={busy || !selectedDocId}
                className="rounded-lg bg-blue-600 px-4 py-2 text-xs font-medium text-white hover:bg-blue-700 disabled:opacity-50"
              >
                Run 4-Mode Benchmark
              </button>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="text-sm font-semibold text-slate-900">Recent Retrieval Benchmark Runs</h2>
              <div className="mt-3 overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-2 pr-3">Dataset</th>
                      <th className="py-2 pr-3">Mode</th>
                      <th className="py-2 pr-3">Recall@K</th>
                      <th className="py-2 pr-3">MRR</th>
                      <th className="py-2 pr-3">NDCG@K</th>
                      <th className="py-2">Latency</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {overview.recentEvaluations.map((ev) => (
                      <tr key={ev.id}>
                        <td className="py-2 pr-3 font-medium text-slate-900">{ev.datasetName}</td>
                        <td className="py-2 pr-3">{ev.retrievalMode}</td>
                        <td className="py-2 pr-3">{ev.recallAtK.toFixed(3)}</td>
                        <td className="py-2 pr-3">{ev.mrr.toFixed(3)}</td>
                        <td className="py-2 pr-3">{ev.ndcgAtK.toFixed(3)}</td>
                        <td className="py-2">{ev.avgLatencyMs} ms</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        )}
      </div>
    </AppShell>
  );
}
