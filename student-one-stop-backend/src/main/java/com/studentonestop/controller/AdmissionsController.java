package com.studentonestop.controller;

import com.studentonestop.config.DemoCollegeLogin;
import com.studentonestop.service.AdmissionRules;
import com.studentonestop.service.AdmissionsService;
import com.studentonestop.service.DocumentService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Entrance exams, in-app applications, and what the college sees of them. */
@RestController
@RequestMapping("/api")
public class AdmissionsController {
    private final AdmissionsService admissions;
    private final DocumentService documents;
    private final StudentAccess access;
    private final DemoCollegeLogin demo;
    public AdmissionsController(AdmissionsService admissions, StudentAccess access, DemoCollegeLogin demo, DocumentService documents) { this.documents = documents; this.admissions = admissions; this.access = access; this.demo = demo; }

    @PostMapping("/demo/college-login") public Map<String,Object> login(@RequestBody Map<String,String> b) { return Map.of("token",demo.login(b.get("email"), b.get("password"))); }

    @GetMapping("/exams") public Map<String,Object> exams(@AuthenticationPrincipal Jwt jwt) { return exams(access.student(jwt)); }
    @PutMapping("/exams") public Map<String,Object> saveExams(@AuthenticationPrincipal Jwt jwt, @RequestBody Map<String,Object> b) {
        UUID student = access.student(jwt);
        admissions.saveExams(student, admissions.read(entries(b)));
        return exams(student);
    }
    private Map<String,Object> exams(UUID student) {
        String stream = documents.stream(student);
        return Map.of("options",AdmissionRules.EXAMS.entrySet().stream().map(e -> { var s = e.getValue(); var m = new java.util.HashMap<String,Object>(Map.of("exam_name",e.getKey(),"unit",s.unit(),"own_maximum",s.ownMaximum(),"ranked",s.ranked(),"note",s.note(),"relevant",AdmissionRules.relevant(s, stream))); m.put("maximum_score",s.maximum()); return m; }).toList(),
            "exams",admissions.exams(student).stream().map(e -> { var m = new java.util.HashMap<String,Object>(Map.of("exam_name",e.name(),"result_status",e.status())); m.put("maximum_score",e.maximum()); m.put("score",e.score()); m.put("exam_rank",e.rank()); return m; }).toList());
    }
    @SuppressWarnings("unchecked")
    static List<Map<String,Object>> entries(Map<String,Object> b) {
        if (!(b.get("exams") instanceof List<?> list) || !list.stream().allMatch(e -> e instanceof Map)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"exams must be a list");
        return (List<Map<String,Object>>) list;
    }

    @GetMapping("/demo-college/application") public Map<String,Object> application(@AuthenticationPrincipal Jwt jwt) { return admissions.application(access.student(jwt)); }
    @PostMapping("/demo-college/application") public Map<String,Object> apply(@AuthenticationPrincipal Jwt jwt, @RequestBody Map<String,Object> b) { return admissions.apply(access.student(jwt), b); }

    /** Only returns applications to the signed-in college, because a college's id is its login's id. */
    @GetMapping("/college/applicants") public List<Map<String,Object>> applicants(@AuthenticationPrincipal Jwt jwt) { return admissions.applicants(UUID.fromString(jwt.getSubject())); }
}
