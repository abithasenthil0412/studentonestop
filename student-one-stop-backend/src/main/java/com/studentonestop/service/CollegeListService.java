package com.studentonestop.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Builds the student's college list, checks how well each college fits, and enforces the change limit. */
@Service
public class CollegeListService {
    public static final List<String> RELOCATION = List.of("Stay in my city","Within my state","Anywhere in India");
    public static final List<String> GENDER = List.of("No preference","Co-ed","Boys only","Girls only");
    private static final int MAX_COLLEGES = 9, MAX_SEARCHES = 12; // the demo college makes 10

    public record Preferences(BigDecimal minimumFee, BigDecimal maximumFee, String homeCity, String homeState, String relocation, Integer maximumDistanceKm, String gender) {
        String describe() {
            return "fees " + (minimumFee == null ? "up to " : rupees(minimumFee) + " to ") + rupees(maximumFee) + " a year; home in " + homeCity + ", " + homeState + "; " + relocation.toLowerCase(Locale.ROOT) +
                (maximumDistanceKm == null ? "" : ", at most " + maximumDistanceKm + " km away") + "; " + ("No preference".equals(gender) ? "any college type" : gender.toLowerCase(Locale.ROOT)) + ".";
        }
    }
    record Fit(String result, String note) {}
    private record Degree(UUID id, String name) {}
    private record Candidate(JsonNode json, UUID collegeId, String name, String website, String type, String ranking, String rankingUrl, String feedback, String feedbackUrl,
                             BigDecimal fee, boolean feeVerified, String feeUrl, Integer distanceKm, Fit budget, Fit distance, Fit gender, int percentage, Map<UUID,String> courses, AdmissionRules.Requirement requirement, String admissionUrl) {
        int order() { return percentage + (ranking != null ? 10 : 0) + (feedback != null ? 5 : 0); }
    }

    @Value("${app.college-list.max-changes:2}") private int maxChanges;
    @Value("${app.college-list.cooldown-days:5}") private int cooldownDays;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final AiCounsellorService ai;
    private final DocumentService documents;
    private final AdmissionsService admissions;
    public CollegeListService(JdbcTemplate db, TransactionTemplate tx, AiCounsellorService ai, DocumentService documents, AdmissionsService admissions) { this.db = db; this.tx = tx; this.ai = ai; this.documents = documents; this.admissions = admissions; }

    // ---------- Reading the list ----------

    public boolean exists(UUID studentId) { return !db.queryForList("SELECT id FROM public.college_lists WHERE student_id=? LIMIT 1",studentId).isEmpty(); }

    public Map<String,Object> list(UUID studentId) {
        Map<String,Object> out = new LinkedHashMap<>();
        var lists = db.queryForList("SELECT id,version_number,created_at FROM public.college_lists WHERE student_id=? ORDER BY version_number DESC LIMIT 1",studentId);
        out.put("list", lists.isEmpty() ? null : lists.get(0));
        List<Map<String,Object>> shown = new ArrayList<>();
        int hidden = 0;
        AdmissionsService.Standing standing = admissions.standing(studentId);
        if (!lists.isEmpty()) {
            UUID listId = (UUID) lists.get(0).get("id");
            admissions.addDemo(studentId, listId, preferences(studentId));
            for (var item : db.queryForList("SELECT * FROM public.college_list_items WHERE list_id=? ORDER BY display_order",listId)) {
                // Checked at every reading, so a score that the student adds later counts at once.
                if (AdmissionRules.hidden(admissions.requirement(item), standing.exams())) { hidden++; continue; }
                Map<String,Object> college = new LinkedHashMap<>();
                for (String key : List.of("id","college_name","city","state","ranking","annual_fee","fee_verified","college_type","match_percentage","budget_match","distance_match","gender_match","is_demo","required_exam")) college.put(key, item.get(key));
                college.put("how_to_join", admissions.howToJoin(item, standing));
                shown.add(college);
            }
        }
        out.put("colleges", shown);
        out.put("hidden_by_exam", hidden);
        out.put("application_status", standing.application());
        out.put("degrees", lists.isEmpty() ? List.of() : selectedDegrees(studentId).stream().map(Degree::name).toList());
        out.putAll(limits(studentId, false));
        if (lists.isEmpty()) out.put("can_change", false);
        return out;
    }

