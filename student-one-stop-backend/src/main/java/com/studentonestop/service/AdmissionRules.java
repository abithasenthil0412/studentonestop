package com.studentonestop.service;

import com.studentonestop.service.AdmissionRoutes.Route;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Compares a student's exams and marks with what a college asks for. The AI only supplies the published facts. */
public final class AdmissionRules {
    private AdmissionRules() {}

    /** How an exam's result is written, and which streams usually take it. unit "rank" means that only a rank is published. */
    public record Scale(String unit, BigDecimal maximum, boolean ownMaximum, boolean ranked, List<String> streams, String note) {}
    public static final Map<String,Scale> EXAMS = new LinkedHashMap<>();
    private static final List<String> ALL = List.of("PCM","PCB","Commerce","Arts");
    static {
        exam("JEE Main","percentile",100,false,true,"NITs, IIITs and many other engineering colleges","PCM");
        exam("JEE Advanced","marks",360,true,true,"IITs. You need to qualify JEE Main first","PCM");
        exam("BITSAT","marks",390,false,false,"BITS Pilani, Goa and Hyderabad","PCM");
        exam("VITEEE","rank",0,false,true,"VIT campuses","PCM");
        exam("TNEA","marks",200,false,true,"Tamil Nadu engineering counselling. It uses your Class 12 marks, so there is no exam","PCM");
        exam("SRMJEEE","rank",0,false,true,"SRM campuses","PCM");
        exam("NEET","marks",720,false,true,"MBBS, BDS, AYUSH and other medical courses","PCB");
        exam("MHT CET","percentile",100,false,true,"Maharashtra engineering and pharmacy","PCM","PCB");
        exam("KCET","rank",0,false,true,"Karnataka engineering, pharmacy and agriculture","PCM","PCB");
        exam("WBJEE","rank",0,false,true,"West Bengal engineering","PCM");
        exam("COMEDK","rank",0,false,true,"Private engineering colleges in Karnataka","PCM");
        exam("IISER IAT","marks",240,false,true,"IISERs and IISc","PCM","PCB");
        exam("NEST","rank",0,false,true,"NISER Bhubaneswar and UM-DAE CEBS","PCB");
        exam("CUET","marks",1000,true,false,"Delhi University and other central universities","PCM","PCB","Commerce","Arts");
        exam("IPMAT Indore","marks",360,true,true,"IIM Indore's five-year management course","Commerce","Arts");
        exam("IPMAT Rohtak","marks",480,true,true,"IIM Rohtak's five-year management course","Commerce");
        exam("JIPMAT","marks",400,true,true,"IIM Jammu and IIM Bodh Gaya","Commerce");
        exam("CLAT","marks",120,false,true,"National law universities","Commerce","Arts");
        exam("AILET","marks",150,false,true,"National Law University Delhi","Commerce","Arts");
        exam("CA Foundation","marks",400,false,false,"The first step to becoming a chartered accountant","Commerce");
        exam("NIFT","rank",0,false,true,"Fashion and design","Arts");
        exam("UCEED","marks",300,false,true,"Design at the IITs and other institutes","Arts");
        exam("NID DAT","rank",0,false,true,"National Institute of Design","Arts");
        exam("NATA","marks",200,false,false,"Architecture");
    }
    private static void exam(String name, String unit, int maximum, boolean own, boolean ranked, String note, String... streams) {
        EXAMS.put(name, new Scale(unit, maximum == 0 ? null : new BigDecimal(maximum), own, ranked, List.of(streams), note));
    }

    /** Whether students of this stream (as StreamRules names it) usually take the exam. */
    public static boolean relevant(Scale scale, String stream) {
        List<String> mine = stream == null ? ALL : stream.contains("PCMB") || stream.equals("Science") ? List.of("PCM","PCB") : stream.contains("PCM") ? List.of("PCM") : stream.contains("PCB") ? List.of("PCB") : ALL.contains(stream) ? List.of(stream) : ALL;
        return scale.streams().stream().anyMatch(mine::contains);
    }

