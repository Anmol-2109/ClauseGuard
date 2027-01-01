package com.contractai.auth;

import com.contractai.common.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.naming.Context;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.util.Hashtable;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates that an email address is syntactically valid, not from a known disposable domain,
 * and (when DNS MX verification is enabled) resolves to a real mail-receiving domain.
 */
@Service
public class EmailDomainValidator {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private static final Set<String> DISPOSABLE_DOMAINS = Set.of(
            "mailinator.com", "tempmail.com", "10minutemail.com", "guerrillamail.com",
            "throwawaymail.com", "yopmail.com", "trashmail.com"
    );

    @Value("${app.auth.check-email-mx:true}")
    private boolean checkMxRecords;

    public void validateRealEmail(String email) {
        if (email == null || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new BadRequestException("Please provide a valid email address.");
        }
        String domain = email.substring(email.indexOf('@') + 1).trim().toLowerCase();
        if (DISPOSABLE_DOMAINS.contains(domain)) {
            throw new BadRequestException("Disposable email addresses are not permitted.");
        }
        if (!checkMxRecords || domain.endsWith(".local") || domain.endsWith(".test")) {
            return;
        }
        if (!hasMxOrARecord(domain)) {
            throw new BadRequestException("Email domain '" + domain + "' cannot receive mail (no MX/A DNS record found).");
        }
    }

    private boolean hasMxOrARecord(String domain) {
        try {
            Hashtable<String, String> env = new Hashtable<>();
            env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
            env.put("com.sun.jndi.dns.timeout.initial", "2000");
            env.put("com.sun.jndi.dns.timeout.retries", "1");
            DirContext ctx = new InitialDirContext(env);
            Attributes attrs = ctx.getAttributes(domain, new String[]{"MX", "A"});
            Attribute mx = attrs.get("MX");
            Attribute a = attrs.get("A");
            return (mx != null && mx.size() > 0) || (a != null && a.size() > 0);
        } catch (Exception ex) {
            return false;
        }
    }
}
