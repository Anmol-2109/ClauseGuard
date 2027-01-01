const API_BASE = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";

export interface ApiResponse<T> {
  success: boolean;
  data: T | null;
  message?: string;
  error?: { code: string; detail: string };
  timestamp: string;
}

export interface UserProfile {
  userId: string;
  email: string;
  fullName: string;
  role: string;
  defaultJurisdiction?: string;
  preferredLanguage: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  user: UserProfile;
}

export interface AiStatusResponse {
  llmProvider: string;
  llmModel: string;
  llmConfigured: boolean;
  embeddingProvider: string;
  embeddingModel: string;
  embeddingDimensions: number;
  embeddingConfigured: boolean;
}

export interface DocumentSummary {
  id: string;
  title: string;
  documentType: "CONTRACT" | "POLICY" | "REGULATORY" | "TEMPLATE";
  searchable: boolean;
  currentVersionId: string;
  latestVersionNumber: number;
  status: string;
  pageCount: number;
  agreementType?: string;
  createdAt: string;
  updatedAt: string;
}

export interface DocumentDetail {
  id: string;
  title: string;
  documentType: string;
  searchable: boolean;
  currentVersion?: {
    id: string;
    versionNumber: number;
    originalFilename: string;
    fileSizeBytes: number;
    status: string;
    errorMessage?: string;
    pageCount: number;
  };
  metadata?: {
    agreementType?: string;
    parties: string[];
    effectiveDate?: string;
    expirationDate?: string;
    governingJurisdiction?: string;
    clauseCategories: string[];
  };
  pages: { pageNumber: number; heading?: string; content: string }[];
}

export interface McpCitation {
  documentId: string;
  documentTitle: string;
  documentVersionId?: string;
  pageNumber: number;
  clauseId?: string;
  snippet: string;
}

export interface ChatResponse {
  conversationId: string;
  messageId: string;
  executionId: string;
  answer: string;
  citations: McpCitation[];
  suggestedFollowUps: string[];
}

export interface ConversationSummary {
  id: string;
  documentId?: string;
  title: string;
  updatedAt: string;
}

export interface ConversationDetail {
  id: string;
  documentId?: string;
  title: string;
  messages: {
    id: string;
    role: "USER" | "ASSISTANT";
    content: string;
    citations: McpCitation[];
    executionId?: string;
    createdAt: string;
  }[];
}

export interface RiskFinding {
  id: string;
  analysisId: string;
  riskTitle: string;
  riskCategory: string;
  severity: number;
  likelihood: number;
  riskScore: number;
  riskBand: "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
  clauseId?: string;
  pageNumber?: number;
  citationSnippet?: string;
  explanation?: string;
  suggestedAction?: string;
}

export interface AnalysisDetail {
  analysis: {
    id: string;
    documentId: string;
    executionId?: string;
    analysisType: string;
    executiveSummary: string;
    createdAt: string;
  };
  riskFindings: RiskFinding[];
}

export interface ComparisonResponse {
  baseDocumentId: string;
  baseTitle: string;
  targetDocumentId: string;
  targetTitle: string;
  addedCount: number;
  removedCount: number;
  modifiedCount: number;
  unchangedCount: number;
  diffs: {
    clauseKey: string;
    category?: string;
    diffType: "ADDED" | "REMOVED" | "MODIFIED" | "UNCHANGED";
    baseContent?: string;
    targetContent?: string;
    significanceExplanation: string;
  }[];
}

export interface ComplianceCheck {
  id: string;
  documentId: string;
  jurisdiction?: string;
  executionId?: string;
  matrixJson: string;
  createdAt: string;
}

export interface SuggestedAmendment {
  id: string;
  documentId: string;
  originalClause: string;
  concern: string;
  suggestedWording: string;
  obligationChange?: string;
  assumptions?: string;
  approvalStatus: "PENDING" | "APPROVED" | "REJECTED";
  createdAt: string;
}

