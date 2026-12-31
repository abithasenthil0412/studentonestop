package com.studentonestop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** The counsellor conversation: a session moves through fixed stages, and each reply decides the next one. */
@Service
public class CounsellorSessionService {
    static final List<String> INTEREST_OPTIONS = List.of("I know what I'm interested in","I like several things and can't pick one","I'm honestly not sure yet");
    static final List<String> SKILL_OPTIONS = List.of("I know what I'm good at","I'm good at a few things and can't pick one","I'm still figuring that out");
    static final String NOT_SATISFIED = "These don't feel right";
    private static final int MIN_QUESTIONS = 3, MAX_QUESTIONS = 6, MIN_DEGREES = 3, MAX_DEGREES = 6, MAX_MESSAGE = 2000;
    private static final Map<String,Object> QUESTION_SCHEMA = JsonSchema.object("ready_to_suggest",JsonSchema.bool(),"question",JsonSchema.string(),"options",JsonSchema.array(JsonSchema.string()));
    private static final Map<String,Object> DEGREES_SCHEMA = JsonSchema.object("degrees",JsonSchema.array(JsonSchema.object(
        "degree_name",JsonSchema.string(),"required_subjects",JsonSchema.array(JsonSchema.oneOf(StreamRules.REQUIREMENTS)),
        "about",JsonSchema.string(),"suitability",JsonSchema.string(),"future_relevance",JsonSchema.string(),"job_market",JsonSchema.string())));

    /** The opening greets the student by name, and names are not sent to the AI. */
    private static final String WITHOUT_NAME = "CASE WHEN sender='Counsellor' AND stage='Interest' THEN 'What do you find yourself drawn to in your free time?' ELSE message END";
    private static final int ASK_SEARCHES = 5;
    private static final Map<String,Object> ASK_SCHEMA = JsonSchema.object("answer",JsonSchema.string(),"chance",JsonSchema.oneOf(List.of("Strong","Realistic","Borderline","Unlikely","Cannot say","Not about chances")),"about_demo_college",JsonSchema.bool(),
        "cutoffs",JsonSchema.array(JsonSchema.object("college",JsonSchema.string(),"exam",JsonSchema.string(),"year",JsonSchema.string(),"category",JsonSchema.string(),"cutoff",JsonSchema.string(),"source_url",JsonSchema.string())),
        "next_steps",JsonSchema.array(JsonSchema.string()));

    @Value("${app.counsellor.max-degree-regenerations:4}") private int maxRegenerations;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final AiCounsellorService ai;
    private final DocumentService documents;
    private final CollegeListService colleges;
    private final AdmissionsService admissions;
    private final ObjectMapper mapper = new ObjectMapper();
    public CounsellorSessionService(JdbcTemplate db, TransactionTemplate tx, AiCounsellorService ai, DocumentService documents, CollegeListService colleges, AdmissionsService admissions) {
        this.db = db; this.tx = tx; this.ai = ai; this.documents = documents; this.colleges = colleges; this.admissions = admissions;
    }

    // ---------- Starting and reading a session ----------

    /** Starts the first session, or returns the one already in progress. */
    public Map<String,Object> start(UUID studentId) {
        documents.requireComplete(studentId);
        if (active(studentId) != null) return current(studentId);
        if (colleges.exists(studentId)) throw conflict("You already have a college list. Use Change List to work on it with the counsellor.");
        open(studentId, "Discovery", "Interest", welcome(studentId), INTEREST_OPTIONS);
        return current(studentId);
    }

    /** Opens with something real from the marksheet, so that it does not read like a form. */
    private String welcome(UUID studentId) {
        String name = db.queryForObject("SELECT full_name FROM public.students WHERE id=?",String.class,studentId).trim().split("\\s+")[0];
        var best = db.queryForList("SELECT subject,score,maximum_score,exam_type FROM public.marks WHERE student_id=? AND exam_type IN ('10th Board','12th Board') AND document_id IS NOT NULL ORDER BY exam_type DESC,score/maximum_score DESC,id LIMIT 1",studentId);
        String noticed = best.isEmpty() ? "" : " Your " + AdmissionRules.plain((java.math.BigDecimal) best.get(0).get("score")) + " out of " + AdmissionRules.plain((java.math.BigDecimal) best.get(0).get("maximum_score")) + " in " + ("10th Board".equals(best.get(0).get("exam_type")) ? "Class 10 " : "") + best.get(0).get("subject") + " caught my eye.";
        return "Hi " + name + ", it's good to meet you. I've had a look through your marks." + noticed + "\n\nMarks only tell me part of the story, though, so I'd like to hear about you. When you have free time, what do you find yourself drawn to? Tell me in your own words, or pick whichever sounds most like you. There's no wrong answer.";
    }

