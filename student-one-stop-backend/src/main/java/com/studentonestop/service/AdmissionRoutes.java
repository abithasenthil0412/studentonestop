package com.studentonestop.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * How well-known groups of institutes admit undergraduates. For these, the route does not depend on what the AI found.
 * Check the rules once a year: exams and counselling bodies change.
 */
final class AdmissionRoutes {
    private AdmissionRoutes() {}

    static final String CENTRAL = "Centralised counselling", UNIVERSITY = "University counselling", MERIT = "Class 12 merit", DIRECT = "Direct application";
    static final List<String> MODES = List.of(CENTRAL, UNIVERSITY, MERIT, DIRECT);

    /** accepted: any one of these exams lets a student apply. first: an exam that must be cleared before it. */
    record Route(List<String> accepted, String first, String body, String mode, boolean known, List<String> steps) {
        boolean none() { return accepted.isEmpty(); }
        /** TNEA is counselling on Class 12 marks. Students pick it like an exam, but nobody sits one. */
        boolean marksOnly() { return accepted.equals(List.of("TNEA")); }
        String exams() { return none() || marksOnly() ? "None" : (first == null ? "" : first + ", then ") + String.join(" or ",accepted); }
        String summary() {
            String then = body == null ? "" : ", followed by " + body;
            if (marksOnly()) return "Admission is by Class 12 marks through " + (body == null ? "TNEA counselling" : body) + ". There is no entrance exam, and you do not apply to the college directly.";
            if (none()) return DIRECT.equals(mode) ? "We found no entrance exam. You apply to the college directly." : "We found no entrance exam. Seats go by Class 12 marks" + (body == null ? "." : " through " + body + ".");
            return "Admission requires " + (first == null ? "" : "qualifying " + first + " and then ") + String.join(" or ",accepted) + then + "." + (CENTRAL.equals(mode) ? " You cannot apply directly on the college's website." : "");
        }
    }

    private record Rule(Pattern college, Pattern except, Pattern course, Route route) {}
    private static final String ENGINEERING = "engineer|\\bb\\.?\\s?tech|bachelor of technology|\\bb\\.?\\s?e\\b", MEDICINE = "\\bmbbs\\b|\\bbds\\b", LAW = "\\bllb\\b|\\blaw\\b", ANY = "";
    private static final List<String> JOSAA = List.of("Register for JoSAA counselling at josaa.nic.in","Fill in and lock your choices of institute and branch","Accept the seat JoSAA allots you and pay the seat acceptance fee");
    private static final String IIIT = "indian institute of information technology|international institute of information technology|\\biiit";

