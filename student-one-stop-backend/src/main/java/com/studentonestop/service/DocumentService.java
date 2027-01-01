package com.studentonestop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.studentonestop.service.AiCounsellorService.Attachment;
import com.studentonestop.service.AiCounsellorService.Effort;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Reads uploaded marksheets and certificates, and serves the academic profile the counsellor relies on. */
@Service
public class DocumentService {
    public static final String TENTH = "10th Marksheet", TWELFTH = "12th Marksheet", PREDICTED = "Predicted 12th Marks", CERTIFICATE = "Certificate";
    private static final int MAX_BYTES = 10 * 1024 * 1024, MAX_PAGES = 10, MAX_CERTIFICATES = 15, MAX_PIXELS = 50_000_000, MAX_SIDE = 2000, MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    private static final List<String> CATEGORIES = List.of("Olympiad","Academic","Sports","Music","Dance","Art","Technology","Leadership","Other");
    private static final Map<String,Object> MARKSHEET_SCHEMA = JsonSchema.object(
        "is_marksheet", JsonSchema.bool(),
        "exam_level", JsonSchema.oneOf(List.of("10th","12th","Other")),
        "student_name", JsonSchema.nullable("string"),
        "board", JsonSchema.nullable("string"),
        "passing_year", JsonSchema.nullable("string"),
        "overall_percentage", JsonSchema.nullable("number"),
        "subjects", JsonSchema.array(JsonSchema.object("subject",JsonSchema.string(),"score",JsonSchema.number(),"maximum_score",JsonSchema.number())));
    private static final Map<String,Object> CERTIFICATE_SCHEMA = JsonSchema.object(
        "is_certificate", JsonSchema.bool(),
        "student_name", JsonSchema.nullable("string"),
        "achievements", JsonSchema.array(JsonSchema.object("title",JsonSchema.string(),"category",JsonSchema.oneOf(CATEGORIES),
            "achievement_level",JsonSchema.nullable("string"),"result",JsonSchema.nullable("string"),"achieved_year",JsonSchema.nullable("string"))));

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final AiCounsellorService ai;
    public DocumentService(JdbcTemplate db, TransactionTemplate tx, AiCounsellorService ai) { this.db = db; this.tx = tx; this.ai = ai; }

