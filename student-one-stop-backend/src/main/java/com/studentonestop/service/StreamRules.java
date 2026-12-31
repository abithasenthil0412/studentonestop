package com.studentonestop.service;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Strict stream validation. The AI proposes degrees, and this class decides whether the student's
 * 12th subjects allow them, so a wrong AI suggestion never reaches the student.
 */
public final class StreamRules {
    private StreamRules() {}

    public enum Subject { PHYSICS, CHEMISTRY, BIOLOGY, MATHEMATICS, COMPUTER, COMMERCE, HUMANITIES }

    /** The names the AI may use when it states what a degree requires. */
    public static final List<String> REQUIREMENTS = List.of("Physics","Chemistry","Biology","Mathematics","Computer Science","Commerce");

    private record Rule(Pattern degree, Predicate<Set<Subject>> allowed) {}

    private static final Predicate<Set<Subject>> ANY = s -> true;
    private static final Predicate<Set<Subject>> SCIENCE = has(Subject.PHYSICS, Subject.CHEMISTRY);
    private static final Predicate<Set<Subject>> MATHS = has(Subject.MATHEMATICS);

    // The first rule whose pattern is found in the degree name decides, so order matters.
    private static final List<Rule> RULES = List.of(
        rule("engineer|\\bb\\.?\\s?tech|\\bm\\.?\\s?tech|bachelor of technology|\\bb\\.?\\s?e\\b\\.?|\\bb\\.?\\s?arch\\b|architect", has(Subject.PHYSICS, Subject.MATHEMATICS)),
        rule("\\bmbbs\\b|\\bbds\\b|\\bb[ahuns]ms\\b|medicine|surgery|dental|nursing|physiotherap|\\bbpt\\b|veterinar|b\\.?\\s?v\\.?\\s?sc|optometr|radiolog|radiograph|paramedic|medical (lab|imag|tech)|occupational therap|anaesthe", has(Subject.PHYSICS, Subject.CHEMISTRY, Subject.BIOLOGY)),
        rule("pharm", SCIENCE.and(has(Subject.BIOLOGY).or(MATHS))),
        rule("\\bbba\\b|\\bbms\\b|\\bbbm\\b|business administration|management studies|hotel management|hospitality", ANY),
        rule("aviation|aeronaut|aerospace|pilot|nautical|marine|merchant navy|\\bb\\.?\\s?plan\\b|bachelor of planning", has(Subject.PHYSICS, Subject.MATHEMATICS)),
        rule("biotech|microbio|biochem|biolog|zoolog|botan|genetic|life science|neurosci|bioinformatic", has(Subject.CHEMISTRY, Subject.BIOLOGY)),
        rule("agricultur|horticultur|forest|fisher|food tech|dairy|environmental science", SCIENCE),
        rule("bca|computer|information technology|software|cyber", MATHS.or(has(Subject.COMPUTER))),
        rule("mathemat|statisti|actuar|data scien|artificial intelligence|machine learning", MATHS),
        rule("b\\.?\\s?com\\b|commerce|accounting|accountan|taxation|banking|finance", has(Subject.COMMERCE).or(MATHS)),
        rule("b\\.?\\s?sc\\.?.*economics", MATHS),
        rule("economics", MATHS.or(has(Subject.COMMERCE))),
        rule("design|fashion|animation|multimedia|visual|fine art|performing|music|dance|media|journalis|mass comm|home science|psycholog|\\bllb\\b|\\blaw\\b|physical education|\\bb\\.?\\s?p\\.?\\s?ed\\b|\\bb\\.?\\s?ed\\b|el\\.?\\s?ed", ANY),
        rule("b\\.?\\s?sc\\b|bachelor of science|physics|chemistry|electronics|geolog|astronom", SCIENCE));

    public static Set<Subject> subjects(Collection<String> names) {
        Set<Subject> found = EnumSet.noneOf(Subject.class);
        for (String raw : names) {
            String n = raw == null ? "" : raw.toLowerCase(Locale.ROOT).trim();
            if (n.contains("physics") || n.equals("phy")) found.add(Subject.PHYSICS);
            if (n.contains("chemistry") || n.equals("che") || n.equals("chem")) found.add(Subject.CHEMISTRY);
            if (n.contains("biolog") || n.contains("botany") || n.contains("zoology") || n.contains("biotech") || n.equals("bio")) found.add(Subject.BIOLOGY);
            if (n.contains("math")) found.add(Subject.MATHEMATICS);
            if (n.contains("computer") || n.contains("informatics")) found.add(Subject.COMPUTER);
            if (n.contains("account") || n.contains("business stud") || n.contains("commerce") || n.contains("costing")) found.add(Subject.COMMERCE);
            if (n.contains("history") || n.contains("political") || n.contains("sociology") || n.contains("geography") || n.contains("psychology") || n.contains("philosophy") || n.contains("humanities")) found.add(Subject.HUMANITIES);
        }
        return found;
    }

    /** The streams a student can pick, with the subjects that decide which degrees are open to them. */
    public static final java.util.Map<String,List<String>> STREAMS = new java.util.LinkedHashMap<>();
    static {
        STREAMS.put("PCM", List.of("Physics","Chemistry","Mathematics"));
        STREAMS.put("PCB", List.of("Physics","Chemistry","Biology"));
        STREAMS.put("PCMB", List.of("Physics","Chemistry","Mathematics","Biology"));
        STREAMS.put("Commerce", List.of("Commerce"));
        STREAMS.put("Arts / Humanities", List.of("Humanities"));
    }
    public static final List<String> EXTRA_SUBJECTS = List.of("Mathematics","Computer Science","Economics","Psychology","Legal Studies");

    /** The option above that a list of subjects belongs to, or null when the subjects do not settle it. */
    public static String option(Collection<String> subjectNames) {
        return switch (stream(subjectNames)) { case "Science (PCMB)" -> "PCMB"; case "Science (PCM)" -> "PCM"; case "Science (PCB)" -> "PCB"; case "Commerce" -> "Commerce"; case "Arts" -> "Arts / Humanities"; default -> null; };
    }

    public static String stream(Collection<String> subjectNames) {
        Set<Subject> s = subjects(subjectNames);
        if (SCIENCE.test(s)) {
            boolean maths = s.contains(Subject.MATHEMATICS), biology = s.contains(Subject.BIOLOGY);
            return maths && biology ? "Science (PCMB)" : maths ? "Science (PCM)" : biology ? "Science (PCB)" : "Science";
        }
        if (s.contains(Subject.COMMERCE)) return "Commerce";
        return s.contains(Subject.HUMANITIES) ? "Arts" : "Other";
    }

    /** Both our own rule for the degree name and the requirements the AI declared must be met. */
    public static boolean allows(Collection<String> subjectNames, String degreeName, Collection<String> declaredRequirements) {
        Set<Subject> s = subjects(subjectNames);
        if (!s.containsAll(subjects(declaredRequirements))) return false;
        String name = degreeName.toLowerCase(Locale.ROOT);
        for (Rule rule : RULES) if (rule.degree().matcher(name).find()) return rule.allowed().test(s);
        return true;
    }

    private static Rule rule(String regex, Predicate<Set<Subject>> allowed) { return new Rule(Pattern.compile(regex), allowed); }
    private static Predicate<Set<Subject>> has(Subject... needed) { return s -> s.containsAll(List.of(needed)); }
}