    private static final List<Rule> RULES = List.of(
        rule("indian institutes? of technology|\\biit\\b", null, ENGINEERING, route(List.of("JEE Advanced"), "JEE Main", "JoSAA counselling", CENTRAL, plus(JOSAA,"Report to the institute with your documents"))),
        rule(IIIT, "delhi|bangalore|bengaluru|hyderabad", ENGINEERING, nit()),
        rule("national institutes? of technology|\\bnitk?\\b|\\b(mnit|vnit|manit|svnit|mnnit)\\b|iiest", null, ENGINEERING, nit()),
        rule("(" + IIIT + ").*hyderabad", null, ENGINEERING, route(List.of("JEE Main","UGEE"), null, "IIIT Hyderabad's own admission rounds (not JoSAA)", UNIVERSITY,
            List.of("Fill in the application on ugadmissions.iiit.ac.in","Follow IIIT Hyderabad's own seat rounds","Pay the fee and verify your documents"))),
        rule("indraprastha institute of information technology|iiit[ ,-]*delhi|delhi technological university|\\bdtu\\b|netaji subhas university of technology|\\bnsut\\b|indira gandhi delhi technical", null, ENGINEERING,
            route(List.of("JEE Main"), null, "JAC Delhi counselling", CENTRAL, List.of("Register for JAC Delhi counselling","Fill in and lock your choices of college and branch","Accept the allotted seat, pay the fee and verify your documents"))),
        rule("birla institute of technology (and|&) science|\\bbits\\b", null, ENGINEERING, route(List.of("BITSAT"), null, "BITS admission rounds", UNIVERSITY,
            List.of("Submit the BITS admission form with your Class 12 marks and campus choices","Accept the seat offered in a BITS admission round and pay the fee","Verify your documents"))),
        rule("vellore institute of technology|\\bvit\\b", "vishwakarma|pune", ENGINEERING, route(List.of("VITEEE"), null, "VIT's own online counselling", UNIVERSITY,
            List.of("Register for VIT counselling with your VITEEE rank","Choose your campus and branch","Pay the fee and verify your documents"))),
        rule("srm institute|\\bsrmist\\b", null, ENGINEERING, route(List.of("SRMJEEE"), null, "SRM's own online counselling", UNIVERSITY,
            List.of("Register for SRM counselling with your SRMJEEE rank","Choose your campus and branch","Pay the fee and verify your documents"))),
        rule("college of engineering,? guindy|madras institute of technology|\\bpsg college of technology|coimbatore institute of technology|thiagarajar college of engineering|\\bssn college|sri sivasubramaniya", null, ENGINEERING,
            route(List.of("TNEA"), null, "TNEA counselling", CENTRAL, List.of("Register for TNEA counselling on tneaonline.org","Verify your certificates","Fill in your choices when your rank is called","Confirm the allotted seat and pay the fee"))),
        rule("all india institute of medical sciences|\\baiims\\b|\\bjipmer\\b", null, MEDICINE, route(List.of("NEET"), null, "MCC counselling", CENTRAL,
            List.of("Register for MCC counselling at mcc.nic.in","Fill in and lock your choices of college","Accept the allotted seat and report to the college with your documents"))),
        rule("indian institutes? of science education and research|\\biiser\\b", null, ANY, route(List.of("IISER IAT"), null, "IISER joint admission rounds", CENTRAL,
            List.of("Fill in your IISER choices on iiseradmission.in","Accept the seat offered to you and pay the fee","Verify your documents"))),
        rule("national law university,? delhi|\\bnlu,? delhi", null, LAW, route(List.of("AILET"), null, "NLU Delhi's own counselling", UNIVERSITY, List.of("Register for NLU Delhi counselling","Accept the seat offered to you and pay the fee","Verify your documents"))),
        rule("national law (university|school|institute)|\\bnlu\\b|\\bnalsar\\b|\\bnlsiu\\b|national university of juridical sciences", "delhi", LAW, route(List.of("CLAT"), null, "the Consortium of NLUs' counselling", CENTRAL,
            List.of("Register for the Consortium of NLUs' counselling","Put the law universities in your order of choice","Accept the allotted seat, pay the fee and verify your documents"))));

    private static Route nit() {
        return route(List.of("JEE Main"), null, "JoSAA / CSAB counselling", CENTRAL, plus(JOSAA,"If you have no seat after JoSAA, join the CSAB special rounds","Report to the institute with your documents"));
    }

    static Route find(String college, List<String> courses) {
        String name = college.toLowerCase(Locale.ROOT);
        for (Rule r : RULES) if (r.college().matcher(name).find() && (r.except() == null || !r.except().matcher(name).find()) && courses.stream().anyMatch(c -> r.course().matcher(c.toLowerCase(Locale.ROOT)).find())) return r.route();
        return null;
    }

    private static final Pattern APPLY_DIRECT = Pattern.compile("\\b(apply|application|register)\\b.*\\b(college|institute|institution|university|official)\\b.*\\b(website|site|portal)\\b|\\bapply (directly|online)\\b", Pattern.CASE_INSENSITIVE);

    /** What the student does after the exam. "Apply on the college website" is never shown where seats are allotted centrally. */
    static List<String> steps(Route r, List<String> found) {
        List<String> steps = new ArrayList<>(r.known() ? r.steps() : found);
        if (CENTRAL.equals(r.mode()) && !r.known()) steps.removeIf(s -> APPLY_DIRECT.matcher(s).find());
        if (!steps.isEmpty()) return steps;
        return switch (r.mode()) {
            case CENTRAL -> List.of("Register for " + (r.body() == null ? "the centralised counselling" : r.body()),"Fill in and lock your choices of college and course","Accept the allotted seat, pay the fee and verify your documents");
            case UNIVERSITY -> List.of("Register for " + (r.body() == null ? "the university's counselling" : r.body()),"Choose your course","Pay the fee and verify your documents");
            case MERIT -> List.of("Apply" + (r.body() == null ? " to the college" : " through " + r.body()) + " with your Class 12 marks","Check the merit list","Pay the fee and verify your documents");
            default -> List.of("Send the college's application form","Pay the fee and verify your documents");
        };
    }

    private static Rule rule(String college, String except, String course, Route route) { return new Rule(Pattern.compile(college), except == null ? null : Pattern.compile(except), Pattern.compile(course), route); }
    private static Route route(List<String> accepted, String first, String body, String mode, List<String> steps) { return new Route(accepted, first, body, mode, true, steps); }
    private static List<String> plus(List<String> steps, String... more) { List<String> all = new ArrayList<>(steps); all.addAll(List.of(more)); return List.copyOf(all); }
}
