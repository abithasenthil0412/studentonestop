package com.studentonestop.controller;

import com.studentonestop.service.CollegeListService;
import com.studentonestop.service.CounsellorSessionService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** The counsellor conversation and the college list it produces. */
@RestController
@RequestMapping("/api")
public class AiCounsellorController {
    private final CounsellorSessionService sessions;
    private final CollegeListService colleges;
    private final StudentAccess access;
    public AiCounsellorController(CounsellorSessionService sessions, CollegeListService colleges, StudentAccess access) { this.sessions = sessions; this.colleges = colleges; this.access = access; }

    @PostMapping("/ai/counsellor/session") public Map<String,Object> start(@AuthenticationPrincipal Jwt jwt) { return sessions.start(access.student(jwt)); }
    @GetMapping("/ai/counsellor/session") public Map<String,Object> session(@AuthenticationPrincipal Jwt jwt) { return sessions.current(access.student(jwt)); }
    @PostMapping("/ai/counsellor/messages") public Map<String,Object> reply(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) {
        return sessions.reply(access.student(jwt), text(b,"message"));
    }
    @PostMapping("/ai/counsellor/ask") public Map<String,Object> ask(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) { return sessions.ask(access.student(jwt), text(b,"message")); }
    @GetMapping("/ai/counsellor/degrees/{degreeId}") public Map<String,Object> degree(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID degreeId) { return sessions.degree(access.student(jwt), degreeId); }
    @PostMapping("/ai/counsellor/degrees/select") public Map<String,Object> select(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) {
        if (!(b.get("degree_ids") instanceof List<?> raw)) throw bad("degree_ids is required");
        List<UUID> ids = new ArrayList<>();
        try { for (Object id : raw) ids.add(UUID.fromString(String.valueOf(id))); }
        catch (IllegalArgumentException e) { throw bad("degree_ids must be degree ids from your list"); }
        return sessions.selectDegrees(access.student(jwt), ids);
    }
    @PostMapping("/ai/counsellor/preferences") public Map<String,Object> preferences(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object> b) {
        BigDecimal min = number(b,"minimum_annual_fee"), max = number(b,"maximum_annual_fee"), km = number(b,"maximum_distance_km");
        if (max == null || max.signum() <= 0 || max.compareTo(new BigDecimal("1000000000")) >= 0) throw bad("maximum_annual_fee must be more than zero");
        if (min != null && (min.signum() < 0 || min.compareTo(max) > 0)) throw bad("minimum_annual_fee must be between zero and maximum_annual_fee");
        if (km != null && (km.signum() <= 0 || km.compareTo(new BigDecimal("20000")) > 0)) throw bad("maximum_distance_km must be between 1 and 20000");
        String relocation = text(b,"relocation"), gender = text(b,"gender_preference");
        if (!CollegeListService.RELOCATION.contains(relocation)) throw bad("relocation must be one of: " + String.join(" | ",CollegeListService.RELOCATION));
        if (!CollegeListService.GENDER.contains(gender)) throw bad("gender_preference must be one of: " + String.join(" | ",CollegeListService.GENDER));
        return sessions.preferences(access.student(jwt), new CollegeListService.Preferences(min, max, text(b,"home_city"), text(b,"home_state"), relocation, km == null ? null : Math.max(1, km.intValue()), gender));
    }

    @GetMapping("/college-list") public Map<String,Object> list(@AuthenticationPrincipal Jwt jwt) { return colleges.list(access.student(jwt)); }
    @GetMapping("/college-list/{itemId}") public Map<String,Object> details(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID itemId) { return colleges.details(access.student(jwt), itemId); }
    @PostMapping("/college-list/change") public Map<String,Object> change(@AuthenticationPrincipal Jwt jwt) { return sessions.startChange(access.student(jwt)); }

    private static String text(Map<String,Object> b, String key) {
        if (b.get(key) == null || b.get(key).toString().isBlank()) throw bad(key + " is required");
        String value = b.get(key).toString().trim();
        if (!"message".equals(key) && value.length() > 100) throw bad(key + " is too long");
        return value;
    }
    private static BigDecimal number(Map<String,Object> b, String key) {
        try { return b.get(key) == null || b.get(key).toString().isBlank() ? null : new BigDecimal(b.get(key).toString()); }
        catch (NumberFormatException e) { throw bad(key + " must be a number"); }
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