    /** The name used in this app for an exam that the AI may write in another way, such as "JEE (Main) 2026". */
    static String canonical(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String n = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        if (n.contains("ipmatrohtak") || n.contains("rohtakipmat")) return "IPMAT Rohtak";
        if (n.contains("jipmat")) return "JIPMAT";
        if (n.contains("ipmat")) return "IPMAT Indore";
        if (n.contains("aptitudetest") && n.contains("iiser") || n.equals("iat")) return "IISER IAT";
        if (n.contains("jeeadv")) return "JEE Advanced";
        if (n.contains("jeemain")) return "JEE Main";
        if (n.contains("tamilnaduengineeringadmission")) return "TNEA";
        for (String known : EXAMS.keySet()) if (n.contains(known.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]",""))) return known;
        return raw.trim();
    }

    /** status: Planned, Awaited or Declared. A declared exam has a score, a rank or both. */
    public record Exam(String name, String status, BigDecimal score, BigDecimal maximum, Integer rank) {
        boolean declared() { return "Declared".equals(status) && (score != null || rank != null); }
        public String describe() { return name + ": " + (declared() ? result() : "Planned".equals(status) ? "planning to take" : "result awaited"); }
        String result() { return (score == null ? "" : points(name, score, maximum)) + (score != null && rank != null ? ", " : "") + (rank == null ? "" : "rank " + rank); }
    }
    /** What a college asks for. Any part can be null when no page confirmed it. cutoffExam is the exam that the cutoff belongs to. */
    public record Requirement(Route route, String cutoffExam, BigDecimal cutoff, BigDecimal cutoffMaximum, Integer closingRank, String cutoffNote, BigDecimal minimumPercentage) {}
    public record Step(String title, String status, String note) {}
    /** How the student's exams fit a college: Yes, Pending, Different, Not needed, Below or Check. */
    public record ExamCheck(String status, String title, String note) {}

    /** A cutoff counts only if it is on the same scale as the student's score. */
    static boolean comparable(String exam, BigDecimal cutoff, BigDecimal maximum) {
        if (exam == null || cutoff == null || maximum == null || cutoff.signum() <= 0 || cutoff.compareTo(maximum) > 0) return false;
        Scale scale = EXAMS.get(exam);
        return scale == null || scale.maximum() != null && (scale.ownMaximum() || scale.maximum().compareTo(maximum) == 0);
    }

    /** The strict rule: a declared result that misses the published cutoff hides the college, unless another exam it accepts is still open to the student. */
    static boolean hidden(Requirement r, List<Exam> exams) {
        Exam taken = taken(r.cutoffExam(), exams);
        if (taken == null || !Boolean.FALSE.equals(qualifies(taken, r))) return false;
        return r.route() == null || r.route().accepted().stream().noneMatch(other -> !other.equals(taken.name()) && taken(other, exams) != null);
    }

    private static Exam taken(String exam, List<Exam> exams) {
        return exam == null ? null : exams.stream().filter(e -> e.name().equalsIgnoreCase(exam)).findFirst().orElse(null);
    }

    /** True or false when the student's result and the past cutoff can be compared, otherwise null. A rank decides before a score. */
    private static Boolean qualifies(Exam e, Requirement r) {
        if (!e.declared() || !e.name().equalsIgnoreCase(r.cutoffExam())) return null;
        if (e.rank() != null && r.closingRank() != null) return e.rank() <= r.closingRank();
        if (e.score() == null || r.cutoff() == null) return null;
        // Cross-multiplied, so that no rounding can tip a score over the line.
        return e.score().multiply(r.cutoffMaximum(), MathContext.UNLIMITED).compareTo(r.cutoff().multiply(e.maximum(), MathContext.UNLIMITED)) >= 0;
    }

    private static String cutoff(Requirement r) {
        if (r.cutoff() == null && r.closingRank() == null) return "";
        String value = r.closingRank() != null ? "closing rank " + r.closingRank() : points(r.cutoffExam(), r.cutoff(), r.cutoffMaximum());
        if (r.closingRank() != null && r.cutoff() != null) value += ", or " + points(r.cutoffExam(), r.cutoff(), r.cutoffMaximum());
        return " Past " + r.cutoffExam() + " cutoff: " + value + (r.cutoffNote() == null ? "." : " (" + r.cutoffNote() + ").");
    }

    static ExamCheck check(Requirement r, List<Exam> exams) {
        Route route = r.route();
        if (route == null) return new ExamCheck("Check","Admission route not confirmed","We could not confirm which exam this college uses. Ask the counselor, or check its admissions page.");
        if (route.none()) return new ExamCheck("Not needed","No entrance exam needed",route.known() ? "Seats go by Class 12 marks." : "We found no entrance exam for this course. Confirm it with the college.");
        Exam first = taken(route.first(), exams);
        String missingFirst = route.first() == null || first != null ? "" : " You also need to qualify " + route.first() + " first, and you have not picked it.";
        Exam best = null;
        for (String name : route.accepted()) { Exam e = taken(name, exams); if (e != null && (best == null || order(e, r) > order(best, r))) best = e; }
        if (best == null) {
            if (route.marksOnly()) return new ExamCheck("Not needed","No entrance exam needed","Seats go by your Class 12 marks through TNEA counselling, so register for that.");
            String needed = String.join(" or ",route.accepted());
            String mine = first != null ? "You picked " + first.name() + ", which is only the first step here. You also need " + needed + "."
                : exams.isEmpty() ? "This college needs " + route.exams() + ", and you have not picked an entrance exam."
                : "This college needs " + route.exams() + ". You picked " + String.join(", ",exams.stream().map(Exam::name).toList()) + ", which it does not take for this course.";
            return new ExamCheck("Different","Additional/Different Entrance Required",mine + cutoff(r));
        }
        String name = best.name();
        if ("Planned".equals(best.status())) return new ExamCheck("Pending","Right exam: " + name,(route.marksOnly() ? "TNEA is the counselling for this college." : "You are planning to take " + name + ", which lets you apply here.") + missingFirst + cutoff(r));
        if (!best.declared()) return new ExamCheck("Pending","Right exam: " + name,"You have taken " + name + ", which lets you apply here. Add your result when it is out." + missingFirst + cutoff(r));
        Boolean qualifies = qualifies(best, r);
        String got = "You got " + best.result() + " in " + name + ".";
        if (qualifies == null) return new ExamCheck("Yes","Right exam: " + name,name + " lets you apply here. " + got + (cutoff(r).isEmpty() ? " We could not confirm a past cutoff, so ask the counselor about your chances." : " We cannot compare it with the past cutoff directly." + cutoff(r)) + missingFirst);
        return qualifies ? new ExamCheck("Yes","Your " + name + " result qualifies",got + cutoff(r) + missingFirst) : new ExamCheck("Below","Below the past " + name + " cutoff",got + cutoff(r));
    }
    private static int order(Exam e, Requirement r) {
        Boolean q = qualifies(e, r);
        return Boolean.TRUE.equals(q) ? 4 : Boolean.FALSE.equals(q) ? 0 : e.declared() ? 3 : "Awaited".equals(e.status()) ? 2 : 1;
    }

    // ---------- The checklist ----------

    /** percentage is predicted while the 12th marks are not published, and null when it is not known. */
    static List<Step> academics(Requirement r, String stream, BigDecimal percentage, boolean published) {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("Class 10 marks","Met","Added."));
        steps.add(published ? new Step("Class 12 marks","Met","Added" + (stream == null ? "." : ", " + stream + " stream.")) : new Step("Class 12 marks","Pending","Your result is not published yet. Add it on the Documents page when it is out."));
        if (r.minimumPercentage() != null) {
            String title = "At least " + plain(r.minimumPercentage()) + "% in Class 12";
            boolean enough = percentage != null && percentage.compareTo(r.minimumPercentage()) >= 0;
            if (percentage == null) steps.add(new Step(title,published ? "Check" : "Pending",published ? "We could not work out your percentage." : "We can check this when your result is out."));
            else if (!published) steps.add(new Step(title,"Pending","Your predicted " + plain(percentage) + "% " + (enough ? "would be enough." : "would not be enough.")));
            else steps.add(new Step(title, enough ? "Met" : "Not met","You have " + plain(percentage) + "%."));
        }
        return steps;
    }

