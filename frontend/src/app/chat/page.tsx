"use client";

import React, { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Send, Plus, BookOpen, Bot, Copy, Check, Activity, ExternalLink, X } from "lucide-react";
import { AppShell } from "@/components/app-shell";
import { useAuth } from "@/lib/auth-context";
import {
  agentsApi, assistantApi, ChatResponse, ConversationSummary,
  documentsApi, DocumentDetail, DocumentSummary, getStoredAccessToken, McpCitation
} from "@/lib/api";

interface ChatMessage {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  citations: McpCitation[];
  executionId?: string;
}

export default function ChatPage() {
  const router = useRouter();
  const { user, loading } = useAuth();
  const [docs, setDocs] = useState<DocumentSummary[]>([]);
  const [selectedDocId, setSelectedDocId] = useState<string>("");
  const [conversations, setConversations] = useState<ConversationSummary[]>([]);
  const [activeConvId, setActiveConvId] = useState<string | undefined>(undefined);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);
  const [streamEvents, setStreamEvents] = useState<string[]>([]);
  const [selectedCitation, setSelectedCitation] = useState<McpCitation | null>(null);
  const [traceDetail, setTraceDetail] = useState<{
    execution: { taskType: string; status: string; durationMs: number; retriesUsed: number };
    tasks: { id: string; agentRole: string; status: string; evidenceSufficient: boolean; durationMs: number }[];
  } | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [viewerDoc, setViewerDoc] = useState<{ title: string; pageNumber: number; text: string; snippet: string; docId: string } | null>(null);
  const [loadingViewer, setLoadingViewer] = useState(false);

  const openCitationViewer = async (c: McpCitation) => {
    setLoadingViewer(true);
    try {
      const res = await documentsApi.get(c.documentId);
      if (res.success && res.data) {
        const page = res.data.pages?.find((p) => p.pageNumber === c.pageNumber) || res.data.pages?.[0];
        setViewerDoc({
          title: res.data.title,
          pageNumber: c.pageNumber,
          text: page?.content || c.snippet,
          snippet: c.snippet,
          docId: c.documentId,
        });
      }
    } finally {
      setLoadingViewer(false);
    }
  };

  const openOriginalFile = async (docId: string) => {
    const token = getStoredAccessToken();
    const res = await fetch(documentsApi.viewUrl(docId), {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      credentials: "include",
    });
    if (!res.ok) return;
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    window.open(url, "_blank", "noopener,noreferrer");
  };

  const renderHighlightedText = (text: string, snippet: string) => {
    const needle = snippet.trim().slice(0, 60);
    if (!needle) return text;
    const idx = text.toLowerCase().indexOf(needle.toLowerCase());
    if (idx === -1) return text;
    return (
      <>
        {text.slice(0, idx)}
        <mark className="rounded bg-amber-200 px-0.5 text-slate-900">{text.slice(idx, idx + snippet.length)}</mark>
        {text.slice(idx + snippet.length)}
      </>
    );
  };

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
    assistantApi.listConversations().then((r) => r.success && r.data && setConversations(r.data));
  }, [user, selectedDocId]);

  const loadConversation = async (id: string) => {
    setActiveConvId(id);
    const res = await assistantApi.getConversation(id);
    if (res.success && res.data) {
      setMessages(res.data.messages);
      if (res.data.documentId) setSelectedDocId(res.data.documentId);
    }
  };

  const startNewChat = () => {
    setActiveConvId(undefined);
    setMessages([]);
    setSelectedCitation(null);
    setTraceDetail(null);
  };

  const sendMessage = async (textOverride?: string) => {
    const text = (textOverride ?? input).trim();
    if (!text || sending) return;
    if (text.length > 4000) {
      alert("Message must be 4,000 characters or fewer.");
      return;
    }
    setInput("");
    setSending(true);
    setStreamEvents([]);

    const tempUserId = "u-" + Date.now();
    setMessages((prev) => [...prev, { id: tempUserId, role: "USER", content: text, citations: [] }]);

    let receivedComplete = false;
    try {
      await assistantApi.streamChat(
        { conversationId: activeConvId, documentId: selectedDocId || undefined, message: text },
        (eventName, data) => {
          if (eventName === "MESSAGE_COMPLETE") {
            receivedComplete = true;
            const reply = data as ChatResponse;
            setActiveConvId(reply.conversationId);
            setMessages((prev) => [
              ...prev,
              {
                id: reply.messageId,
                role: "ASSISTANT",
                content: reply.answer,
                citations: reply.citations || [],
                executionId: reply.executionId,
              },
            ]);
            assistantApi.listConversations().then((r) => r.success && r.data && setConversations(r.data));
          } else {
            const ev = data as { message?: string };
            setStreamEvents((prev) => [...prev, `${eventName}: ${ev.message || ""}`]);
          }
        }
      );
    } catch {
      if (!receivedComplete) {
        const fallback = await assistantApi.chat({
          conversationId: activeConvId,
          documentId: selectedDocId || undefined,
          message: text,
        });
        if (fallback.success && fallback.data) {
          setActiveConvId(fallback.data.conversationId);
          setMessages((prev) => [
            ...prev,
            {
              id: fallback.data!.messageId,
              role: "ASSISTANT",
              content: fallback.data!.answer,
              citations: fallback.data!.citations || [],
              executionId: fallback.data!.executionId,
            },
          ]);
        }
      }
    } finally {
      setSending(false);
    }
  };

  const inspectTrace = async (execId: string) => {
    const res = await agentsApi.getExecution(execId);
    if (res.success && res.data) {
      setTraceDetail(res.data);
      setSelectedCitation(null);
    }
  };

  const copyText = (id: string, text: string) => {
    navigator.clipboard.writeText(text);
    setCopiedId(id);
    setTimeout(() => setCopiedId(null), 1500);
  };

  if (loading || !user) return null;

  return (
    <AppShell>
      <div className="mx-auto grid min-h-[36rem] lg:h-[calc(100vh-8rem)] max-w-7xl gap-4 lg:grid-cols-12">
        {/* Conversation History */}
        <div className="flex max-h-64 lg:max-h-none flex-col rounded-xl border border-slate-200 bg-white p-3 lg:col-span-3">
          <button
            onClick={startNewChat}
            className="mb-3 flex items-center justify-center gap-2 rounded-lg bg-blue-600 px-3 py-2 text-xs font-medium text-white hover:bg-blue-700"
          >
            <Plus className="h-4 w-4" /> New Conversation
          </button>
          <div className="mb-3">
            <label className="mb-1 block text-[11px] font-medium text-slate-500">Contract Context</label>
            <select
              value={selectedDocId}
              onChange={(e) => setSelectedDocId(e.target.value)}
              className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs text-slate-700"
            >
              <option value="">All My Documents</option>
              {docs.map((d) => (
                <option key={d.id} value={d.id}>{d.title}</option>
              ))}
            </select>
          </div>
          <div className="flex-1 space-y-1 overflow-y-auto">
            {conversations.map((c) => (
              <button
                key={c.id}
                onClick={() => loadConversation(c.id)}
                className={`w-full truncate rounded-lg px-2.5 py-2 text-left text-xs ${
                  activeConvId === c.id ? "bg-blue-50 font-medium text-blue-700" : "text-slate-600 hover:bg-slate-100"
                }`}
              >
                {c.title}
              </button>
            ))}
          </div>
        </div>

        {/* Chat Area */}
        <div className="flex flex-col rounded-xl border border-slate-200 bg-white lg:col-span-6">
          <div className="flex-1 space-y-4 overflow-y-auto p-4">
            {messages.length === 0 ? (
              <div className="flex h-full flex-col items-center justify-center text-center">
                <Bot className="h-9 w-9 text-blue-600" />
                <h2 className="mt-3 text-sm font-semibold text-slate-900">Ask AI About Your Contract</h2>
                <p className="mt-1 max-w-sm text-xs text-slate-500">
                  Every answer is grounded in retrieved clauses with clickable page citations.
                </p>
                <div className="mt-4 flex flex-wrap justify-center gap-2">
                  {[
                    "What are my main obligations?",
                    "Can the other party terminate without notice?",
                    "Is there a liability limitation?",
                  ].map((q) => (
                    <button
                      key={q}
                      onClick={() => sendMessage(q)}
                      className="rounded-full border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs text-slate-700 hover:bg-slate-100"
                    >
                      {q}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              messages.map((m) => (
                <div key={m.id} className={`flex ${m.role === "USER" ? "justify-end" : "justify-start"}`}>
                  <div className={`max-w-[85%] rounded-xl px-4 py-3 text-sm ${
                    m.role === "USER" ? "bg-blue-600 text-white" : "border border-slate-200 bg-slate-50 text-slate-800"
                  }`}>
                    <p className="whitespace-pre-wrap">{m.content}</p>
                    {m.role === "ASSISTANT" && (
                      <div className="mt-2.5 flex flex-wrap items-center gap-1.5 border-t border-slate-200 pt-2">
                        {m.citations.map((c, idx) => (
                          <button
                            key={idx}
                            onClick={() => { setSelectedCitation(c); setTraceDetail(null); }}
                            className="inline-flex items-center gap-1 rounded bg-white px-2 py-0.5 text-[11px] font-medium text-blue-700 ring-1 ring-blue-200 hover:bg-blue-50"
                          >
                            <BookOpen className="h-3 w-3" />
                            p.{c.pageNumber} {c.clauseId ? `(${c.clauseId})` : ""}
                          </button>
                        ))}
                        {m.executionId && (
                          <button
                            onClick={() => inspectTrace(m.executionId!)}
                            className="inline-flex items-center gap-1 rounded bg-white px-2 py-0.5 text-[11px] font-medium text-slate-600 ring-1 ring-slate-200 hover:bg-slate-100"
                          >
                            <Activity className="h-3 w-3" /> Agent Trace
                          </button>
                        )}
                        <button
                          onClick={() => copyText(m.id, m.content)}
                          className="ml-auto text-slate-400 hover:text-slate-700"
                          title="Copy answer"
                        >
                          {copiedId === m.id ? <Check className="h-3.5 w-3.5 text-emerald-600" /> : <Copy className="h-3.5 w-3.5" />}
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              ))
            )}
            {sending && (
              <div className="rounded-lg border border-blue-100 bg-blue-50 p-3 text-xs text-blue-800">
                <p className="font-medium">Multi-agent pipeline running...</p>
                {streamEvents.map((ev, i) => (
                  <p key={i} className="mt-0.5 text-[11px] text-blue-700">• {ev}</p>
                ))}
              </div>
            )}
          </div>

          <form
            onSubmit={(e) => { e.preventDefault(); sendMessage(); }}
            className="flex items-center gap-2 border-t border-slate-200 p-3"
          >
            <input
              type="text"
              value={input}
              onChange={(e) => setInput(e.target.value)}
              placeholder="Ask a question about this contract..."
              className="flex-1 rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-blue-500 focus:outline-none"
            />
            <button
              type="submit"
              disabled={sending || !input.trim()}
              className="inline-flex items-center gap-1.5 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50"
            >
              <Send className="h-4 w-4" /> Send
            </button>
          </form>
        </div>

        {/* Evidence & Agent Trace Panel */}
        <div className="rounded-xl border border-slate-200 bg-white p-4 lg:col-span-3 overflow-y-auto">
          {selectedCitation ? (
            <div className="space-y-3">
              <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Source Citation</h3>
              <div className="rounded-lg bg-slate-50 p-3 text-xs">
                <p className="font-semibold text-slate-900">{selectedCitation.documentTitle}</p>
                <p className="mt-0.5 text-slate-500">
                  Page {selectedCitation.pageNumber} {selectedCitation.clauseId ? `· ${selectedCitation.clauseId}` : ""}
                </p>
              </div>
              <p className="whitespace-pre-wrap rounded-lg border border-slate-200 p-3 text-xs leading-relaxed text-slate-700">
                {selectedCitation.snippet}
              </p>
              <div className="flex flex-col gap-2">
                <button
                  onClick={() => openCitationViewer(selectedCitation)}
                  disabled={loadingViewer}
                  className="inline-flex items-center justify-center gap-1.5 rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-blue-700 disabled:opacity-50"
                >
                  <BookOpen className="h-3.5 w-3.5" />
                  {loadingViewer ? "Loading page..." : "View in Document"}
                </button>
                <button
                  onClick={() => openOriginalFile(selectedCitation.documentId)}
                  className="inline-flex items-center justify-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
                >
                  <ExternalLink className="h-3.5 w-3.5" /> Open Original File
                </button>
              </div>
            </div>
          ) : traceDetail ? (
            <div className="space-y-3">
              <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Agent Execution Trace</h3>
              <div className="rounded-lg bg-slate-50 p-3 text-xs space-y-1">
                <p><span className="font-medium">Workflow:</span> {traceDetail.execution.taskType}</p>
                <p><span className="font-medium">Status:</span> {traceDetail.execution.status}</p>
                <p><span className="font-medium">Duration:</span> {traceDetail.execution.durationMs} ms</p>
              </div>
              <div className="space-y-2">
                {traceDetail.tasks.map((t) => (
                  <div key={t.id} className="rounded-lg border border-slate-200 p-2.5 text-xs">
                    <div className="flex items-center justify-between font-semibold text-slate-800">
                      <span>{t.agentRole} Agent</span>
                      <span className="text-emerald-700">{t.status}</span>
                    </div>
                    <p className="mt-1 text-[11px] text-slate-500">{t.durationMs} ms · Evidence sufficient: {String(t.evidenceSufficient)}</p>
                  </div>
                ))}
              </div>
            </div>
          ) : (
            <p className="text-xs text-slate-500">
              Click any citation pill or &ldquo;Agent Trace&rdquo; on an AI response to inspect supporting passages or execution steps.
            </p>
          )}
        </div>
      </div>

      {viewerDoc && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-3 sm:p-4 backdrop-blur-xs">
          <div className="animate-fade-in flex max-h-[85vh] w-full max-w-2xl flex-col rounded-xl bg-white shadow-xl">
            <div className="flex items-center justify-between border-b border-slate-200 px-5 py-3">
              <div>
                <h3 className="text-sm font-semibold text-slate-900">{viewerDoc.title}</h3>
                <p className="text-xs text-slate-500">Page {viewerDoc.pageNumber} — Highlighted Citation Context</p>
              </div>
              <div className="flex items-center gap-2">
                <button
                  onClick={() => openOriginalFile(viewerDoc.docId)}
                  className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
                >
                  <ExternalLink className="h-3.5 w-3.5" /> Open File
                </button>
                <button
                  onClick={() => setViewerDoc(null)}
                  className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
            </div>
            <div className="overflow-y-auto p-5 text-sm leading-relaxed whitespace-pre-wrap text-slate-800">
              {renderHighlightedText(viewerDoc.text, viewerDoc.snippet)}
            </div>
          </div>
        </div>
      )}
    </AppShell>
  );
}