    public Map<String,Object> details(UUID studentId, UUID itemId) {
        var found = db.queryForList("SELECT i.* FROM public.college_list_items i JOIN public.college_lists l ON l.id=i.list_id WHERE i.id=? AND l.student_id=?",itemId,studentId);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"College not found in your list");
        Map<String,Object> i = found.get(0), out = new LinkedHashMap<>();
        for (String key : List.of("id","college_id","college_name","city","state","website","college_type","overview","ranking","ranking_source_url","student_feedback","feedback_source_url","annual_fee","fee_verified","fee_source_url","distance_km","student_reason","match_percentage","is_demo","required_exam","exam_cutoff_note","admission_source_url")) out.put(key, i.get(key));
        AdmissionsService.Standing standing = admissions.standing(studentId);
        out.put("how_to_join", admissions.howToJoin(i, standing));
        out.put("courses", db.queryForList("SELECT d.id AS degree_id,d.degree_name,x.course_reason FROM public.college_list_item_degrees x JOIN public.degree_suggestions d ON d.id=x.degree_id WHERE x.item_id=? ORDER BY d.degree_name",itemId));
        Map<String,Object> filters = new LinkedHashMap<>();
        for (String filter : List.of("budget","distance","gender")) filters.put(filter, Map.of("result",i.get(filter + "_match"),"note",i.get(filter + "_note")));
        out.put("filter_match", filters);
        // Only the demo college takes applications in the app. For the others the button is still a placeholder.
        boolean demo = Boolean.TRUE.equals(i.get("is_demo"));
        out.put("apply", Map.of("label","Apply Now","enabled",demo));
        out.put("application_status", demo ? standing.application() : null);
        return out;
    }

    // ---------- Change limit ----------

    public void requireChangeAllowed(UUID studentId) { requireChangeAllowed(limits(studentId, false)); }
    private void requireChangeAllowed(Map<String,Object> limits) {
        if (!Boolean.TRUE.equals(limits.get("can_change")))
            throw new ResponseStatusException(HttpStatus.LOCKED,"You have changed your list " + maxChanges + " times. You can change it again after " + limits.get("locked_until") + ".");
    }

    private Map<String,Object> limits(UUID studentId, boolean lockRow) {
        var found = db.queryForList("SELECT change_count,locked_until FROM public.college_list_limits WHERE student_id=?" + (lockRow ? " FOR UPDATE" : ""),studentId);
        int used = found.isEmpty() ? 0 : (Integer) found.get(0).get("change_count");
        Timestamp until = found.isEmpty() ? null : (Timestamp) found.get(0).get("locked_until");
        if (until != null && !until.toInstant().isAfter(Instant.now())) { used = 0; until = null; } // the cooldown is over
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("can_change", until == null);
        out.put("changes_used", used);
        out.put("changes_left", Math.max(0, maxChanges - used));
        out.put("locked_until", until == null ? null : until.toInstant().truncatedTo(ChronoUnit.SECONDS).toString());
        return out;
    }

    // ---------- Creating and changing the list ----------

    public void create(UUID studentId, UUID sessionId, Preferences preferences, Consumer<String> onSaved) {
        if (exists(studentId)) throw new ResponseStatusException(HttpStatus.CONFLICT,"You already have a college list. Use Change List instead.");
        Found found = find(studentId, preferences, null, null);
        tx.executeWithoutResult(t -> {
            savePreferences(studentId, preferences);
            saveList(studentId, sessionId, null, found.colleges(), preferences);
            onSaved.accept("Your list is ready. I found " + count(found.colleges().size()) + " for you, and added a demo college so you can try an application." + found.leftOut() + " Each one has its own How to Join steps. If you're wondering about your chances anywhere, just ask me here.");
        });
    }

    public void change(UUID studentId, UUID sessionId, String reason, Consumer<String> onSaved) {
        requireChangeAllowed(studentId);
        Preferences preferences = updatedPreferences(studentId, reason);
        UUID latest = db.queryForObject("SELECT id FROM public.college_lists WHERE student_id=? ORDER BY version_number DESC LIMIT 1",UUID.class,studentId);
        List<Map<String,Object>> previous = db.queryForList("SELECT college_name,city,state,annual_fee,college_type FROM public.college_list_items WHERE list_id=? AND NOT is_demo ORDER BY display_order",latest);
        Found found = find(studentId, preferences, previous, reason);
        tx.executeWithoutResult(t -> {
            db.update("INSERT INTO public.college_list_limits(student_id) VALUES (?) ON CONFLICT(student_id) DO NOTHING",studentId);
            Map<String,Object> limits = limits(studentId, true);
            requireChangeAllowed(limits);
            int used = (Integer) limits.get("changes_used") + 1;
            boolean lock = used >= maxChanges;
            db.update("UPDATE public.college_list_limits SET change_count=?,locked_until=CASE WHEN ? THEN NOW()+make_interval(days => ?) ELSE NULL END WHERE student_id=?",used,lock,cooldownDays,studentId);
            savePreferences(studentId, preferences);
            saveList(studentId, sessionId, reason, found.colleges(), preferences);
            onSaved.accept("I've updated your list using what you told me. It now has " + count(found.colleges().size()) + ", plus the demo college." + found.leftOut() + " " +
                (lock ? "That was your last change for now. You can change the list again in " + cooldownDays + " days." : "You can change it " + (maxChanges - used) + " more time" + (maxChanges - used == 1 ? "." : "s.")));
        });
    }

    /** "Too expensive, I can pay 1 lakh" also moves the filter, so that the match breakdown stays true. */
    private Preferences updatedPreferences(UUID studentId, String reason) {
        var p = db.queryForMap("SELECT * FROM public.college_preferences WHERE student_id=?",studentId);
        Preferences old = preferences(studentId);
        JsonNode n = ai.ask(AiCounsellorService.Effort.LOW, "The student explains why their college list does not work. Return a new filter value only where their message clearly changes that filter; otherwise return null. Fees are in rupees a year (1 lakh = 100000).",
            Map.of("current_filters",p.entrySet().stream().filter(e -> e.getValue() != null && !List.of("student_id","updated_at").contains(e.getKey())).collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,Map.Entry::getValue)),"message",reason),
            JsonSchema.object("maximum_annual_fee",JsonSchema.nullable("number"),"relocation",JsonSchema.nullableOneOf(RELOCATION),"maximum_distance_km",JsonSchema.nullable("integer"),"gender_preference",JsonSchema.nullableOneOf(GENDER)));
        BigDecimal max = money(n.path("maximum_annual_fee"));
        if (max == null || max.signum() == 0) max = old.maximumFee();
        String relocation = RELOCATION.contains(n.path("relocation").asText()) ? n.path("relocation").asText() : old.relocation();
        Integer km = n.path("maximum_distance_km").asInt(0) > 0 ? Integer.valueOf(n.path("maximum_distance_km").asInt()) : relocation.equals(old.relocation()) ? old.maximumDistanceKm() : null;
        String gender = GENDER.contains(n.path("gender_preference").asText()) ? n.path("gender_preference").asText() : old.gender();
        BigDecimal min = old.minimumFee() != null && old.minimumFee().compareTo(max) > 0 ? null : old.minimumFee();
        return new Preferences(min, max, old.homeCity(), old.homeState(), relocation, km, gender);
    }

    private List<Degree> selectedDegrees(UUID studentId) {
        return db.query("SELECT d.id,d.degree_name FROM public.degree_suggestions d WHERE d.student_id=? AND d.is_selected AND d.session_id=(SELECT id FROM public.counsellor_sessions WHERE student_id=? AND session_type='Discovery' AND status<>'Abandoned' ORDER BY created_at DESC LIMIT 1)",
            (rs, n) -> new Degree(rs.getObject(1,UUID.class),rs.getString(2)),studentId,studentId);
    }

    /** The colleges to save, and how many were left out because of the student's declared exam score. */
    private record Found(List<Candidate> colleges, int below) {
        String leftOut() { return below == 0 ? "" : " I left out " + count(below) + " because your exam result misses the past General category cutoff."; }
    }
    private static String count(int colleges) { return colleges + (colleges == 1 ? " college" : " colleges"); }

    private Found find(UUID studentId, Preferences p, List<Map<String,Object>> previous, String reason) {
        List<Degree> degrees = selectedDegrees(studentId);
        Map<UUID,Map<String,Object>> registered = registeredColleges(degrees);
        Map<String,Object> data = new LinkedHashMap<>(documents.facts(studentId));
        data.put("chosen_degrees", degrees.stream().map(Degree::name).toList());
        data.put("filters", p.describe());
        data.put("registered_colleges", registered.values());
        data.put("exam_scales", AdmissionRules.EXAMS.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue().unit() + (e.getValue().maximum() == null ? "" : " out of " + e.getValue().maximum())).toList());
        if (previous != null) { data.put("current_list", previous); data.put("why_the_list_does_not_work", reason); }
        // No nullable fields: some models limit how many a schema may have. Empty text and 0 mean "not found" instead.
        Map<String,Object> schema = JsonSchema.object("colleges",JsonSchema.array(JsonSchema.object(
            "college_name",JsonSchema.string(),"registered_college_id",JsonSchema.string(),"city",JsonSchema.string(),"state",JsonSchema.string(),
            "website",JsonSchema.string(),"college_type",JsonSchema.oneOf(List.of("Co-ed","Boys only","Girls only","Unknown")),"overview",JsonSchema.string(),
            "ranking",JsonSchema.string(),"ranking_source_url",JsonSchema.string(),"student_feedback",JsonSchema.string(),"feedback_source_url",JsonSchema.string(),
            "annual_fee",JsonSchema.number(),"fee_source_url",JsonSchema.string(),"distance_km",JsonSchema.number(),"student_reason",JsonSchema.string(),
            "accepted_exams",JsonSchema.array(JsonSchema.string()),"first_exam",JsonSchema.string(),"counselling_body",JsonSchema.string(),"admission_mode",JsonSchema.oneOf(AdmissionRoutes.MODES),
            "cutoff_exam",JsonSchema.string(),"exam_cutoff",JsonSchema.number(),"exam_cutoff_maximum",JsonSchema.number(),"exam_closing_rank",JsonSchema.number(),"exam_cutoff_note",JsonSchema.string(),
            "minimum_percentage",JsonSchema.number(),"admission_source_url",JsonSchema.string(),"joining_steps",JsonSchema.array(JsonSchema.string()),
            "courses",JsonSchema.array(JsonSchema.object("degree_name",JsonSchema.string(),"course_reason",JsonSchema.string())))));
        AiCounsellorService.Researched result = ai.research("Search the web and choose up to " + (MAX_COLLEGES + 3) + " real colleges in India for this student. Where you do not know a value, use empty text for text, 0 for numbers and -1 for distance_km. Each must offer at least one of the chosen degrees, and together they should cover all three. " +
            "Prefer colleges that meet the filters; if there are too few, include near matches. Prefer colleges with an official ranking (NIRF first, then NAAC grade or another recognised ranking) and real student reviews about the chosen courses. " +
            "Consider registered_colleges first where they fit, and copy their id to registered_college_id. " +
            "For ranking, student_feedback and annual_fee, give the exact URL of the page you found it on. If you did not find it on a page, leave it out; never fill it from memory. State the ranking year and category. " +
            "annual_fee is the yearly tuition in rupees for the cheapest matching course. website is the college's own official site. distance_km is the approximate distance from the student's home city. " +
            "overview: 2 or 3 sentences. Search efficiently: at most " + MAX_SEARCHES + " searches, and stop once you have enough well-sourced colleges. degree_name must be copied exactly from chosen_degrees. course_reason: why this college is good for that course. student_reason: 2 to 4 sentences to the student that refer to their real marks, achievements and filters. Do not promise admission. " +
            "Admission route, for the student's matching course. Give the REAL route, not a general one. For example, B.Tech at an NIT is accepted_exams [JEE Main], counselling_body JoSAA / CSAB counselling, admission_mode Centralised counselling; B.Tech at an IIT is accepted_exams [JEE Advanced], first_exam JEE Main, counselling_body JoSAA counselling. " +
            "accepted_exams: the entrance exams of which any one lets a student apply for that course, written exactly as in exam_scales when listed there, otherwise by the exam's own name; empty if there is none. first_exam: an exam that must be qualified before that one. For Tamil Nadu engineering colleges that admit through TNEA, use accepted_exams [TNEA]. " +
            "counselling_body: who allots the seats, such as JoSAA, CSAB, MCC, a state's counselling, DU's CSAS or the university itself. admission_mode: how seats are given. Never say that a student applies on the college website when seats are allotted by centralised counselling. " +
            "cutoff_exam: the one accepted exam that the cutoff below belongs to. exam_closing_rank: the most recent General category closing rank for the course, for an All India or other-state seat. exam_cutoff: the most recent General category cutoff score on the scale in exam_scales, with exam_cutoff_maximum as the top of that scale. Give whichever is published. exam_cutoff_note: its year, course, category and quota in a few words. " +
            "minimum_percentage is the published minimum Class 12 percentage. admission_source_url is the exact page where you found the cutoff and the minimum; without such a page, give neither. " +
            "joining_steps: 3 to 5 short steps, in order, that come after school marks and the entrance exam in that route. Name the counselling body in them. " +
            "entrance_exams lists what the student has taken or plans to take. Mostly choose colleges that those exams open, and at most 3 that need a different exam. If the student has none, prefer colleges that need none where good ones exist. " +
            "Do not choose a college if the student's declared score or rank misses its cutoff." +
            (previous == null ? "" : " This is a change request: keep the colleges in current_list that still suit the student, and replace the ones their reason rules out."),
            data, MAX_SEARCHES, schema);
        Set<String> sources = new HashSet<>();
        result.sources().forEach(u -> sources.add(normal(u)));
        List<Candidate> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode c : result.answer().path("colleges")) {
            Candidate candidate = candidate(c, degrees, registered, sources, p);
            if (candidate != null && seen.add(candidate.name().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]",""))) found.add(candidate);
        }
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"The counsellor could not find matching colleges. Please try again.");
        List<AdmissionRules.Exam> exams = admissions.exams(studentId);
        int all = found.size();
        found.removeIf(c -> AdmissionRules.hidden(c.requirement(), exams));
        int below = all - found.size();
        found.sort(Comparator.comparingInt(Candidate::order).reversed());
        return new Found(found.size() > MAX_COLLEGES ? found.subList(0, MAX_COLLEGES) : found, below);
    }

    private Candidate candidate(JsonNode c, List<Degree> degrees, Map<UUID,Map<String,Object>> registered, Set<String> sources, Preferences p) {
        String name = DocumentService.text(c,"college_name");
        if (name == null) return null;
        Map<UUID,String> courses = new LinkedHashMap<>();
        for (JsonNode course : c.path("courses")) for (Degree d : degrees) if (d.name().equalsIgnoreCase(course.path("degree_name").asText().trim())) courses.put(d.id(), course.path("course_reason").asText());
        if (courses.isEmpty()) return null;

        // Rankings, reviews and fees count as verified only if the search really opened the page they are credited to.
        String rankingUrl = source(c,"ranking_source_url",sources), feedbackUrl = source(c,"feedback_source_url",sources), feeUrl = source(c,"fee_source_url",sources);
        String ranking = rankingUrl == null ? null : DocumentService.text(c,"ranking"), feedback = feedbackUrl == null ? null : DocumentService.text(c,"student_feedback");
        BigDecimal fee = money(c.path("annual_fee"));
        if (fee != null && fee.signum() == 0) fee = null;
        boolean feeVerified = fee != null && feeUrl != null;
        String website = web(DocumentService.text(c,"website"));

        UUID collegeId = null;
        try { collegeId = UUID.fromString(c.path("registered_college_id").asText("")); } catch (IllegalArgumentException e) { /* not a registered college */ }
        Map<String,Object> own = collegeId == null ? null : registered.get(collegeId);
        if (own != null && name.equalsIgnoreCase((String) own.get("college_name"))) {
            if (web((String) own.get("website")) != null) website = web((String) own.get("website"));
            if (own.get("annual_fee") != null) { fee = (BigDecimal) own.get("annual_fee"); feeVerified = true; feeUrl = null; }
        } else collegeId = null;

        String type = List.of("Co-ed","Boys only","Girls only").contains(c.path("college_type").asText()) ? c.path("college_type").asText() : "Unknown";
        Integer km = c.path("distance_km").isNumber() && c.path("distance_km").asInt() >= 0 ? Integer.valueOf(c.path("distance_km").asInt()) : null;
        Fit budget = budget(fee, feeVerified, p), distance = distance(DocumentService.text(c,"city"), DocumentService.text(c,"state"), km, p), gender = gender(type, p);
        int percentage = percentage(budget, distance, gender);

        String admissionUrl = source(c,"admission_source_url",sources);
        AdmissionRoutes.Route route = AdmissionRoutes.find(name, degrees.stream().filter(d -> courses.containsKey(d.id())).map(Degree::name).toList());
        if (route == null) {
            List<String> accepted = new ArrayList<>();
            for (JsonNode e : c.path("accepted_exams")) { String exam = AdmissionRules.canonical(e.asText()); if (exam != null && !accepted.contains(exam)) accepted.add(exam); }
            String first = AdmissionRules.canonical(DocumentService.text(c,"first_exam")), mode = c.path("admission_mode").asText();
            route = new AdmissionRoutes.Route(accepted, accepted.isEmpty() || accepted.contains(first) ? null : first, DocumentService.text(c,"counselling_body"), AdmissionRoutes.MODES.contains(mode) ? mode : AdmissionRoutes.DIRECT, false, List.of());
        }
        String exam = AdmissionRules.canonical(DocumentService.text(c,"cutoff_exam"));
        BigDecimal cutoff = money(c.path("exam_cutoff")), cutoffMaximum = money(c.path("exam_cutoff_maximum")), minimum = money(c.path("minimum_percentage"));
        int rank = c.path("exam_closing_rank").asInt(0);
        // A cutoff counts only with a page that was really opened, and only for an exam that this route accepts.
        boolean confirmed = admissionUrl != null && exam != null && route.accepted().contains(exam);
        if (!confirmed || !AdmissionRules.comparable(exam, cutoff, cutoffMaximum)) cutoff = cutoffMaximum = null;
        Integer closingRank = confirmed && rank > 0 ? Integer.valueOf(rank) : null;
        if (admissionUrl == null || minimum == null || minimum.signum() == 0 || minimum.compareTo(new BigDecimal(100)) > 0) minimum = null;
        boolean none = cutoff == null && closingRank == null;
        var requirement = new AdmissionRules.Requirement(route, none ? route.accepted().stream().findFirst().orElse(null) : exam, cutoff, cutoffMaximum, closingRank, none ? null : DocumentService.text(c,"exam_cutoff_note"), minimum);
        return new Candidate(c, collegeId, name, website, type, ranking, ranking == null ? null : rankingUrl, feedback, feedback == null ? null : feedbackUrl, fee, feeVerified, feeVerified ? feeUrl : null, km, budget, distance, gender, percentage, courses, requirement, admissionUrl);
    }

    // ---------- Filter match: worked out here, not by the AI ----------

    static Fit budget(BigDecimal fee, boolean verified, Preferences p) {
        if (fee == null) return new Fit("Unknown","We could not find the yearly fee. Check the college website.");
        String about = (verified ? "" : "Estimated fee: ") + rupees(fee) + " a year, ";
        if (fee.compareTo(p.maximumFee()) <= 0) return new Fit("Match",about + "within your limit of " + rupees(p.maximumFee()) + ".");
        boolean close = fee.compareTo(p.maximumFee().multiply(new BigDecimal("1.2"))) <= 0;
        return new Fit(close ? "Close" : "No match",about + rupees(fee.subtract(p.maximumFee())) + " above your limit of " + rupees(p.maximumFee()) + ".");
    }

    static Fit distance(String city, String state, Integer km, Preferences p) {
        String place = city == null ? (state == null ? "Location not found" : state) : state == null ? city : city + ", " + state;
        String note = place + (km == null ? "" : ", about " + km + " km from " + p.homeCity()) + ". You chose: " + p.relocation().toLowerCase(Locale.ROOT) + (p.maximumDistanceKm() == null ? "" : ", at most " + p.maximumDistanceKm() + " km") + ".";
        boolean sameState = state != null && state.trim().equalsIgnoreCase(p.homeState().trim());
        boolean sameCity = sameState && city != null && city.trim().equalsIgnoreCase(p.homeCity().trim());
        String area = switch (p.relocation()) {
            case "Stay in my city" -> city == null ? "Unknown" : sameCity ? "Match" : sameState ? "Close" : "No match";
            case "Within my state" -> state == null ? "Unknown" : sameState ? "Match" : "No match";
            default -> "Match";
        };
        if (p.maximumDistanceKm() == null) return new Fit(area, note);
        String reach = km == null ? "Unknown" : km <= p.maximumDistanceKm() ? "Match" : km <= p.maximumDistanceKm() * 1.25 ? "Close" : "No match";
        List<String> worstFirst = List.of("No match","Unknown","Close","Match");
        return new Fit(worstFirst.get(Math.min(worstFirst.indexOf(area), worstFirst.indexOf(reach))), note);
    }

    static Fit gender(String type, Preferences p) {
        if ("No preference".equals(p.gender())) return new Fit("Match","Unknown".equals(type) ? "You have no preference." : type + ". You have no preference.");
        if ("Unknown".equals(type)) return new Fit("Unknown","We could not confirm the college type. You asked for " + p.gender().toLowerCase(Locale.ROOT) + ".");
        return new Fit(type.equals(p.gender()) ? "Match" : "No match",type + ". You asked for " + p.gender().toLowerCase(Locale.ROOT) + ".");
    }

    static int percentage(Fit... fits) { return Math.round(java.util.Arrays.stream(fits).mapToInt(CollegeListService::points).sum() / (float) fits.length); }
    private static int points(Fit fit) { return switch (fit.result()) { case "Match" -> 100; case "Close" -> 60; case "Unknown" -> 50; default -> 0; }; }

    // ---------- Storage and small helpers ----------

    /** Colleges with accounts in this app whose courses share a distinctive word with a chosen degree. */
    private Map<UUID,Map<String,Object>> registeredColleges(List<Degree> degrees) {
        Map<UUID,Map<String,Object>> found = new HashMap<>();
        for (Degree d : degrees) for (String word : d.name().split("[^\\p{L}.]+")) {
            if (word.length() < 4 || List.of("bachelor","honours","hons","science","with","arts").contains(word.toLowerCase(Locale.ROOT))) continue;
            for (var row : db.queryForList("SELECT co.id,co.college_name,co.location,co.website,MIN(c.annual_fee) AS annual_fee,MIN(c.minimum_marks) AS minimum_marks,STRING_AGG(c.course_name,'; ') AS courses FROM public.courses c JOIN public.colleges co ON co.id=c.college_id WHERE LOWER(c.course_name) LIKE LOWER(?) AND co.id<>? GROUP BY co.id ORDER BY co.college_name LIMIT 20","%" + word + "%",AdmissionsService.DEMO_COLLEGE))
                found.putIfAbsent((UUID) row.get("id"), row);
        }
        return found;
    }

    private Preferences preferences(UUID studentId) {
        var p = db.queryForMap("SELECT * FROM public.college_preferences WHERE student_id=?",studentId);
        return new Preferences((BigDecimal) p.get("minimum_annual_fee"),(BigDecimal) p.get("maximum_annual_fee"),(String) p.get("home_city"),(String) p.get("home_state"),(String) p.get("relocation"),(Integer) p.get("maximum_distance_km"),(String) p.get("gender_preference"));
    }

    private void savePreferences(UUID studentId, Preferences p) {
        db.update("INSERT INTO public.college_preferences(student_id,minimum_annual_fee,maximum_annual_fee,home_city,home_state,relocation,maximum_distance_km,gender_preference) VALUES (?,?,?,?,?,?,?,?) " +
            "ON CONFLICT(student_id) DO UPDATE SET minimum_annual_fee=EXCLUDED.minimum_annual_fee,maximum_annual_fee=EXCLUDED.maximum_annual_fee,home_city=EXCLUDED.home_city,home_state=EXCLUDED.home_state,relocation=EXCLUDED.relocation,maximum_distance_km=EXCLUDED.maximum_distance_km,gender_preference=EXCLUDED.gender_preference,updated_at=NOW()",
            studentId,p.minimumFee(),p.maximumFee(),p.homeCity(),p.homeState(),p.relocation(),p.maximumDistanceKm(),p.gender());
    }

    private void saveList(UUID studentId, UUID sessionId, String reason, List<Candidate> colleges, Preferences preferences) {
        UUID listId = db.queryForObject("INSERT INTO public.college_lists(student_id,session_id,version_number,change_reason) SELECT ?,?,COALESCE(MAX(version_number),0)+1,? FROM public.college_lists WHERE student_id=? RETURNING id",UUID.class,studentId,sessionId,reason,studentId);
        for (int i = 0; i < colleges.size(); i++) {
            Candidate c = colleges.get(i);
            UUID itemId = db.queryForObject("INSERT INTO public.college_list_items(list_id,college_id,display_order,college_name,city,state,website,college_type,overview,ranking,ranking_source_url,student_feedback,feedback_source_url,annual_fee,fee_verified,fee_source_url,distance_km,student_reason,match_percentage,budget_match,budget_note,distance_match,distance_note,gender_match,gender_note,required_exam,exam_cutoff,exam_cutoff_maximum,exam_cutoff_note,minimum_percentage,admission_source_url,exam_closing_rank,admission_route,joining_steps) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb) RETURNING id",UUID.class,
                listId,c.collegeId(),i + 1,c.name(),DocumentService.text(c.json(),"city"),DocumentService.text(c.json(),"state"),c.website(),c.type(),c.json().path("overview").asText(),c.ranking(),c.rankingUrl(),c.feedback(),c.feedbackUrl(),
                c.fee(),c.feeVerified(),c.feeUrl(),c.distanceKm(),c.json().path("student_reason").asText(),c.percentage(),c.budget().result(),c.budget().note(),c.distance().result(),c.distance().note(),c.gender().result(),c.gender().note(),
                c.requirement().cutoffExam(),c.requirement().cutoff(),c.requirement().cutoffMaximum(),c.requirement().cutoffNote(),c.requirement().minimumPercentage(),c.admissionUrl(),c.requirement().closingRank(),ai.json(c.requirement().route()),c.json().path("joining_steps").toString());
            c.courses().forEach((degreeId, why) -> db.update("INSERT INTO public.college_list_item_degrees(item_id,degree_id,course_reason) VALUES (?,?,?)",itemId,degreeId,why));
        }
        admissions.addDemo(studentId, listId, preferences);
    }

    private static String source(JsonNode c, String field, Set<String> sources) {
        String url = web(DocumentService.text(c,field));
        return url != null && sources.contains(normal(url)) ? url : null;
    }
    /** Only http(s) links ever reach the student's browser. */
    static String web(String url) {
        if (url == null || url.isBlank()) return null;
        String full = url.contains(":") ? url.trim() : "https://" + url.trim();
        try {
            URI uri = URI.create(full);
            return uri.getHost() != null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) ? full : null;
        } catch (IllegalArgumentException e) { return null; }
    }
    static String normal(String url) { return url.trim().replaceFirst("(?i)^https?://(www\\.)?","").replaceAll("[?&]utm_[^&#]*","").replaceAll("#.*$","").replaceAll("/+$","").toLowerCase(Locale.ROOT); }
    private static BigDecimal money(JsonNode n) { return n.isNumber() && n.asDouble() >= 0 && n.asDouble() < 1e9 ? n.decimalValue() : null; }
    /** Indian digit grouping (1,50,000), which Java's NumberFormat does not support. */
    static String rupees(BigDecimal amount) {
        return "₹" + amount.setScale(0, RoundingMode.HALF_UP).toPlainString().replaceAll("(?<=\\d)(?=(\\d\\d)*\\d{3}$)",",");
    }
}