export interface GeneratedReport {
  id: string;
  documentId?: string;
  reportType: string;
  title: string;
  contentMarkdown: string;
  createdAt: string;
}

const ACCESS_TOKEN_KEY = "ci_access_token";

export function getStoredAccessToken(): string | null {
  if (typeof window === "undefined") return null;
  return localStorage.getItem(ACCESS_TOKEN_KEY);
}

export function storeTokens(access: string, _refresh?: string) {
  localStorage.setItem(ACCESS_TOKEN_KEY, access);
  // Refresh token is stored in an HttpOnly, SameSite=Strict cookie by the backend.
}

export function clearTokens() {
  localStorage.removeItem(ACCESS_TOKEN_KEY);
}

export async function apiRequest<T>(
  path: string,
  options: RequestInit = {}
): Promise<ApiResponse<T>> {
  const token = getStoredAccessToken();
  const isFormData = typeof FormData !== "undefined" && options.body instanceof FormData;
  const headers: Record<string, string> = {
    ...(isFormData ? {} : { "Content-Type": "application/json" }),
    ...(options.headers as Record<string, string>),
  };

  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }

  const res = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers,
    credentials: "include",
  });

  if (res.status === 401 && typeof window !== "undefined" && !path.startsWith("/auth/")) {
    const refreshed = await fetch(`${API_BASE}/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      credentials: "include",
    });
    if (refreshed.ok) {
      const refJson: ApiResponse<AuthResponse> = await refreshed.json();
      if (refJson.success && refJson.data) {
        storeTokens(refJson.data.accessToken);
        headers["Authorization"] = `Bearer ${refJson.data.accessToken}`;
        const retry = await fetch(`${API_BASE}${path}`, { ...options, headers, credentials: "include" });
        return retry.json();
      }
    }
    clearTokens();
  }

  return res.json();
}

export const authApi = {
  register: (payload: { email: string; password: string; fullName: string; defaultJurisdiction?: string }) =>
    apiRequest<AuthResponse>("/auth/register", { method: "POST", body: JSON.stringify(payload) }),
  login: (payload: { email: string; password: string }) =>
    apiRequest<AuthResponse>("/auth/login", { method: "POST", body: JSON.stringify(payload) }),
  me: () => apiRequest<UserProfile>("/auth/me"),
  verifyEmail: (payload: { email: string; code: string }) =>
    apiRequest<void>("/auth/verify-email", { method: "POST", body: JSON.stringify(payload) }),
  resendVerification: (payload: { email: string }) =>
    apiRequest<void>("/auth/resend-verification", { method: "POST", body: JSON.stringify(payload) }),
  forgotPassword: (payload: { email: string }) =>
    apiRequest<void>("/auth/forgot-password", { method: "POST", body: JSON.stringify(payload) }),
  resetPassword: (payload: { email: string; code: string; newPassword: string }) =>
    apiRequest<void>("/auth/reset-password", { method: "POST", body: JSON.stringify(payload) }),
};

export const systemApi = {
  aiStatus: () => apiRequest<AiStatusResponse>("/system/ai-status"),
  mcpTools: () => apiRequest<{ name: string; serverGroup: string; description: string }[]>("/mcp/tools"),
};

export const documentsApi = {
  list: (search?: string, documentType?: string) => {
    const params = new URLSearchParams();
    if (search) params.set("search", search);
    if (documentType) params.set("documentType", documentType);
    const qs = params.toString();
    return apiRequest<DocumentSummary[]>(`/documents${qs ? `?${qs}` : ""}`);
  },
  get: (id: string) => apiRequest<DocumentDetail>(`/documents/${id}`),
  status: (id: string) => apiRequest<{ status: string; searchable: boolean; errorMessage?: string }>(`/documents/${id}/status`),
  upload: (file: File, title?: string, documentType = "CONTRACT", jurisdiction?: string) => {
    const fd = new FormData();
    fd.append("file", file);
    if (title) fd.append("title", title);
    fd.append("documentType", documentType);
    if (jurisdiction) fd.append("jurisdiction", jurisdiction);
    return apiRequest<DocumentSummary>("/documents", { method: "POST", body: fd });
  },
  uploadVersion: (documentId: string, file: File) => {
    const fd = new FormData();
    fd.append("file", file);
    return apiRequest<unknown>(`/documents/${documentId}/versions`, { method: "POST", body: fd });
  },
  retry: (id: string) => apiRequest<unknown>(`/documents/${id}/retry`, { method: "POST" }),
  delete: (id: string) => apiRequest<void>(`/documents/${id}`, { method: "DELETE" }),
  viewUrl: (id: string) => `${API_BASE}/documents/${id}/view`,
};

export const assistantApi = {
  chat: (payload: { conversationId?: string; documentId?: string; message: string; jurisdiction?: string }) =>
    apiRequest<ChatResponse>("/assistant/chat", { method: "POST", body: JSON.stringify(payload) }),
  listConversations: () => apiRequest<ConversationSummary[]>("/conversations"),
  getConversation: (id: string) => apiRequest<ConversationDetail>(`/conversations/${id}`),
  async streamChat(
    payload: { conversationId?: string; documentId?: string; message: string; jurisdiction?: string },
    onEvent: (eventName: string, data: unknown) => void
  ) {
    const token = getStoredAccessToken();
    const res = await fetch(`${API_BASE}/assistant/chat/stream`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: JSON.stringify(payload),
    });
    if (!res.ok || !res.body) {
      throw new Error("Streaming failed with status " + res.status);
    }
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const blocks = buffer.split("\n\n");
      buffer = blocks.pop() || "";
      for (const block of blocks) {
        let eventName = "message";
        let dataLine = "";
        for (const line of block.split("\n")) {
          if (line.startsWith("event:")) eventName = line.slice(6).trim();
          if (line.startsWith("data:")) dataLine += line.slice(5).trim();
        }
        if (dataLine) {
          try {
            onEvent(eventName, JSON.parse(dataLine));
          } catch {
            onEvent(eventName, dataLine);
          }
        }
      }
    }
  },
};

export const analysisApi = {
  analyze: (documentId: string, jurisdiction?: string) => {
    const qs = jurisdiction ? `?jurisdiction=${encodeURIComponent(jurisdiction)}` : "";
    return apiRequest<AnalysisDetail>(`/analysis/contract/${documentId}${qs}`, { method: "POST" });
  },
  list: () => apiRequest<AnalysisDetail["analysis"][]>("/analysis"),
  get: (id: string) => apiRequest<AnalysisDetail>(`/analysis/${id}`),
  allRisks: () => apiRequest<RiskFinding[]>("/risks"),
};

export const compareApi = {
  compare: (baseDocumentId: string, targetDocumentId: string) =>
    apiRequest<ComparisonResponse>("/contracts/compare", {
      method: "POST",
      body: JSON.stringify({ baseDocumentId, targetDocumentId }),
    }),
};

export const complianceApi = {
  check: (documentId: string, jurisdiction: string, requirements: string[]) =>
    apiRequest<ComplianceCheck>("/compliance/check", {
      method: "POST",
      body: JSON.stringify({ documentId, jurisdiction, requirements }),
    }),
  list: () => apiRequest<ComplianceCheck[]>("/compliance"),
};

export const amendmentsApi = {
  suggest: (documentId: string, concern: string, originalClause?: string) =>
    apiRequest<SuggestedAmendment>("/amendments/suggest", {
      method: "POST",
      body: JSON.stringify({ documentId, concern, originalClause }),
    }),
  list: (documentId?: string) =>
    apiRequest<SuggestedAmendment[]>(`/amendments${documentId ? `?documentId=${documentId}` : ""}`),
  review: (id: string, suggestedWording: string, approvalStatus: "APPROVED" | "REJECTED") =>
    apiRequest<SuggestedAmendment>(`/amendments/${id}`, {
      method: "PATCH",
      body: JSON.stringify({ suggestedWording, approvalStatus }),
    }),
};

export const reportsApi = {
  generate: (documentId: string, reportType = "FULL") =>
    apiRequest<GeneratedReport>("/reports", { method: "POST", body: JSON.stringify({ documentId, reportType }) }),
  list: () => apiRequest<GeneratedReport[]>("/reports"),
  downloadUrl: (id: string, format: "md" | "pdf" = "md") => `${API_BASE}/reports/${id}/download?format=${format}`,
};

export const historyApi = {
  get: () =>
    apiRequest<{
      analyses: AnalysisDetail["analysis"][];
      complianceChecks: ComplianceCheck[];
      reports: GeneratedReport[];
      auditLogs: { id: string; action: string; resourceType?: string; createdAt: string }[];
    }>("/history"),
};

export const agentsApi = {
  getExecution: (id: string) =>
    apiRequest<{
      execution: { id: string; taskType: string; status: string; durationMs: number; retriesUsed: number; planJson: string };
      tasks: { id: string; agentRole: string; status: string; evidenceSufficient: boolean; durationMs: number }[];
    }>(`/agents/executions/${id}`),
};

export interface AdminOverview {
  timestamp: string;
  totalUsers: number;
  totalDocuments: number;
  ingestionQueueDepth: number;
  ingestionDlqDepth: number;
  metrics: {
    totalAgentExecutions: number;
    avgAgentDurationMs: number;
    totalMcpToolCalls: number;
    failedMcpToolCalls: number;
    totalEstimatedTokens: number;
    totalEstimatedCostUsd: number;
    totalHttpErrors: number;
  };
  dependencies: { name: string; status: string; detail: string }[];
  failedVersions: { versionId: string; documentId: string; filename: string; errorMessage?: string; updatedAt: string }[];
  recentAgentTraces: { id: string; userId: string; taskType: string; status: string; durationMs: number; retriesUsed: number; createdAt: string }[];
  recentAuditEvents: { id: string; userId?: string; action: string; resourceType?: string; resourceId?: string; createdAt: string }[];
  recentEvaluations: { id: string; datasetName: string; retrievalMode: string; recallAtK: number; mrr: number; ndcgAtK: number; avgLatencyMs: number; createdAt: string }[];
}

export interface AdminUserItem {
  id: string;
  email: string;
  fullName: string;
  role: "USER" | "ADMIN";
  enabled: boolean;
  tokensUsedToday: number;
  dailyQuota: number;
  createdAt: string;
}

export const adminApi = {
  overview: () => apiRequest<AdminOverview>("/admin/observability/overview"),
  requeueDlq: () => apiRequest<{ requeued: number }>("/admin/observability/dlq/requeue", { method: "POST" }),
  retryFailedVersion: (versionId: string) =>
    apiRequest<void>(`/admin/observability/documents/${versionId}/retry`, { method: "POST" }),
  listUsers: () => apiRequest<AdminUserItem[]>("/admin/users"),
  updateUserRole: (userId: string, role: "USER" | "ADMIN") =>
    apiRequest<AdminUserItem>(`/admin/users/${userId}/role`, { method: "PATCH", body: JSON.stringify({ role }) }),
  updateUserStatus: (userId: string, enabled: boolean) =>
    apiRequest<AdminUserItem>(`/admin/users/${userId}/status`, { method: "PATCH", body: JSON.stringify({ enabled }) }),
  resetUserQuota: (userId: string) =>
    apiRequest<void>(`/admin/users/${userId}/quota/reset`, { method: "POST" }),
  runCuadBenchmark: (documentId: string) =>
    apiRequest<unknown>(`/rag/evaluate/cuad-sample?documentId=${encodeURIComponent(documentId)}`, { method: "POST" }),
};
