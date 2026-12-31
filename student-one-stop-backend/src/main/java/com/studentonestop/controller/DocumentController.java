package com.studentonestop.controller;

import com.studentonestop.service.DocumentService;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Onboarding: marksheets and certificates are uploaded here and read straight away. */
@RestController
@RequestMapping("/api")
public class DocumentController {
    private final DocumentService documents;
    private final StudentAccess access;
    public DocumentController(DocumentService documents, StudentAccess access) { this.documents = documents; this.access = access; }

    @GetMapping("/onboarding") public Map<String,Object> onboarding(@AuthenticationPrincipal Jwt jwt) { return documents.onboarding(access.student(jwt)); }
    @PutMapping("/onboarding/published") public Map<String,Object> published(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) {
        if (!(b.get("published") instanceof Boolean published)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"published must be true or false");
        return documents.published(access.student(jwt), published);
    }
    @PutMapping("/onboarding/marks") @SuppressWarnings("unchecked") public Map<String,Object> marks(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) {
        if (!(b.get("subjects") instanceof List<?> rows) || !rows.stream().allMatch(r -> r instanceof Map)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"subjects must be a list");
        return documents.enterMarks(access.student(jwt), String.valueOf(b.get("document_type")), (List<Map<String,Object>>) rows, b.get("overall_percentage"));
    }
    @PutMapping("/onboarding/stream") public Map<String,Object> stream(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) {
        List<String> extras = b.get("extra_subjects") instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
        return documents.chooseStream(access.student(jwt), String.valueOf(b.get("stream")), extras);
    }
    @PostMapping("/documents/upload") public Map<String,Object> upload(@AuthenticationPrincipal Jwt jwt,@RequestParam("document_type") String documentType,@RequestParam("file") MultipartFile file) {
        UUID id = access.student(jwt);
        try { return documents.upload(id, documentType, file.getOriginalFilename(), file.getBytes()); }
        catch (IOException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"The file could not be received. Please try again."); }
    }
    @DeleteMapping("/documents/{documentId}") public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID documentId) {
        documents.deleteCertificate(access.student(jwt), documentId);
        return ResponseEntity.noContent().build();
    }
}
