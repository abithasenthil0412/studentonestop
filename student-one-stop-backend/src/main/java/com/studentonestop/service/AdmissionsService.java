package com.studentonestop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studentonestop.service.AdmissionRoutes.Route;
import com.studentonestop.service.AdmissionRules.Exam;
import com.studentonestop.service.AdmissionRules.Requirement;
import com.studentonestop.service.AdmissionRules.Step;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Entrance exams, the "How to Join" checklist, and applications made inside the app. */
@Service
public class AdmissionsService {
    /** Created by V4. It is in every student's list so that the whole application can be tried out. */
    public static final UUID DEMO_COLLEGE = UUID.fromString("de300000-0000-4000-8000-000000000001");
    static final BigDecimal DEMO_FEE = new BigDecimal(85000), DEMO_MINIMUM = new BigDecimal(50);

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final DocumentService documents;
    private final ObjectMapper mapper = new ObjectMapper();
    public AdmissionsService(JdbcTemplate db, TransactionTemplate tx, DocumentService documents) { this.db = db; this.tx = tx; this.documents = documents; }

    // ---------- Entrance exams ----------

    public List<Exam> exams(UUID studentId) {
        return db.query("SELECT exam_name,result_status,score,maximum_score,exam_rank FROM public.student_exams WHERE student_id=? ORDER BY exam_name",
            (rs, n) -> new Exam(rs.getString(1),rs.getString(2),rs.getBigDecimal(3),rs.getBigDecimal(4),(Integer) rs.getObject(5)),studentId);
    }

    /** Checks what the student entered before anything is saved. An empty list means "None". */
    public List<Exam> read(List<Map<String,Object>> entries) {
        Map<String,Exam> exams = new LinkedHashMap<>();
        for (Map<String,Object> e : entries) {
            String name = String.valueOf(e.get("exam_name"));
            AdmissionRules.Scale scale = AdmissionRules.EXAMS.get(name);
            if (scale == null) throw bad("Choose an exam from the list");
            String status = String.valueOf(e.get("result_status"));
            if (!List.of("Planned","Awaited","Declared").contains(status)) throw bad("Tell us whether you have your " + name + " result");
            boolean declared = "Declared".equals(status);
            BigDecimal maximum = scale.ownMaximum() && declared && number(e.get("maximum_score")) != null ? number(e.get("maximum_score")) : scale.maximum();
            BigDecimal score = declared && scale.maximum() != null ? number(e.get("score")) : null, given = declared && scale.ranked() ? number(e.get("exam_rank")) : null;
            if (declared && score == null && given == null) throw bad("Enter your " + name + (scale.maximum() == null ? " rank" : scale.ranked() ? " score or rank" : " score") + ", or choose that the result is not out yet");
            if (maximum != null && (maximum.signum() <= 0 || maximum.compareTo(new BigDecimal(5000)) > 0)) throw bad("Check the maximum marks for " + name);
            if (score != null && (score.signum() < 0 || score.compareTo(maximum) > 0)) throw bad("Your " + name + " score must be between 0 and " + AdmissionRules.plain(maximum));
            if (given != null && (given.signum() <= 0 || given.compareTo(new BigDecimal(5_000_000)) > 0 || given.stripTrailingZeros().scale() > 0)) throw bad("Your " + name + " rank must be a whole number, such as 8450");
            exams.put(name, new Exam(name, status, score, maximum, given == null ? null : given.intValue()));
        }
        return List.copyOf(exams.values());
    }

    public void saveExams(UUID studentId, List<Exam> exams) {
        tx.executeWithoutResult(t -> {
            db.update("DELETE FROM public.student_exams WHERE student_id=?",studentId);
            for (Exam e : exams) db.update("INSERT INTO public.student_exams(student_id,exam_name,result_status,score,maximum_score,exam_rank) VALUES (?,?,?,?,?,?)",studentId,e.name(),e.status(),e.score(),e.maximum(),e.rank());
            db.update("INSERT INTO public.student_onboarding(student_id,exams_answered) VALUES (?,TRUE) ON CONFLICT(student_id) DO UPDATE SET exams_answered=TRUE,updated_at=NOW()",studentId);
        });
    }

    // ---------- How to Join ----------

