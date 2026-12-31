package com.studentonestop.controller;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ApiController {
    private final JdbcTemplate db;
    public ApiController(JdbcTemplate db) { this.db = db; }

    private UUID uid(Jwt jwt) {
        try { return UUID.fromString(jwt.getSubject()); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid authentication subject"); }
    }
    private void required(Map<String,Object> b, String key) {
        if (b == null || b.get(key) == null || b.get(key).toString().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, key + " is required");
    }
    private BigDecimal decimal(Object v) {
        try { return v == null || v.toString().isBlank() ? null : new BigDecimal(v.toString()); }
        catch (NumberFormatException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid numeric value"); }
    }
    private long longValue(Object v, String field) {
        try { return Long.parseLong(v.toString()); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be a number"); }
    }
    private void student(UUID id) {
        if (db.queryForList("SELECT id FROM public.students WHERE id=?", id).isEmpty())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Create your student profile first");
    }
    private void college(UUID id) {
        if (db.queryForList("SELECT id FROM public.colleges WHERE id=?", id).isEmpty())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Create your college profile first");
    }
    private Map<String,Object> application(long id) {
        try { return db.queryForMap("SELECT a.*, c.course_name, c.college_id, co.college_name FROM public.applications a JOIN public.courses c ON c.id=a.course_id JOIN public.colleges co ON co.id=c.college_id WHERE a.id=?", id); }
        catch (EmptyResultDataAccessException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found"); }
    }

    @GetMapping("/health") public Map<String,String> health() { return Map.of("status","UP","service","student-one-stop"); }

    @GetMapping("/me") public Map<String,Object> me(@AuthenticationPrincipal Jwt jwt) {
        UUID id=uid(jwt);
        var s=db.queryForList("SELECT id,full_name,email,phone,address FROM public.students WHERE id=?",id);
        if(!s.isEmpty()) return Map.of("account_type","student","profile",s.get(0));
        var c=db.queryForList("SELECT id,college_name,email,phone,location,website FROM public.colleges WHERE id=?",id);
        if(!c.isEmpty()) return Map.of("account_type","college","profile",c.get(0));
        return Map.of("account_type","new","user_id",id);
    }
    @PostMapping("/students/profile") public Map<String,Object> createStudent(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); required(b,"full_name"); required(b,"email");
        db.update("INSERT INTO public.students(id,full_name,email,phone,address) VALUES (?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET full_name=EXCLUDED.full_name,email=EXCLUDED.email,phone=EXCLUDED.phone,address=EXCLUDED.address",id,b.get("full_name"),b.get("email"),b.get("phone"),b.get("address"));
        return db.queryForMap("SELECT id,full_name,email,phone,address FROM public.students WHERE id=?",id);
    }
    @PutMapping("/students/profile") public Map<String,Object> updateStudent(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); student(id);
        db.update("UPDATE public.students SET full_name=COALESCE(?,full_name),phone=COALESCE(?,phone),address=COALESCE(?,address) WHERE id=?",b.get("full_name"),b.get("phone"),b.get("address"),id);
        return db.queryForMap("SELECT id,full_name,email,phone,address FROM public.students WHERE id=?",id);
    }
    @PostMapping("/colleges/profile") public Map<String,Object> createCollege(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); required(b,"college_name"); required(b,"email");
        db.update("INSERT INTO public.colleges(id,college_name,email,phone,location,website) VALUES (?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET college_name=EXCLUDED.college_name,email=EXCLUDED.email,phone=EXCLUDED.phone,location=EXCLUDED.location,website=EXCLUDED.website",id,b.get("college_name"),b.get("email"),b.get("phone"),b.get("location"),b.get("website"));
        return db.queryForMap("SELECT id,college_name,email,phone,location,website FROM public.colleges WHERE id=?",id);
    }

    @GetMapping("/colleges") public List<Map<String,Object>> colleges(@RequestParam(required=false) String search) {
        String q="%"+(search==null?"":search.trim())+"%";
        return db.queryForList("SELECT id,college_name,email,phone,location,website FROM public.colleges WHERE LOWER(college_name) LIKE LOWER(?) OR LOWER(COALESCE(location,'')) LIKE LOWER(?) ORDER BY college_name",q,q);
    }
    @GetMapping("/colleges/{collegeId}") public Map<String,Object> getCollege(@PathVariable UUID collegeId) {
        try { return db.queryForMap("SELECT id,college_name,email,phone,location,website FROM public.colleges WHERE id=?",collegeId); }
        catch(EmptyResultDataAccessException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND,"College not found"); }
    }
    @GetMapping("/courses") public List<Map<String,Object>> courses(@RequestParam(required=false) UUID collegeId,@RequestParam(required=false) String search) {
        String q="%"+(search==null?"":search.trim())+"%";
        if(collegeId!=null) return db.queryForList("SELECT c.id,c.college_id,c.course_name,c.annual_fee,c.minimum_marks,c.created_at,co.college_name FROM public.courses c JOIN public.colleges co ON co.id=c.college_id WHERE c.college_id=? AND LOWER(c.course_name) LIKE LOWER(?) ORDER BY c.course_name",collegeId,q);
        return db.queryForList("SELECT c.id,c.college_id,c.course_name,c.annual_fee,c.minimum_marks,c.created_at,co.college_name FROM public.courses c JOIN public.colleges co ON co.id=c.college_id WHERE LOWER(c.course_name) LIKE LOWER(?) ORDER BY co.college_name,c.course_name",q);
    }
    @PostMapping("/college/courses") public Map<String,Object> addCourse(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); college(id); required(b,"course_name");
        return db.queryForMap("INSERT INTO public.courses(college_id,course_name,annual_fee,minimum_marks) VALUES (?,?,?,?) RETURNING *",id,b.get("course_name"),decimal(b.get("annual_fee")),decimal(b.get("minimum_marks")));
    }
    @DeleteMapping("/college/courses/{courseId}") public ResponseEntity<Void> deleteCourse(@AuthenticationPrincipal Jwt jwt,@PathVariable long courseId) {
        UUID id=uid(jwt); college(id);
        int n=db.update("DELETE FROM public.courses WHERE id=? AND college_id=?",courseId,id);
        if(n==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Course not found");
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/applications") public Map<String,Object> apply(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID sid=uid(jwt); student(sid); required(b,"course_id"); long cid=longValue(b.get("course_id"),"course_id");
        if(db.queryForList("SELECT id FROM public.courses WHERE id=?",cid).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Course not found");
        db.update("INSERT INTO public.applications(student_id,course_id) VALUES (?,?) ON CONFLICT(student_id,course_id) DO NOTHING",sid,cid);
        Long appId=db.queryForObject("SELECT id FROM public.applications WHERE student_id=? AND course_id=?",Long.class,sid,cid);
        return application(appId);
    }
    @GetMapping("/applications") public List<Map<String,Object>> myApplications(@AuthenticationPrincipal Jwt jwt) {
        UUID id=uid(jwt); student(id);
        return db.queryForList("SELECT a.*,c.course_name,c.college_id,co.college_name FROM public.applications a JOIN public.courses c ON c.id=a.course_id JOIN public.colleges co ON co.id=c.college_id WHERE a.student_id=? ORDER BY a.created_at DESC",id);
    }
    @GetMapping("/college/applications") public List<Map<String,Object>> collegeApplications(@AuthenticationPrincipal Jwt jwt) {
        UUID id=uid(jwt); college(id);
        return db.queryForList("SELECT a.*,s.full_name,s.email,c.course_name FROM public.applications a JOIN public.students s ON s.id=a.student_id JOIN public.courses c ON c.id=a.course_id WHERE c.college_id=? ORDER BY a.created_at DESC",id);
    }
    @PatchMapping("/college/applications/{applicationId}/status") public Map<String,Object> updateStatus(@AuthenticationPrincipal Jwt jwt,@PathVariable long applicationId,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); college(id); required(b,"status"); String status=b.get("status").toString();
        if(!List.of("Pending","Under Review","Accepted","Rejected","Waitlisted","Withdrawn").contains(status)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid application status");
        int n=db.update("UPDATE public.applications a SET status=? WHERE a.id=? AND EXISTS (SELECT 1 FROM public.courses c WHERE c.id=a.course_id AND c.college_id=?)",status,applicationId,id);
        if(n==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Application not found");
        return application(applicationId);
    }

    @GetMapping("/marks") public List<Map<String,Object>> marks(@AuthenticationPrincipal Jwt jwt) { UUID id=uid(jwt); student(id); return db.queryForList("SELECT * FROM public.marks WHERE student_id=? ORDER BY created_at DESC",id); }
    @PostMapping("/marks") public Map<String,Object> addMark(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); student(id); required(b,"subject"); required(b,"score"); required(b,"maximum_score");
        BigDecimal score=decimal(b.get("score")), max=decimal(b.get("maximum_score"));
        if(score==null||max==null||score.signum()<0||max.signum()<=0||score.compareTo(max)>0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Score must be between zero and maximum_score");
        return db.queryForMap("INSERT INTO public.marks(student_id,subject,exam_type,score,maximum_score) VALUES (?,?,?,?,?) RETURNING *",id,b.get("subject"),b.get("exam_type"),score,max);
    }

    @GetMapping("/scholarships") public List<Map<String,Object>> scholarships(@RequestParam(required=false) UUID collegeId) {
        if(collegeId!=null) return db.queryForList("SELECT * FROM public.scholarships WHERE college_id=? ORDER BY created_at DESC",collegeId);
        return db.queryForList("SELECT s.*,c.college_name FROM public.scholarships s JOIN public.colleges c ON c.id=s.college_id ORDER BY s.created_at DESC");
    }
    @PostMapping("/college/scholarships") public Map<String,Object> addScholarship(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); college(id); required(b,"scholarship_name");
        return db.queryForMap("INSERT INTO public.scholarships(college_id,scholarship_name,description,amount,eligibility,application_deadline) VALUES (?,?,?,?,?,?) RETURNING *",id,b.get("scholarship_name"),b.get("description"),decimal(b.get("amount")),b.get("eligibility"),b.get("application_deadline"));
    }
    @GetMapping("/notifications") public List<Map<String,Object>> notifications(@AuthenticationPrincipal Jwt jwt) { UUID id=uid(jwt); student(id); return db.queryForList("SELECT * FROM public.notifications WHERE student_id=? ORDER BY created_at DESC",id); }
    @PatchMapping("/notifications/{notificationId}/read") public ResponseEntity<Void> markRead(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID notificationId) { UUID id=uid(jwt); student(id); int n=db.update("UPDATE public.notifications SET is_read=TRUE WHERE id=? AND student_id=?",notificationId,id); if(n==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND); return ResponseEntity.noContent().build(); }
    @GetMapping("/documents") public List<Map<String,Object>> documents(@AuthenticationPrincipal Jwt jwt) { UUID id=uid(jwt); student(id); return db.queryForList("SELECT * FROM public.documents WHERE student_id=? ORDER BY uploaded_at DESC",id); }
    @PostMapping("/documents") public Map<String,Object> addDocument(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) {
        UUID id=uid(jwt); student(id); required(b,"document_name"); required(b,"storage_path"); Long app=b.get("application_id")==null?null:longValue(b.get("application_id"),"application_id");
        if(app!=null && db.queryForList("SELECT id FROM public.applications WHERE id=? AND student_id=?",app,id).isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Application does not belong to this student");
        return db.queryForMap("INSERT INTO public.documents(student_id,application_id,document_name,storage_path) VALUES (?,?,?,?) RETURNING *",id,app,b.get("document_name"),b.get("storage_path"));
    }
    @GetMapping("/saved-colleges") public List<Map<String,Object>> savedColleges(@AuthenticationPrincipal Jwt jwt) { UUID id=uid(jwt); student(id); return db.queryForList("SELECT c.*,sc.saved_at FROM public.saved_colleges sc JOIN public.colleges c ON c.id=sc.college_id WHERE sc.student_id=? ORDER BY sc.saved_at DESC",id); }
    @PostMapping("/saved-colleges/{collegeId}") public ResponseEntity<Void> saveCollege(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID collegeId) { UUID id=uid(jwt); student(id); if(db.queryForList("SELECT id FROM public.colleges WHERE id=?",collegeId).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND); db.update("INSERT INTO public.saved_colleges(student_id,college_id) VALUES (?,?) ON CONFLICT DO NOTHING",id,collegeId); return ResponseEntity.noContent().build(); }
    @DeleteMapping("/saved-colleges/{collegeId}") public ResponseEntity<Void> unsaveCollege(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID collegeId) { UUID id=uid(jwt); student(id); db.update("DELETE FROM public.saved_colleges WHERE student_id=? AND college_id=?",id,collegeId); return ResponseEntity.noContent().build(); }
    @GetMapping("/career-recommendations") public List<Map<String,Object>> recommendations(@AuthenticationPrincipal Jwt jwt) { UUID id=uid(jwt); student(id); return db.queryForList("SELECT * FROM public.career_recommendations WHERE student_id=? ORDER BY created_at DESC",id); }
    @PostMapping("/career-recommendations") public Map<String,Object> addRecommendation(@AuthenticationPrincipal Jwt jwt,@RequestBody Map<String,Object>b) { UUID id=uid(jwt); student(id); required(b,"career_name"); return db.queryForMap("INSERT INTO public.career_recommendations(student_id,career_name,explanation,recommended_course) VALUES (?,?,?,?) RETURNING *",id,b.get("career_name"),b.get("explanation"),b.get("recommended_course")); }
    @GetMapping("/applications/{applicationId}/stages") public List<Map<String,Object>> stages(@AuthenticationPrincipal Jwt jwt,@PathVariable long applicationId) { UUID id=uid(jwt); student(id); if(db.queryForList("SELECT id FROM public.applications WHERE id=? AND student_id=?",applicationId,id).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Application not found"); return db.queryForList("SELECT * FROM public.admission_stages WHERE application_id=? ORDER BY updated_at",applicationId); }
    @PostMapping("/applications/{applicationId}/stages") public Map<String,Object> addStage(@AuthenticationPrincipal Jwt jwt,@PathVariable long applicationId,@RequestBody Map<String,Object>b) { UUID id=uid(jwt); student(id); required(b,"stage_name"); if(db.queryForList("SELECT id FROM public.applications WHERE id=? AND student_id=?",applicationId,id).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Application not found"); return db.queryForMap("INSERT INTO public.admission_stages(application_id,stage_name,stage_status,notes) VALUES (?,?,?,?) ON CONFLICT(application_id,stage_name) DO UPDATE SET stage_status=EXCLUDED.stage_status,notes=EXCLUDED.notes RETURNING *",applicationId,b.get("stage_name"),b.getOrDefault("stage_status","Pending"),b.get("notes")); }
}
