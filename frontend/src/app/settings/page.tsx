"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Settings, Wrench } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import { AiStatusResponse, systemApi } from "@/lib/api";

export default function SettingsPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [aiStatus, setAiStatus] = useState<AiStatusResponse | null>(null);
  const [tools, setTools] = useState<{ name: string; serverGroup: string; description: string }[]>([]);

  useEffect(() => {
    if (!loading && !user) router.push("/login");
  }, [loading, user, router]);

  useEffect(() => {
    if (!user) return;
    systemApi.aiStatus().then((r) => r.success && r.data && setAiStatus(r.data));
    systemApi.mcpTools().then((r) => r.success && r.data && setTools(r.data));
  }, [user]);

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto max-w-4xl space-y-6">
        <div className="flex items-center gap-2">
          <Settings className="h-5 w-5 text-blue-600" />
          <h1 className="text-xl font-semibold text-slate-900">Account &amp; Platform Settings</h1>
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5 text-sm space-y-2">
          <h2 className="font-semibold text-slate-900">User Profile</h2>
          <p className="text-slate-600"><strong>Name:</strong> {user.fullName}</p>
          <p className="text-slate-600"><strong>Email:</strong> {user.email}</p>
          <p className="text-slate-600"><strong>Default Jurisdiction:</strong> {user.defaultJurisdiction || "Not set"}</p>
        </div>

        {aiStatus && (
          <div className="rounded-xl border border-slate-200 bg-white p-5 text-sm space-y-2">
            <h2 className="font-semibold text-slate-900">Active AI Provider (Configured via .env)</h2>
            <p className="text-slate-600"><strong>LLM:</strong> {aiStatus.llmProvider} ({aiStatus.llmModel})</p>
            <p className="text-slate-600"><strong>Embeddings:</strong> {aiStatus.embeddingProvider} ({aiStatus.embeddingModel}, {aiStatus.embeddingDimensions}d)</p>
          </div>
        )}

        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-slate-900">
            <Wrench className="h-4 w-4 text-blue-600" />
            Discovered MCP Tools ({tools.length})
          </h2>
          <div className="mt-3 grid gap-2 sm:grid-cols-2">
            {tools.map((t) => (
              <div key={t.name} className="rounded-lg border border-slate-100 bg-slate-50 p-2.5 text-xs">
                <span className="font-semibold text-slate-900">{t.name}</span>
                <span className="ml-2 rounded bg-white px-1.5 py-0.5 text-[10px] text-slate-500">{t.serverGroup}</span>
                <p className="mt-1 text-slate-600">{t.description}</p>
              </div>
            ))}
          </div>
        </div>
      </div>
    </AppShell>
  );
}