    /** Everything about the student that the checklist needs, read once for a whole list. */
    record Standing(List<Exam> exams, String stream, BigDecimal percentage, boolean published, String application) {}

    Standing standing(UUID studentId) {
        BigDecimal percentage = null;
        boolean published = false;
        // '12th Board' sorts before '12th Predicted', so real marks win.
        for (var r : db.queryForList("SELECT exam_type,overall_percentage FROM public.academic_records WHERE student_id=? AND exam_type<>'10th Board' ORDER BY exam_type LIMIT 1",studentId)) {
            published = "12th Board".equals(r.get("exam_type"));
            percentage = (BigDecimal) r.get("overall_percentage");
            if (percentage == null) percentage = db.queryForObject("SELECT ROUND(100*SUM(score)/NULLIF(SUM(maximum_score),0),2) FROM public.marks WHERE student_id=? AND exam_type=? AND document_id IS NOT NULL",BigDecimal.class,studentId,r.get("exam_type"));
        }
        return new Standing(exams(studentId), documents.stream(studentId), percentage, published, status(studentId));
    }

    Requirement requirement(Map<String,Object> item) {
        Route route = item.get("admission_route") == null ? AdmissionRoutes.find((String) item.get("college_name"), List.of("B.Tech")) : route(tree(item.get("admission_route").toString()));
        return new Requirement(route,(String) item.get("required_exam"),(BigDecimal) item.get("exam_cutoff"),(BigDecimal) item.get("exam_cutoff_maximum"),(Integer) item.get("exam_closing_rank"),(String) item.get("exam_cutoff_note"),(BigDecimal) item.get("minimum_percentage"));
    }
    private static Route route(JsonNode n) {
        List<String> accepted = new ArrayList<>(), steps = new ArrayList<>();
        n.path("accepted").forEach(x -> accepted.add(x.asText()));
        n.path("steps").forEach(x -> steps.add(x.asText()));
        return new Route(accepted, DocumentService.text(n,"first"), DocumentService.text(n,"body"), n.path("mode").asText(), n.path("known").asBoolean(), steps);
    }

    /** The real admission route, how the student's exams fit it, and what is done and still to do. */
    Map<String,Object> howToJoin(Map<String,Object> item, Standing s) {
        Requirement r = requirement(item);
        boolean demo = Boolean.TRUE.equals(item.get("is_demo"));
        List<Step> steps = AdmissionRules.academics(r, s.stream(), s.percentage(), s.published());
        Map<String,Object> out = new LinkedHashMap<>();
        if (demo) {
            s.exams().stream().filter(Exam::declared).findFirst().ifPresent(e -> steps.add(new Step("Entrance exam result (optional)","Met",e.describe() + ".")));
            steps.add(s.application() == null ? new Step("Submit your application in this app","Pending","Use the Apply button. It takes a few minutes.") : new Step("Submit your application in this app","Met","Submitted."));
            steps.add(new Step("Get the college's decision", "Accepted".equals(s.application()) ? "Met" : "Rejected".equals(s.application()) ? "Not met" : "Pending", s.application() == null ? "The college reviews your application after you submit it." : "Status: " + s.application() + "."));
            out.put("route", Map.of("exams","None","counselling","None, apply in this app","summary","This demo college takes applications inside this app. It needs no entrance exam."));
            out.put("exam_check", new AdmissionRules.ExamCheck("Not needed","No entrance exam needed","You can apply in this app straight away."));
        } else {
            Route route = r.route();
            steps.addAll(AdmissionRules.examSteps(r, s.exams()));
            if (route != null) for (String step : AdmissionRoutes.steps(route, steps(item.get("joining_steps")))) steps.add(new Step(step,"Pending",null));
            else steps.add(new Step("Find out how this college admits students","Check","Ask the counselor, or check the college's admissions page."));
            out.put("route", route == null ? null : Map.of("exams",route.exams(),"counselling",route.body() != null ? route.body() : AdmissionRoutes.DIRECT.equals(route.mode()) ? "None, apply to the college" : "Not confirmed","summary",route.summary()));
            out.put("exam_check", AdmissionRules.check(r, s.exams()));
        }
        out.put("steps", steps);
        out.put("done", steps.stream().filter(x -> "Met".equals(x.status())).count());
        out.put("total", steps.size());
        return out;
    }

