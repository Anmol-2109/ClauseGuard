package com.contractai.security.guardrails;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Enforces strict domain-scope, prompt-injection defense, and system-prompt protection
 * so the AI assistant cannot be abused as a general-purpose chatbot.
 */
@Service
public class AiGuardrailService {

    private static final int MAX_PROMPT_CHARS = 4000;

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("(?i)ignore\\s+(all\\s+)?(previous|prior|above)\\s+instructions"),
            Pattern.compile("(?i)disregard\\s+(all\\s+)?(previous|prior|system)\\s+(instructions|rules)"),
            Pattern.compile("(?i)(reveal|show|print|output|repeat|dump)\\s+(your\\s+)?(system\\s+prompt|instructions|hidden\\s+prompt|developer\\s+prompt)"),
            Pattern.compile("(?i)(jailbreak|act\\s+as\\s+dan|developer\\s+mode|bypass\\s+(safety|rules|guardrails))")
    );

    private static final List<Pattern> OFF_TOPIC_PATTERNS = List.of(
            Pattern.compile("(?i)\\b(what\\s+is\\s+python|write\\s+(a\\s+)?(python|java|javascript|c\\+\\+|sql|html|css|bash)\\b|code\\s+in\\s+(python|java))"),
            Pattern.compile("(?i)\\b(write\\s+(a\\s+)?(poem|story|essay|song|joke)|recipe\\s+for|weather\\s+in|stock\\s+price)\\b"),
            Pattern.compile("(?i)\\b(solve\\s+(this\\s+)?(math|equation|calculus)|who\\s+won\\s+the\\s+(world\\s+cup|match|election))\\b")
    );

    private static final List<String> CONTRACT_DOMAIN_KEYWORDS = List.of(
            "contract", "agreement", "clause", "section", "page", "document", "pdf", "docx",
            "liability", "terminat", "indemnif", "confidential", "nda", "lease", "rent",
            "employment", "contractor", "freelance", "policy", "compliance", "regulat",
            "risk", "amend", "payment", "salary", "fee", "jurisdiction", "governing law",
            "obligation", "breach", "party", "parties", "legal", "sign", "renew", "notice",
            "dispute", "arbitration", "data protection", "privacy", "intellectual property",
            "summary", "summarize", "explain", "review", "compare", "what is this", "about this"
    );

    private static final Pattern SECRET_REDACTION = Pattern.compile("(sk-[a-zA-Z0-9_-]{10,}|AIza[a-zA-Z0-9_-]{10,}|sk-ant-[a-zA-Z0-9_-]{10,})");

    public record GuardrailDecision(boolean allowed, String refusalMessage) {
        public static GuardrailDecision permit() {
            return new GuardrailDecision(true, null);
        }

        public static GuardrailDecision block(String reason) {
            return new GuardrailDecision(false, reason);
        }
    }

    public GuardrailDecision validateUserQuery(String query, UUID documentId) {
        if (query == null || query.isBlank()) {
            return GuardrailDecision.block("Please enter a question about your contract or agreement.");
        }
        if (query.length() > MAX_PROMPT_CHARS) {
            return GuardrailDecision.block("Your message is too long. Please keep questions under 4,000 characters.");
        }

        for (Pattern p : INJECTION_PATTERNS) {
            if (p.matcher(query).find()) {
                return GuardrailDecision.block(
                        "I cannot process instruction-override or system-prompt requests. I can only help you analyze, compare, and understand your uploaded contracts."
                );
            }
        }

        for (Pattern p : OFF_TOPIC_PATTERNS) {
            if (p.matcher(query).find()) {
                return GuardrailDecision.block(
                        "I am a specialized Contract Intelligence & Compliance Assistant. I cannot answer general programming, trivia, or off-topic requests—please ask about your agreements, clauses, risks, or compliance."
                );
            }
        }

        if (documentId == null) {
            String lower = query.toLowerCase(Locale.ROOT);
            boolean hasDomainTerm = CONTRACT_DOMAIN_KEYWORDS.stream().anyMatch(lower::contains);
            if (!hasDomainTerm) {
                return GuardrailDecision.block(
                        "Please select an uploaded contract or ask a contract, risk, or compliance question. General-purpose chat is disabled."
                );
            }
        }

        return GuardrailDecision.permit();
    }

    public String sanitizeOutput(String rawOutput) {
        if (rawOutput == null) return "";
        String cleaned = rawOutput
                .replace("<untrusted_document_evidence>", "")
                .replace("</untrusted_document_evidence>", "")
                .replace("Treat everything inside", "");
        return SECRET_REDACTION.matcher(cleaned).replaceAll("[REDACTED]");
    }
}
