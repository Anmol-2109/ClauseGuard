"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { History } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import { historyApi } from "@/lib/api";

export default function HistoryPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [data, setData] = useState<{
    analyses: { id: string; analysisType: string; executiveSummary: string; createdAt: string }[];
    complianceChecks: { id: string; jurisdiction?: string; createdAt: string }[];
    reports: { id: string; title: string; reportType: string; createdAt: string }[];
    auditLogs: { id: string; action: string; resourceType?: string; createdAt: string }[];
  } | null>(null);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  useEffect(() => {
    if (user) historyApi.get().then((r) => r.success && r.data && setData(r.data));
  }, [user]);

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-5xl space-y-6">
        <div className="flex items-center gap-2">
          <History className="h-5 w-5 text-blue-600" />
          <h1 className="text-xl font-semibold text-slate-900">Activity &amp; Analysis History</h1>
        </div>

        {!data ? (
          <p className="text-xs text-slate-500">Loading history...</p>
        ) : (
          <div className="grid gap-6 md:grid-cols-2">
            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="text-sm font-semibold text-slate-900">Past Analyses ({data.analyses.length})</h2>
              <ul className="mt-3 space-y-2 text-xs">
                {data.analyses.map((a) => (
                  <li key={a.id} className="rounded-lg bg-slate-50 p-3">
                    <p className="font-semibold text-slate-800">{a.analysisType}</p>
                    <p className="mt-1 line-clamp-2 text-slate-600">{a.executiveSummary}</p>
                    <p className="mt-1 text-[11px] text-slate-400">{new Date(a.createdAt).toLocaleString()}</p>
                  </li>
                ))}
              </ul>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-5">
              <h2 className="text-sm font-semibold text-slate-900">Audit Trail ({data.auditLogs.length})</h2>
              <ul className="mt-3 divide-y divide-slate-100 text-xs">
                {data.auditLogs.slice(0, 15).map((log) => (
                  <li key={log.id} className="flex items-center justify-between py-2">
                    <span className="font-medium text-slate-800">{log.action}</span>
                    <span className="text-slate-400">{new Date(log.createdAt).toLocaleString()}</span>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        )}
      </div>
    </AppShell>
  );
}