    private List<String> steps(Object json) {
        List<String> out = new ArrayList<>();
        if (json != null) for (JsonNode n : tree(json.toString())) if (!n.asText("").isBlank()) out.add(n.asText().trim());
        return out;
    }

    // ---------- The demo college in every list ----------

    /** Adds the demo college to a list that does not have it, including lists made before it existed. */
    void addDemo(UUID studentId, UUID listId, CollegeListService.Preferences p) {
        if (!db.queryForList("SELECT id FROM public.college_list_items WHERE list_id=? AND is_demo",listId).isEmpty()) return;
        var budget = CollegeListService.budget(DEMO_FEE, true, p);
        var distance = CollegeListService.distance("Pune","Maharashtra", null, new CollegeListService.Preferences(p.minimumFee(),p.maximumFee(),p.homeCity(),p.homeState(),p.relocation(),null,p.gender()));
        var gender = CollegeListService.gender("Co-ed", p);
        tx.executeWithoutResult(t -> {
            var item = db.queryForList("INSERT INTO public.college_list_items(list_id,college_id,display_order,college_name,city,state,college_type,overview,annual_fee,fee_verified,student_reason,match_percentage,budget_match,budget_note,distance_match,distance_note,gender_match,gender_note,is_demo,minimum_percentage) " +
                "SELECT ?,id,0,college_name,'Pune','Maharashtra','Co-ed',?,?,TRUE,?,?,?,?,?,?,?,?,TRUE,? FROM public.colleges WHERE id=? ON CONFLICT DO NOTHING RETURNING id",UUID.class,
                listId,"This is a demo college, not a real one. Use it to try the whole application inside this app, from the form to the college's decision.",DEMO_FEE,
                "It is in every student's list, so you can practise applying before you apply to a real college.",CollegeListService.percentage(budget, distance, gender),
                budget.result(),budget.note(),distance.result(),distance.note(),gender.result(),gender.note(),DEMO_MINIMUM,DEMO_COLLEGE);
            if (item.isEmpty()) return;
            db.update("INSERT INTO public.college_list_item_degrees(item_id,degree_id,course_reason) SELECT ?,d.id,'The demo college offers this course, so you can try an application for it.' FROM public.degree_suggestions d WHERE d.student_id=? AND d.is_selected " +
                "AND d.session_id=(SELECT id FROM public.counsellor_sessions WHERE student_id=? AND session_type='Discovery' AND status<>'Abandoned' ORDER BY created_at DESC LIMIT 1)",item.get(0),studentId,studentId);
        });
    }

    // ---------- Applying ----------

    private String status(UUID studentId) {
        var found = db.queryForList("SELECT a.status FROM public.applications a JOIN public.courses c ON c.id=a.course_id WHERE a.student_id=? AND c.college_id=? ORDER BY a.id LIMIT 1",String.class,studentId,DEMO_COLLEGE);
        return found.isEmpty() ? null : found.get(0);
    }

    /** What the student's application form starts with, or the application they already sent. */
    public Map<String,Object> application(UUID studentId) {
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("college_name", db.queryForObject("SELECT college_name FROM public.colleges WHERE id=?",String.class,DEMO_COLLEGE));
        var sent = applications("a.student_id=? AND c.college_id=?",studentId,DEMO_COLLEGE);
        out.put("application", sent.isEmpty() ? null : sent.get(0));
        out.put("student", db.queryForMap("SELECT full_name,email,phone FROM public.students WHERE id=?",studentId));
        out.put("city", db.queryForList("SELECT home_city FROM public.college_preferences WHERE student_id=?",String.class,studentId).stream().findFirst().orElse(""));
        out.put("courses", courses(studentId));
        out.put("academics", academics(studentId));
        return out;
    }

    private List<String> courses(UUID studentId) {
        return db.queryForList("SELECT DISTINCT d.degree_name FROM public.college_list_item_degrees x JOIN public.college_list_items i ON i.id=x.item_id JOIN public.college_lists l ON l.id=i.list_id JOIN public.degree_suggestions d ON d.id=x.degree_id WHERE l.student_id=? AND i.is_demo ORDER BY d.degree_name",String.class,studentId);
    }