    /** "Change List": sends the student back to the counsellor, if the limit allows it. */
    public Map<String,Object> startChange(UUID studentId) {
        if (!colleges.exists(studentId)) throw conflict("You do not have a college list yet");
        colleges.requireChangeAllowed(studentId);
        if (active(studentId) == null)
            open(studentId, "Change List", "Change Reason", "Of course, let's take another look at your list. What isn't working for you? It could be the fees, the distance, the type of college, or one or two colleges you just don't like.", null);
        return current(studentId);
    }

    private void open(UUID studentId, String type, String stage, String message, List<String> options) {
        try {
            tx.executeWithoutResult(t -> {
                UUID id = db.queryForObject("INSERT INTO public.counsellor_sessions(student_id,session_type,stage) VALUES (?,?,?) RETURNING id",UUID.class,studentId,type,stage);
                say(id, stage, message, options);
            });
        } catch (DuplicateKeyException e) { /* a second click opened the session first: use that one */ }
    }

    public Map<String,Object> current(UUID studentId) {
        var found = db.queryForList("SELECT * FROM public.counsellor_sessions WHERE student_id=? AND status<>'Abandoned' ORDER BY (status='Active') DESC,created_at DESC LIMIT 1",studentId);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"No counsellor session yet");
        Map<String,Object> s = found.get(0);
        UUID id = (UUID) s.get("id");
        String stage = (String) s.get("stage");
        List<Map<String,Object>> messages = db.queryForList("SELECT id,sender,message,options::text AS options,details::text AS details,created_at FROM public.counsellor_messages WHERE session_id=? ORDER BY id",id);
        for (var m : messages) {
            m.put("options", options((String) m.get("options")));
            try { m.put("details", m.get("details") == null ? null : mapper.readTree((String) m.get("details"))); } catch (Exception e) { m.put("details", null); }
        }
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("session_id", id);
        out.put("session_type", s.get("session_type"));
        out.put("status", s.get("status"));
        out.put("stage", stage);
        out.put("input", switch (stage) {
            case "Interest", "Skill", "Questions" -> "options_or_text";
            case "Degrees" -> "select_degrees";
            case "Preferences" -> "preferences_form";
            case "Completed" -> "ask";
            default -> "text";
        });
        out.put("messages", messages);
        out.put("degrees", degrees(id));
        out.put("degrees_to_select", 3);
        out.put("regenerations_used", s.get("regeneration_count"));
        out.put("regenerations_left", Math.max(0, maxRegenerations - (Integer) s.get("regeneration_count")));
        out.put("next_step", "Completed".equals(stage) ? "college_list" : "ai_counsellor");
        return out;
    }

    private List<Map<String,Object>> degrees(UUID sessionId) {
        return db.queryForList("SELECT id,degree_name,list_number,is_selected,list_number=(SELECT MAX(list_number) FROM public.degree_suggestions WHERE session_id=?) AS is_latest FROM public.degree_suggestions WHERE session_id=? ORDER BY list_number DESC,display_order",sessionId,sessionId);
    }

    public Map<String,Object> degree(UUID studentId, UUID degreeId) {
        var found = db.queryForList("SELECT id,degree_name,about,suitability,future_relevance,job_market,is_selected FROM public.degree_suggestions WHERE id=? AND student_id=?",degreeId,studentId);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Degree not found");
        Map<String,Object> degree = found.get(0);
        // The real records go beside the AI's explanation, so the student can check what it refers to.
        degree.put("based_on", Map.of("marks",documents.marks(studentId),"achievements",documents.achievements(studentId)));
        return degree;
    }

    // ---------- Replying ----------

    public Map<String,Object> reply(UUID studentId, String rawMessage) {
        String message = rawMessage.trim();
        if (message.length() > MAX_MESSAGE) throw bad("Please keep your message under " + MAX_MESSAGE + " characters");
        return exclusively(studentId, s -> {
            switch (s.stage()) {
                case "Interest" -> {
                    String reaction = switch (INTEREST_OPTIONS.indexOf(message)) {
                        case 0 -> "That's a great place to start from, and I'll ask you more about it in a moment.";
                        case 1 -> "That's a nice problem to have. Plenty of good careers sit right where two interests meet.";
                        case 2 -> "That's completely fine. Most people your age aren't sure, and working it out together is what I'm here for.";
                        default -> "Thank you for telling me that. It helps me picture what you enjoy.";
                    };
                    save(s, message, "Skill", reaction + "\n\nNow think about the things that come easily to you, in class or outside it. What would a friend or a teacher say you're good at?", SKILL_OPTIONS,
                        () -> db.update("UPDATE public.counsellor_sessions SET interest_answer=? WHERE id=?",message,s.id()));
                }
                case "Skill" -> skill(studentId, s, message);
                case "Details" -> {
                    if (message.length() < 3) throw bad("Tell me a little about your interests and skills");
                    suggest(studentId, s, message, false);
                }
                case "Questions" -> question(studentId, s, message);
                case "Exams" -> suggest(studentId, s, message, false); // a chat from before the exams moved to the first steps
                case "Degrees" -> {
                    if (!message.equalsIgnoreCase(NOT_SATISFIED))
                        save(s, message, "Degrees", "Have a look inside any degree to see why I picked it for you, then choose the 3 you like most. If the list feels off, just tap \"" + NOT_SATISFIED + "\" and we'll rethink it.", List.of(NOT_SATISFIED), null);
                    else if (s.regenerations() >= maxRegenerations)
                        save(s, message, "Degrees", "You have used all " + maxRegenerations + " new lists. Please select 3 degrees from any of the lists we made together.", null, null);
                    else save(s, message, "Feedback", "No problem, I'd rather we get this right. What feels off about them, and what would you like to see more of?", null, null);
                }
                case "Feedback" -> {
                    if (message.length() < 3) throw bad("Tell me why these degrees don't suit you");
                    suggest(studentId, s, message, true);
                }
                case "Preferences" -> throw conflict("Fill in your college preferences to continue");
                case "Change Reason" -> {
                    if (message.length() < 3) throw bad("Tell me what doesn't work for you in the current list");
                    colleges.change(studentId, s.id(), message, answer -> finish(s, message, answer));
                }
                default -> throw conflict("This session is finished");
            }
        });
    }

    private void skill(UUID studentId, Session s, String message) {
        Runnable saveSkill = () -> db.update("UPDATE public.counsellor_sessions SET skill_answer=? WHERE id=?",message,s.id());
        if (INTEREST_OPTIONS.get(0).equals(s.interest()) && SKILL_OPTIONS.get(0).equals(message)) {
            save(s, message, "Details", "You know yourself well, and that makes this easier. So tell me: what are you into, and what are you good at? Write as much as you like, and I'll put it together with your marks and certificates.", null, saveSkill);
            return;
        }
        JsonNode next = nextQuestion(studentId, s, message, 0);
        save(s, message, "Questions", next.path("question").asText(), list(next.path("options")), saveSkill);
    }

    private void question(UUID studentId, Session s, String message) {
        int asked = db.queryForObject("SELECT COUNT(*) FROM public.counsellor_messages WHERE session_id=? AND sender='Counsellor' AND stage='Questions'",Integer.class,s.id());
        JsonNode next = asked >= MAX_QUESTIONS ? null : nextQuestion(studentId, s, message, asked);
        if (next == null || (asked >= MIN_QUESTIONS && next.path("ready_to_suggest").asBoolean())) suggest(studentId, s, message, false);
        else save(s, message, "Questions", next.path("question").asText(), list(next.path("options")), null);
    }

    private JsonNode nextQuestion(UUID studentId, Session s, String latest, int asked) {
        JsonNode next = ai.ask(AiCounsellorService.Effort.LOW, "Write the counsellor's next message in this chat. First react to what the student just said, in one short sentence that shows you listened. Then ask ONE short follow-up question that helps you understand their strengths and what they enjoy, so that you can suggest degrees later. " +
            "Sound like a kind person talking, not a questionnaire: ask about real moments, such as a project, a class or a weekend. Put both sentences in question. " +
            "Build on their marks, their achievements and their earlier answers, and do not repeat a question. If they said they know their interest or skill, or have several, ask what they are early on. " +
            "Offer 3 or 4 short options, written the way a student would say them. Do not name or recommend degrees yet. You have asked " + asked + " questions; ask at least " + MIN_QUESTIONS + " and at most " + MAX_QUESTIONS +
            ". Set ready_to_suggest to true only when you know enough to suggest degrees; still write a question.",
            data(studentId, s, latest), QUESTION_SCHEMA);
        if (next.path("question").asText("").isBlank()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"The counsellor could not complete that answer. Please try again.");
        return next;
    }

    // ---------- Degrees ----------

    private void suggest(UUID studentId, Session s, String message, boolean regeneration) {
        List<String> subjects = documents.twelfthSubjects(studentId);
        List<String> earlier = db.queryForList("SELECT degree_name FROM public.degree_suggestions WHERE session_id=?",String.class,s.id());
        Set<String> seen = new HashSet<>();
        earlier.forEach(d -> seen.add(key(d)));
        List<JsonNode> accepted = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        for (int attempt = 0; attempt < 2 && accepted.size() < MAX_DEGREES - 1; attempt++) {
            JsonNode answer = ai.ask(AiCounsellorService.Effort.MEDIUM, "Suggest 8 different undergraduate degrees available in India for this student, best fit first. " +
                "STRICT RULE: suggest only degrees that the student's 12th stream and subjects make them eligible for. For example, never suggest engineering to a commerce student. " +
                "required_subjects lists the 12th subjects that the degree normally requires; leave it empty if any stream is accepted. " +
                "degree_name is the name alone, such as \"B.Com (Hons)\". about: 2 or 3 sentences. suitability: 3 to 5 sentences to the student that quote their actual marks by subject (if the 12th result is not published, use their Class 10 marks, and call any 12th marks predicted), their achievements if any, and their answers. Keep entrance_exams in mind: do not lean on a degree whose usual exam they are not taking when a similar one is open to them. " +
                "future_relevance: 2 or 3 sentences. job_market: 2 or 3 sentences on roles and demand in India, with no invented statistics. " +
                "Do not repeat these degrees: " + ai.json(earlier) + ". These were rejected as ineligible: " + ai.json(refused) + "." +
                (regeneration ? " The student was not satisfied with the last list. Their latest message says why; reassess them and let it shape the new list." : ""),
                data(studentId, s, message), DEGREES_SCHEMA);
            for (JsonNode d : answer.path("degrees")) {
                String name = d.path("degree_name").asText("").trim();
                if (name.isEmpty() || accepted.size() == MAX_DEGREES || seen.contains(key(name))) continue;
                if (!StreamRules.allows(subjects, name, list(d.path("required_subjects")))) { refused.add(name); continue; }
                seen.add(key(name));
                accepted.add(d);
            }
        }
        if (accepted.size() < MIN_DEGREES) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"The counsellor could not find enough degrees that fit your stream. Please try again.");
        int left = maxRegenerations - s.regenerations() - (regeneration ? 1 : 0);
        String text = (regeneration ? "Thanks, that really helps. Here's a fresh set based on what you told me." : "I've thought about everything you told me, and these are the degrees I'd look at in your place.") + " Open each one to see why I think it suits you, then pick the 3 you like most." +
            (left > 0 ? " If they don't feel right, tell me and I'll rethink them. I can do that " + left + " more " + (left == 1 ? "time." : "times.") : " This is the last list I can make, but you can also pick from the earlier ones.");
        save(s, message, "Degrees", text, left > 0 ? List.of(NOT_SATISFIED) : null, () -> {
            if (regeneration) db.update("UPDATE public.counsellor_sessions SET regeneration_count=regeneration_count+1 WHERE id=?",s.id());
            int listNumber = db.queryForObject("SELECT COALESCE(MAX(list_number),0)+1 FROM public.degree_suggestions WHERE session_id=?",Integer.class,s.id());
            for (int i = 0; i < accepted.size(); i++) {
                JsonNode d = accepted.get(i);
                db.update("INSERT INTO public.degree_suggestions(session_id,student_id,list_number,display_order,degree_name,about,suitability,future_relevance,job_market) VALUES (?,?,?,?,?,?,?,?,?)",
                    s.id(),studentId,listNumber,i + 1,d.path("degree_name").asText().trim(),d.path("about").asText(),d.path("suitability").asText(),d.path("future_relevance").asText(),d.path("job_market").asText());
            }
        });
    }

    public Map<String,Object> selectDegrees(UUID studentId, List<UUID> ids) {
        if (ids.size() != 3 || new HashSet<>(ids).size() != 3) throw bad("Select exactly 3 different degrees");
        return exclusively(studentId, s -> {
            if (!List.of("Degrees","Feedback","Preferences").contains(s.stage())) throw conflict("There are no degrees to select at this point");
            List<String> subjects = documents.twelfthSubjects(studentId);
            List<String> names = new ArrayList<>();
            for (UUID id : ids) {
                var found = db.queryForList("SELECT degree_name FROM public.degree_suggestions WHERE id=? AND session_id=?",String.class,id,s.id());
                if (found.isEmpty()) throw bad("One of the selected degrees is not in your list");
                if (!StreamRules.allows(subjects, found.get(0), List.of())) throw bad(found.get(0) + " does not fit your 12th stream");
                names.add(found.get(0));
            }
            save(s, "I choose " + String.join(", ",names), "Preferences", "Good choices. Now let's find places to study them. Tell me what works for you and your family: the fees, how far from home you'd go, and the kind of college you'd feel comfortable in.", null, () -> {
                db.update("UPDATE public.degree_suggestions SET is_selected=FALSE WHERE session_id=?",s.id());
                for (UUID id : ids) db.update("UPDATE public.degree_suggestions SET is_selected=TRUE WHERE id=?",id);
            });
        });
    }

    // ---------- Colleges ----------

    public Map<String,Object> preferences(UUID studentId, CollegeListService.Preferences preferences) {
        return exclusively(studentId, s -> {
            if (!"Preferences".equals(s.stage())) throw conflict("Select 3 degrees before setting college preferences");
            colleges.create(studentId, s.id(), preferences, answer -> finish(s, "My college preferences: " + preferences.describe(), answer));
        });
    }

    /** Runs inside the transaction that saves the college list. */
    private void finish(Session s, String studentMessage, String answer) {
        db.update("INSERT INTO public.counsellor_messages(session_id,sender,stage,message) VALUES (?,'Student',?,?)",s.id(),s.stage(),studentMessage);
        db.update("UPDATE public.counsellor_sessions SET stage='Completed',status='Completed',updated_at=NOW() WHERE id=?",s.id());
        String first = db.queryForList("SELECT i.college_name FROM public.college_list_items i JOIN public.college_lists l ON l.id=i.list_id WHERE l.session_id=? AND NOT i.is_demo ORDER BY i.display_order LIMIT 1",String.class,s.id()).stream().findFirst().orElse(null);
        say(s.id(), "Completed", answer, first == null ? null : List.of("What are my chances at " + first + "?","Which college on my list should I focus on?"));
    }

    // ---------- Questions after the list is ready ----------

    /** Answers questions such as "I got 92 in JEE Main, will I get into this college?" from published cutoffs. */
    public Map<String,Object> ask(UUID studentId, String rawMessage) {
        String message = rawMessage.trim();
        if (message.length() > MAX_MESSAGE) throw bad("Please keep your message under " + MAX_MESSAGE + " characters");
        if (active(studentId) != null || !colleges.exists(studentId)) throw conflict("Finish this conversation first. You can ask about your chances once your college list is ready.");
        Session s = session(db.queryForList("SELECT * FROM public.counsellor_sessions WHERE student_id=? AND status='Completed' ORDER BY created_at DESC LIMIT 1",studentId));
        return exclusively(studentId, s, "Completed", x -> {
            var list = db.queryForList("SELECT college_name,city,state,admission_route::text AS admission_route,exam_closing_rank,required_exam,exam_cutoff,exam_cutoff_maximum,exam_cutoff_note,minimum_percentage,admission_source_url,is_demo FROM public.college_list_items WHERE list_id=(SELECT id FROM public.college_lists WHERE student_id=? ORDER BY version_number DESC LIMIT 1) ORDER BY display_order",studentId);
            Map<String,Object> data = new LinkedHashMap<>(documents.facts(studentId));
            data.put("college_list", list);
            var recent = db.queryForList("SELECT sender,message FROM (SELECT id,sender," + WITHOUT_NAME + " AS message FROM public.counsellor_messages WHERE session_id=? ORDER BY id DESC LIMIT 12) m ORDER BY id",s.id());
            data.put("conversation", recent);
            data.put("latest_message", message);
            AiCounsellorService.Researched result = ai.research("Answer the student's latest message as their counsellor, about academics and admissions only. " +
                "If they ask whether they can get into a college, search for that college's past cutoffs for the exam and course, up to the last three years, and how they have moved. Compare them with the student's score or rank, whichever the cutoffs use. Take it from the message, otherwise from entrance_exams; if there is none, ask for it. If the college needs a different exam from the ones in entrance_exams, say so first and name the exam and who allots the seats. " +
                "Give a clear, realistic view in answer: 2 to 5 short sentences, saying which way the cutoffs have moved if you can see it. Mention only cutoff numbers that you also list in cutoffs. " +
                "cutoffs: only figures found on a page you opened, with its exact URL, the year, the category (General unless the student says otherwise) and the unit in cutoff, such as \"94.2 percentile\". Never fill them from memory. If you find none, leave cutoffs empty, set chance to Cannot say, and say so plainly. " +
                "chance: Strong, Realistic, Borderline or Unlikely when cutoffs support it; Not about chances for any other question. next_steps: 0 to 4 short, concrete steps. " +
                "The college with is_demo true is a practice college inside this app: do not search for it, set about_demo_college to true, and explain that it only needs its minimum_percentage in Class 12 and an application in the app. " +
                "Search only when you need to, at most " + ASK_SEARCHES + " times.", data, ASK_SEARCHES, ASK_SCHEMA);
            Set<String> opened = new HashSet<>();
            result.sources().forEach(u -> opened.add(CollegeListService.normal(u)));
            for (var c : list) if (c.get("admission_source_url") != null) opened.add(CollegeListService.normal((String) c.get("admission_source_url"))); // checked when the list was made
            JsonNode a = result.answer();
            List<Map<String,String>> cutoffs = new ArrayList<>();
            for (JsonNode c : a.path("cutoffs")) {
                String url = CollegeListService.web(c.path("source_url").asText());
                if (url == null || !opened.contains(CollegeListService.normal(url))) continue;
                Map<String,String> row = new LinkedHashMap<>();
                for (String key : List.of("college","exam","year","category","cutoff")) row.put(key, c.path(key).asText());
                row.put("source_url", url);
                cutoffs.add(row);
            }
            String answer = a.path("answer").asText("").trim(), chance = a.path("chance").asText();
            if (answer.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"The counsellor could not complete that answer. Please try again.");
            boolean rated = List.of("Strong","Realistic","Borderline","Unlikely").contains(chance);
            // A rating needs at least one cutoff from a page that was really opened.
            if (rated && cutoffs.isEmpty() && !a.path("about_demo_college").asBoolean()) {
                answer = "I couldn't find a page that confirms past cutoffs for this, so I don't want to guess your chances. The college's admission office or its official website can tell you last year's cutoff. If you find it, tell me and we'll compare it with your score.";
                chance = "Cannot say";
            } else if (!rated && !"Cannot say".equals(chance)) chance = null;
            Map<String,Object> details = new LinkedHashMap<>();
            details.put("chance", chance);
            details.put("cutoffs", cutoffs);
            details.put("next_steps", list(a.path("next_steps")));
            String text = answer;
            tx.executeWithoutResult(t -> {
                db.update("INSERT INTO public.counsellor_messages(session_id,sender,stage,message) VALUES (?,'Student','Completed',?)",s.id(),message);
                db.update("INSERT INTO public.counsellor_messages(session_id,sender,stage,message,details) VALUES (?,'Counsellor','Completed',?,?::jsonb)",s.id(),text,ai.json(details));
            });
        });
    }

    // ---------- Shared helpers ----------

    private record Session(UUID id, String stage, String interest, String skill, int regenerations) {}
    private interface Turn { void run(Session session); }

    private Session active(UUID studentId) {
        return session(db.queryForList("SELECT * FROM public.counsellor_sessions WHERE student_id=? AND status='Active'",studentId));
    }
    private static Session session(List<Map<String,Object>> found) {
        if (found.isEmpty()) return null;
        var s = found.get(0);
        return new Session((UUID) s.get("id"),(String) s.get("stage"),(String) s.get("interest_answer"),(String) s.get("skill_answer"),(Integer) s.get("regeneration_count"));
    }

    /** One turn at a time per session, so a double click cannot use up two regenerations or two changes. */
    private Map<String,Object> exclusively(UUID studentId, Turn turn) {
        Session waiting = active(studentId);
        if (waiting == null) throw conflict("Start a counsellor session first");
        return exclusively(studentId, waiting, "Active", turn);
    }
    private Map<String,Object> exclusively(UUID studentId, Session waiting, String status, Turn turn) {
        if (db.update("UPDATE public.counsellor_sessions SET busy_until=NOW()+INTERVAL '10 minutes' WHERE id=? AND status=? AND (busy_until IS NULL OR busy_until<NOW())",waiting.id(),status) == 0)
            throw conflict("The counsellor is still working on your last message");
        try {
            Session session = session(db.queryForList("SELECT * FROM public.counsellor_sessions WHERE id=? AND status=?",waiting.id(),status)); // read again now that the turn is ours
            if (session == null) throw conflict("This session is finished");
            turn.run(session);
        } finally { db.update("UPDATE public.counsellor_sessions SET busy_until=NULL WHERE id=?",waiting.id()); }
        return current(studentId);
    }

    /** Stores the student's message, the counsellor's answer and the new stage together, after any AI call succeeded. */
    private void save(Session s, String studentMessage, String nextStage, String answer, List<String> options, Runnable also) {
        tx.executeWithoutResult(t -> {
            if (db.update("UPDATE public.counsellor_sessions SET stage=?,updated_at=NOW() WHERE id=? AND status='Active'",nextStage,s.id()) == 0) throw conflict("This session was closed because your 12th marksheet changed. Start again.");
            db.update("INSERT INTO public.counsellor_messages(session_id,sender,stage,message) VALUES (?,'Student',?,?)",s.id(),s.stage(),studentMessage);
            if (also != null) also.run();
            say(s.id(), nextStage, answer, options);
        });
    }
    private void say(UUID sessionId, String stage, String message, List<String> options) {
        db.update("INSERT INTO public.counsellor_messages(session_id,sender,stage,message,options) VALUES (?,'Counsellor',?,?,?::jsonb)",sessionId,stage,message,options == null || options.isEmpty() ? null : ai.json(options));
    }

    private Map<String,Object> data(UUID studentId, Session s, String latest) {
        Map<String,Object> data = new LinkedHashMap<>(documents.facts(studentId));
        data.put("conversation", db.queryForList("SELECT sender," + WITHOUT_NAME + " AS message FROM public.counsellor_messages WHERE session_id=? ORDER BY id",s.id()));
        data.put("latest_message", latest);
        return data;
    }
    private List<String> options(String json) {
        try { return json == null ? List.of() : list(mapper.readTree(json)); }
        catch (Exception e) { return List.of(); }
    }
    private static List<String> list(JsonNode array) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array) if (!n.asText("").isBlank()) out.add(n.asText().trim());
        return out;
    }
    private static String key(String degree) { return degree.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]",""); }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT,message); }
}