    public Map<String,Object> upload(UUID studentId, String type, String fileName, byte[] bytes) {
        if (!List.of(TENTH,TWELFTH,CERTIFICATE).contains(type)) throw bad("document_type must be '10th Marksheet', '12th Marksheet' or 'Certificate'");
        if (bytes.length == 0) throw bad("The file is empty");
        if (bytes.length > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Files can be at most 10 MB");
        if (CERTIFICATE.equals(type) && count("SELECT COUNT(*) FROM public.documents WHERE student_id=? AND document_type=?",studentId,type) >= MAX_CERTIFICATES)
            throw bad("You can upload at most " + MAX_CERTIFICATES + " certificates");
        Attachment content = read(type, bytes);
        String name = fileName == null || fileName.isBlank() ? type : fileName.replaceAll("[\\\\/\\p{Cntrl}]","_");
        if (CERTIFICATE.equals(type)) saveCertificate(studentId, name, bytes, content);
        else saveMarksheet(studentId, type, name, bytes, content);
        return onboarding(studentId);
    }

    public void deleteCertificate(UUID studentId, UUID documentId) {
        if (db.update("DELETE FROM public.documents WHERE id=? AND student_id=? AND document_type=?",documentId,studentId,CERTIFICATE) == 0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Certificate not found. Marksheets can be replaced but not deleted.");
    }

    // ---------- Onboarding, one step after another ----------

    private record Answers(Boolean published, boolean predictedAnswered, String stream, List<String> extras, boolean examsAnswered) {}
    private Answers answers(UUID studentId) {
        var found = db.query("SELECT twelfth_published,predicted_answered,stream,ARRAY(SELECT jsonb_array_elements_text(subjects)),exams_answered FROM public.student_onboarding WHERE student_id=?",
            (rs, n) -> new Answers((Boolean) rs.getObject(1),rs.getBoolean(2),rs.getString(3),List.of((String[]) rs.getArray(4).getArray()),rs.getBoolean(5)),studentId);
        return found.isEmpty() ? new Answers(null, false, null, List.of(), false) : found.get(0);
    }
    private void answer(UUID studentId, String column, Object value) { // column is always one of our own names
        db.update("INSERT INTO public.student_onboarding(student_id," + column + ") VALUES (?,?) ON CONFLICT(student_id) DO UPDATE SET " + column + "=EXCLUDED." + column + ",updated_at=NOW()",studentId,value);
    }

    /** What the student has told us so far, and the step that comes next. */
    public Map<String,Object> onboarding(UUID studentId) {
        List<Map<String,Object>> records = db.queryForList("SELECT exam_type,name_on_document,board,passing_year,stream,overall_percentage FROM public.academic_records WHERE student_id=? ORDER BY exam_type",studentId);
        boolean tenth = records.stream().anyMatch(r -> "10th Board".equals(r.get("exam_type"))), twelfth = records.stream().anyMatch(r -> "12th Board".equals(r.get("exam_type")));
        Answers a = answers(studentId);
        Boolean published = twelfth ? Boolean.TRUE : a.published();
        String next = !tenth ? "tenth" : published == null ? "published" : published && !twelfth ? "twelfth" : !published && !a.predictedAnswered() ? "predicted" : a.stream() == null ? "stream" : !a.examsAnswered() ? "exams" : "ai_counsellor";
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("complete", "ai_counsellor".equals(next));
        out.put("next_step", next);
        out.put("twelfth_published", published);
        out.put("stream", a.stream());
        out.put("extra_subjects", a.extras());
        out.put("suggested_stream", StreamRules.option(sheetSubjects(studentId)));
        out.put("stream_options", StreamRules.STREAMS.keySet());
        out.put("extra_subject_options", StreamRules.EXTRA_SUBJECTS);
        out.put("academic_records", records);
        out.put("marks", marks(studentId));
        out.put("achievements", achievements(studentId));
        out.put("documents", db.queryForList("SELECT id,document_name,document_type,extraction_status,verification_status,uploaded_at FROM public.documents WHERE student_id=? AND document_type IS NOT NULL ORDER BY uploaded_at",studentId));
        return out;
    }

    public Map<String,Object> published(UUID studentId, boolean published) {
        if (!published && !sheetSubjects(studentId).isEmpty()) throw bad("You have already added your 12th marks, so choose Yes");
        answer(studentId, "twelfth_published", published);
        return onboarding(studentId);
    }

    /** Marks typed in by hand. Predicted marks may be skipped, or given as one overall percentage. */
    public Map<String,Object> enterMarks(UUID studentId, String type, List<Map<String,Object>> subjects, Object overall) {
        if (!List.of(TENTH,TWELFTH,PREDICTED).contains(type)) throw bad("document_type must be '10th Marksheet', '12th Marksheet' or 'Predicted 12th Marks'");
        boolean predicted = PREDICTED.equals(type);
        if (predicted && !sheetSubjects(studentId).isEmpty()) throw bad("You have already added your 12th marks");
        List<Object[]> marks = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO, most = BigDecimal.ZERO;
        if (subjects.size() > 15) throw bad("Enter at most 15 subjects");
        for (Map<String,Object> s : subjects) {
            String subject = s.get("subject") == null ? "" : s.get("subject").toString().trim();
            BigDecimal score = number(s.get("score")), max = number(s.get("maximum_score"));
            if (subject.isEmpty() && score == null) continue;
            if (subject.isEmpty() || subject.length() > 100 || score == null || max == null) throw bad("Give each subject a name, your marks and the maximum marks");
            if (score.signum() < 0 || max.signum() <= 0 || max.compareTo(new BigDecimal(1000)) > 0 || score.compareTo(max) > 0) throw bad("Check your marks in " + subject);
            if (marks.stream().anyMatch(m -> subject.equalsIgnoreCase((String) m[0]))) throw bad(subject + " is entered twice");
            marks.add(new Object[]{subject, score, max});
            total = total.add(score); most = most.add(max);
        }
        BigDecimal percentage = number(overall);
        if (percentage != null && (percentage.signum() < 0 || percentage.compareTo(new BigDecimal(100)) > 0)) throw bad("The percentage must be between 0 and 100");
        if (marks.size() < 3 && !(predicted && (percentage != null || marks.isEmpty()))) throw bad("Enter at least 3 subjects");
        BigDecimal known = percentage != null || marks.isEmpty() ? percentage : total.multiply(new BigDecimal(100)).divide(most, 2, java.math.RoundingMode.HALF_UP);
        tx.executeWithoutResult(t -> {
            if (predicted) {
                answer(studentId, "predicted_answered", true);
                db.update("DELETE FROM public.documents WHERE student_id=? AND document_type=?",studentId,PREDICTED);
                if (known == null) return; // skipped
            }
            store(studentId, type, "Entered by you", null, marks, null, null, null, known);
        });
        return onboarding(studentId);
    }

    public Map<String,Object> chooseStream(UUID studentId, String option, List<String> extras) {
        if (!StreamRules.STREAMS.containsKey(option)) throw bad("Choose your stream from the list");
        if (!StreamRules.EXTRA_SUBJECTS.containsAll(extras)) throw bad("Choose your other subjects from the list");
        String onSheet = StreamRules.option(sheetSubjects(studentId));
        if (onSheet != null && !onSheet.equals(option) && !("PCMB".equals(onSheet) && option.startsWith("PC")))
            throw bad("Your 12th marks are for " + onSheet + ". Choose that stream, or go back and correct your 12th marks.");
        String before = answers(studentId).stream() == null ? null : stream(studentId);
        tx.executeWithoutResult(t -> {
            db.update("INSERT INTO public.student_onboarding(student_id,stream,subjects) VALUES (?,?,to_jsonb(?::text[])) ON CONFLICT(student_id) DO UPDATE SET stream=EXCLUDED.stream,subjects=EXCLUDED.subjects,updated_at=NOW()",studentId,option,"{" + String.join(",",extras.stream().map(x -> "\"" + x + "\"").toList()) + "}");
            if (before != null && !before.equals(stream(studentId))) streamChanged(studentId);
        });
        return onboarding(studentId);
    }

    public void requireComplete(UUID studentId) {
        if (!Boolean.TRUE.equals(onboarding(studentId).get("complete")))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Finish the steps on the Documents page before meeting the counsellor");
    }

    /** The facts given to the AI. Contact details and names are deliberately left out. */
    public Map<String,Object> facts(UUID studentId) {
        Map<String,Object> facts = new LinkedHashMap<>();
        Answers a = answers(studentId);
        boolean out = !sheetSubjects(studentId).isEmpty();
        facts.put("stream", stream(studentId));
        if (!a.extras().isEmpty()) facts.put("other_12th_subjects", a.extras());
        facts.put("twelfth_result", out ? "Published" : "Not published yet. Marks marked 12th Predicted are only the student's own forecast.");
        facts.put("results", db.queryForList("SELECT exam_type,board,passing_year,overall_percentage FROM public.academic_records WHERE student_id=? ORDER BY exam_type",studentId));
        facts.put("marks", marks(studentId));
        facts.put("achievements", achievements(studentId));
        facts.put("entrance_exams", db.queryForList("SELECT exam_name,result_status,score,maximum_score,exam_rank FROM public.student_exams WHERE student_id=? ORDER BY exam_name",studentId));
        return facts;
    }

    /** The 12th subjects that decide which degrees are open: from the marks when they settle the stream, otherwise from the student's answer too. */
    public List<String> twelfthSubjects(UUID studentId) {
        List<String> sheet = sheetSubjects(studentId);
        if (StreamRules.option(sheet) != null) return sheet;
        Answers a = answers(studentId);
        List<String> all = new ArrayList<>(sheet);
        if (a.stream() != null) all.addAll(StreamRules.STREAMS.getOrDefault(a.stream(), List.of()));
        all.addAll(a.extras());
        return all;
    }
    private List<String> sheetSubjects(UUID studentId) {
        return db.queryForList("SELECT subject FROM public.marks WHERE student_id=? AND exam_type='12th Board' AND document_id IS NOT NULL",String.class,studentId);
    }
    public List<Map<String,Object>> marks(UUID studentId) {
        return db.queryForList("SELECT subject,exam_type,score,maximum_score FROM public.marks WHERE student_id=? AND document_id IS NOT NULL ORDER BY exam_type DESC,id",studentId);
    }
    public List<Map<String,Object>> achievements(UUID studentId) {
        return db.queryForList("SELECT title,category,achievement_level,result,achieved_year FROM public.achievements WHERE student_id=? ORDER BY created_at",studentId);
    }
    public String stream(UUID studentId) { return StreamRules.stream(twelfthSubjects(studentId)); }

    private void saveMarksheet(UUID studentId, String type, String name, byte[] bytes, Attachment content) {
        JsonNode read = ai.ask(Effort.MEDIUM, "Read this school board marksheet and copy out what it says. Set is_marksheet to false if it is anything else, or is blank or a sample. " +
            "Write subject names in full (Physics, not PHY). Add theory and practical marks of one subject together. If only grade points are printed, use the grade point with maximum_score 10. " +
            "Leave out subjects with no number. Do not guess: use null for anything that is not printed.",
            Map.of("document","attached above"), content, MARKSHEET_SCHEMA);
        String level = TENTH.equals(type) ? "10th" : "12th";
        if (!read.path("is_marksheet").asBoolean()) throw unreadable("This file does not look like a school marksheet. Upload your " + level + " marksheet as a PDF.");
        if (!level.equals(read.path("exam_level").asText())) throw unreadable("This does not look like a " + level + " marksheet. Check that you picked the right file.");
        List<Object[]> marks = new ArrayList<>();
        for (JsonNode s : read.path("subjects")) {
            BigDecimal score = s.path("score").decimalValue(), max = s.path("maximum_score").decimalValue();
            String subject = s.path("subject").asText("").trim();
            if (subject.isEmpty() || score.signum() < 0 || max.signum() <= 0 || score.compareTo(max) > 0) continue;
            marks.add(new Object[]{subject, score, max});
        }
        if (marks.size() < 3) throw unreadable("We could not read the marks in this file. Upload a clearer copy.");
        store(studentId, type, name, bytes, marks, text(read,"student_name"), text(read,"board"), text(read,"passing_year"), percentage(read.path("overall_percentage")));
    }

    /** Replaces the student's marks of this kind. bytes is null when they were typed in. */
    private void store(UUID studentId, String type, String name, byte[] bytes, List<Object[]> marks, String nameOnDocument, String board, String year, BigDecimal percentage) {
        boolean twelfth = TWELFTH.equals(type);
        String exam = TENTH.equals(type) ? "10th Board" : twelfth ? "12th Board" : "12th Predicted";
        List<String> subjects = marks.stream().map(m -> (String) m[0]).toList();
        tx.executeWithoutResult(t -> {
            db.queryForList("SELECT id FROM public.students WHERE id=? FOR UPDATE",studentId);
            boolean known = twelfth && !twelfthSubjects(studentId).isEmpty();
            String before = known ? stream(studentId) : null;
            db.update("DELETE FROM public.documents WHERE student_id=? AND document_type=?",studentId,type);
            if (twelfth) db.update("DELETE FROM public.documents WHERE student_id=? AND document_type=?",studentId,PREDICTED); // the real marks replace the forecast
            UUID documentId = saveDocument(studentId, type, name, bytes);
            db.update("INSERT INTO public.academic_records(student_id,document_id,exam_type,name_on_document,board,passing_year,stream,overall_percentage) VALUES (?,?,?,?,?,?,?,?)",
                studentId,documentId,exam,nameOnDocument,board,year,twelfth ? StreamRules.stream(subjects) : null,percentage);
            for (Object[] m : marks) db.update("INSERT INTO public.marks(student_id,subject,exam_type,score,maximum_score,document_id) VALUES (?,?,?,?,?,?)",studentId,m[0],exam,m[1],m[2],documentId);
            if (!twelfth) return;
            answer(studentId, "twelfth_published", true);
            if (known && !before.equals(stream(studentId))) {
                streamChanged(studentId);
                if (answers(studentId).stream() != null && StreamRules.option(subjects) != null) answer(studentId, "stream", StreamRules.option(subjects));
            }
        });
    }

    /** Degrees suggested for another stream must not survive a corrected 12th marksheet. */
    private void streamChanged(UUID studentId) {
        if (count("SELECT COUNT(*) FROM public.college_lists WHERE student_id=?",studentId) > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Your college list is based on another stream, so the stream cannot change now");
        db.update("UPDATE public.counsellor_sessions SET status='Abandoned',updated_at=NOW() WHERE student_id=? AND status='Active'",studentId);
    }

    private void saveCertificate(UUID studentId, String name, byte[] bytes, Attachment content) {
        JsonNode read = ai.ask(Effort.MEDIUM, "Read this certificate or proof of achievement (olympiad, sport, music, dance or another skill) and copy out what it says. " +
            "Set is_certificate to false if it is anything else, or is blank or a sample. Do not guess: use null for anything that is not printed.",
            Map.of("document","attached above"), content, CERTIFICATE_SCHEMA);
        if (!read.path("is_certificate").asBoolean() || read.path("achievements").isEmpty()) throw unreadable("We could not find an achievement in this file. Upload a certificate or proof of achievement.");
        tx.executeWithoutResult(t -> {
            UUID documentId = saveDocument(studentId, CERTIFICATE, name, bytes);
            for (JsonNode a : read.path("achievements"))
                db.update("INSERT INTO public.achievements(student_id,document_id,title,category,achievement_level,result,achieved_year) VALUES (?,?,?,?,?,?,?)",
                    studentId,documentId,a.path("title").asText(),CATEGORIES.contains(a.path("category").asText()) ? a.path("category").asText() : "Other",text(a,"achievement_level"),text(a,"result"),text(a,"achieved_year"));
        });
    }

    private UUID saveDocument(UUID studentId, String type, String name, byte[] bytes) {
        UUID id = UUID.randomUUID();
        db.update("INSERT INTO public.documents(id,student_id,document_name,storage_path,document_type,extraction_status) VALUES (?,?,?,?,?,?)",id,studentId,name,"document_files/" + id,type,bytes == null ? "Entered by student" : "Extracted");
        if (bytes == null) return id;
        String contentType = bytes[0] == '%' ? "application/pdf" : (bytes[0] & 0xFF) == 0xFF ? "image/jpeg" : "image/png";
        db.update("INSERT INTO public.document_files(document_id,content_type,content) VALUES (?,?,?)",id,contentType,bytes);
        return id;
    }

    private static Attachment read(String type, byte[] bytes) {
        if (startsWith(bytes,'%','P','D','F')) { checkPdf(bytes); return new Attachment("application/pdf",bytes); }
        if (!CERTIFICATE.equals(type)) throw bad("Marksheets must be PDF files");
        if (startsWith(bytes,0xFF,0xD8,0xFF)) return photo("image/jpeg",bytes);
        if (startsWith(bytes,0x89,'P','N','G')) return photo("image/png",bytes);
        throw bad("Certificates must be PDF, JPG or PNG files");
    }

    private static void checkPdf(byte[] bytes) {
        int pages;
        try (PDDocument pdf = Loader.loadPDF(bytes)) { pages = pdf.getNumberOfPages(); }
        catch (InvalidPasswordException e) { throw unreadable("This PDF is password protected. Remove the password and upload it again."); }
        catch (Exception e) { throw unreadable("This PDF could not be opened. Upload it again or try another copy."); }
        if (pages == 0 || pages > MAX_PAGES) throw bad("The PDF must have between 1 and " + MAX_PAGES + " pages");
    }

    /** Large phone photos are shrunk before they go to Gemini, which limits the size of an image. The original is what we store. */
    private static Attachment photo(String contentType, byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader reader = ImageIO.getImageReaders(in).next();
            reader.setInput(in);
            int width = reader.getWidth(0), height = reader.getHeight(0), longest = Math.max(width, height);
            if ((long) width * height > MAX_PIXELS) throw bad("This image is too large. Upload a smaller copy.");
            if (longest <= MAX_SIDE && bytes.length <= MAX_IMAGE_BYTES) return new Attachment(contentType, bytes);
            double scale = Math.min(1, (double) MAX_SIDE / longest);
            BufferedImage small = new BufferedImage(Math.max(1,(int) (width * scale)), Math.max(1,(int) (height * scale)), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = small.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, small.getWidth(), small.getHeight());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(reader.read(0), 0, 0, small.getWidth(), small.getHeight(), null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(small, "jpg", out);
            return new Attachment("image/jpeg", out.toByteArray());
        } catch (ResponseStatusException e) { throw e; }
          catch (Exception e) { throw unreadable("This image could not be opened. Upload it again or try another copy."); }
    }

    private static BigDecimal number(Object value) {
        try { return value == null || value.toString().isBlank() ? null : new BigDecimal(value.toString().trim()); }
        catch (NumberFormatException e) { throw bad("Enter marks as numbers"); }
    }
    private long count(String sql, Object... args) { return db.queryForObject(sql, Long.class, args); }
    private static BigDecimal percentage(JsonNode n) {
        if (!n.isNumber() || n.asDouble() < 0 || n.asDouble() > 100) return null;
        return n.decimalValue();
    }
    static String text(JsonNode node, String field) {
        String value = node.path(field).isNull() ? "" : node.path(field).asText("").trim();
        return value.isEmpty() ? null : value;
    }
    private static boolean startsWith(byte[] bytes, int... expected) {
        if (bytes.length < expected.length) return false;
        for (int i = 0; i < expected.length; i++) if ((bytes[i] & 0xFF) != expected[i]) return false;
        return true;
    }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private static ResponseStatusException unreadable(String message) { return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,message); }
}