    private Map<String,Object> academics(UUID studentId) {
        Standing s = standing(studentId);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("stream", s.stream());
        out.put("percentage", s.percentage());
        out.put("published", s.published());
        out.put("marks", documents.marks(studentId));
        out.put("exams", s.exams().stream().map(Exam::describe).toList());
        out.put("achievements", documents.achievements(studentId).stream().map(a -> a.get("result") == null ? a.get("title") : a.get("title") + ": " + a.get("result")).toList());
        return out;
    }

    /** Marks and scores are copied from the student's own records, so they cannot be typed in differently here. */
    public Map<String,Object> apply(UUID studentId, Map<String,Object> form) {
        documents.requireComplete(studentId);
        String course = text(form,"course_name",200,true), name = text(form,"full_name",100,true), phone = text(form,"phone",20,false), city = text(form,"city",100,false),
            interests = text(form,"interests",1000,true), statement = text(form,"statement",2000,false);
        if (!courses(studentId).contains(course)) throw bad("Choose one of your three degrees");
        String academics;
        try { academics = mapper.writeValueAsString(academics(studentId)); } catch (Exception e) { throw new IllegalStateException("Could not write JSON", e); }
        tx.executeWithoutResult(t -> {
            db.queryForList("SELECT id FROM public.students WHERE id=? FOR UPDATE",studentId); // a double click must not apply twice
            if (status(studentId) != null) throw new ResponseStatusException(HttpStatus.CONFLICT,"You have already applied to this college");
            var existing = db.queryForList("SELECT id FROM public.courses WHERE college_id=? AND course_name=? ORDER BY id LIMIT 1",Long.class,DEMO_COLLEGE,course);
            Long courseId = existing.isEmpty() ? db.queryForObject("INSERT INTO public.courses(college_id,course_name,annual_fee,minimum_marks) VALUES (?,?,?,?) RETURNING id",Long.class,DEMO_COLLEGE,course,DEMO_FEE,DEMO_MINIMUM) : existing.get(0);
            Long id = db.queryForObject("INSERT INTO public.applications(student_id,course_id) VALUES (?,?) RETURNING id",Long.class,studentId,courseId);
            db.update("INSERT INTO public.application_details(application_id,applicant_name,email,phone,city,interests,statement,academics) SELECT ?,?,email,?,?,?,?,?::jsonb FROM public.students WHERE id=?",id,name,phone,city,interests,statement,academics,studentId);
        });
        return application(studentId);
    }

    /** Every application to a college, newest first, for its dashboard. */
    public List<Map<String,Object>> applicants(UUID collegeId) { return applications("c.college_id=?",collegeId); }

    private List<Map<String,Object>> applications(String where, Object... args) {
        var rows = db.queryForList("SELECT a.id,a.status,COALESCE(d.submitted_at,a.created_at) AS submitted_at,COALESCE(d.applicant_name,s.full_name) AS full_name,COALESCE(d.email,s.email) AS email,d.phone,d.city,d.interests,d.statement,d.academics::text AS academics,c.course_name " +
            "FROM public.applications a JOIN public.students s ON s.id=a.student_id JOIN public.courses c ON c.id=a.course_id LEFT JOIN public.application_details d ON d.application_id=a.id WHERE " + where + " ORDER BY a.id DESC",args);
        for (var row : rows) row.put("academics", row.get("academics") == null ? null : tree((String) row.get("academics")));
        return rows;
    }

    private JsonNode tree(String json) {
        try { return mapper.readTree(json); } catch (Exception e) { throw new IllegalStateException("Could not read JSON", e); }
    }
    private static String text(Map<String,Object> form, String key, int longest, boolean required) {
        String value = form.get(key) == null ? "" : form.get(key).toString().trim();
        if (value.isEmpty() && required) throw bad("Fill in " + key.replace('_',' '));
        if (value.length() > longest) throw bad("Keep " + key.replace('_',' ') + " under " + longest + " characters");
        return value.isEmpty() ? null : value;
    }
    private static BigDecimal number(Object value) {
        try { return value == null || value.toString().isBlank() ? null : new BigDecimal(value.toString().trim()).setScale(2, RoundingMode.HALF_UP); }
        catch (NumberFormatException e) { throw bad("Enter the score as a number"); }
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