    /** The exams a student has to pass, as checklist steps. */
    static List<Step> examSteps(Requirement r, List<Exam> exams) {
        List<Step> steps = new ArrayList<>();
        Route route = r.route();
        if (route == null || route.none() || route.marksOnly()) return steps;
        if (route.first() != null) {
            Exam first = taken(route.first(), exams);
            steps.add(new Step("Qualify " + route.first(), first != null && first.declared() ? "Check" : "Pending",
                first == null ? "You have not picked this exam. Add it on the Documents page." : first.declared() ? "You got " + first.result() + ". Check that it qualifies you for " + String.join(" or ",route.accepted()) + "." : first.describe() + "."));
        }
        ExamCheck check = check(r, exams);
        steps.add(new Step("Take " + String.join(" or ",route.accepted()), switch (check.status()) { case "Yes" -> Boolean.TRUE.equals(bestQualifies(r, exams)) ? "Met" : "Check"; case "Below" -> "Not met"; default -> "Pending"; }, check.note()));
        return steps;
    }
    private static Boolean bestQualifies(Requirement r, List<Exam> exams) {
        Exam e = taken(r.cutoffExam(), exams);
        return e == null ? null : qualifies(e, r);
    }

    static String points(String exam, BigDecimal score, BigDecimal maximum) {
        Scale scale = EXAMS.get(exam);
        return scale != null && "percentile".equals(scale.unit()) ? plain(score) + " percentile" : plain(score) + (maximum == null ? "" : " out of " + plain(maximum));
    }
    static String plain(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
}
