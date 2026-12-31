package com.contractai.document.storage;

import com.contractai.common.BadRequestException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class FileValidationService {

    private static final long MAX_SIZE_BYTES = 25L * 1024 * 1024;

    public ValidatedFile validate(MultipartFile file, byte[] bytes) {
        if (file == null || file.isEmpty() || bytes.length == 0) {
            throw new BadRequestException("Uploaded file is empty");
        }
        if (bytes.length > MAX_SIZE_BYTES) {
            throw new BadRequestException("File exceeds maximum allowed size of 25 MB");
        }

        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "document";
        String lower = filename.toLowerCase(Locale.ROOT);

        if (lower.endsWith(".pdf")) {
            if (!startsWith(bytes, new byte[]{0x25, 0x50, 0x44, 0x46})) { // %PDF
                throw new BadRequestException("File content does not match PDF format");
            }
            String asciiPreview = new String(bytes, 0, Math.min(bytes.length, 65536), java.nio.charset.StandardCharsets.ISO_8859_1);
            if (asciiPreview.contains("/JavaScript") || asciiPreview.contains("/Launch")) {
                throw new BadRequestException("PDF contains active script or launch actions and was rejected by security policy.");
            }
            return new ValidatedFile(filename, "application/pdf", sha256(bytes));
        }

        if (lower.endsWith(".docx")) {
            if (!startsWith(bytes, new byte[]{0x50, 0x4B, 0x03, 0x04})) { // PK.. (ZIP/OOXML)
                throw new BadRequestException("File content does not match DOCX format");
            }
            return new ValidatedFile(
                    filename,
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    sha256(bytes)
            );
        }

        throw new BadRequestException("Unsupported file type. Only PDF and DOCX files are allowed.");
    }

    private boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }

    public String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record ValidatedFile(String filename, String contentType, String checksumSha256) {}
}
