package com.studentonestop.service;

import static org.junit.jupiter.api.Assertions.*;

import com.studentonestop.service.AdmissionRoutes.Route;
import com.studentonestop.service.AdmissionRules.Exam;
import com.studentonestop.service.AdmissionRules.Requirement;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdmissionRulesTest {
    private static final Route NIT = AdmissionRoutes.find("National Institute of Technology Tiruchirappalli", List.of("B.Tech Computer Science"));
    private static final Route IIT = AdmissionRoutes.find("Indian Institute of Technology Palakkad", List.of("B.Tech Data Science"));
    private static BigDecimal n(String v) { return v == null ? null : new BigDecimal(v); }
    private static Route takes(String... exams) { return new Route(List.of(exams), null, "University rounds", AdmissionRoutes.UNIVERSITY, false, List.of()); }
    private static Requirement needs(Route route, String exam, String cutoff, String maximum, Integer rank) { return new Requirement(route, exam, n(cutoff), n(maximum), rank, "2025, General", null); }
    private static Exam scored(String exam, String score, String maximum, Integer rank) { return new Exam(exam,"Declared",n(score),n(maximum),rank); }
    private static Exam planned(String exam) { return new Exam(exam,"Planned",null,n("100"),null); }
    private static String check(Requirement r, Exam... exams) { return AdmissionRules.check(r, List.of(exams)).status(); }

    @Test void hidesOnlyADeclaredResultThatMissesTheCutoff() {
        Requirement r = needs(NIT,"JEE Main","93.5","100",null);
        assertTrue(AdmissionRules.hidden(r, List.of(scored("JEE Main","93.49","100",null))));
        assertFalse(AdmissionRules.hidden(r, List.of(scored("JEE Main","93.5","100",null))));
        assertFalse(AdmissionRules.hidden(r, List.of(planned("JEE Main"))));
        assertFalse(AdmissionRules.hidden(r, List.of(new Exam("JEE Main","Awaited",null,n("100"),null))));
        assertFalse(AdmissionRules.hidden(r, List.of(scored("NEET","10","720",null))));
        assertFalse(AdmissionRules.hidden(needs(NIT,"JEE Main",null,null,null), List.of(scored("JEE Main","10","100",null))));
    }
    @Test void aRankDecidesBeforeAScore() {
        Requirement r = needs(NIT,"JEE Main","99","100",5000);
        assertFalse(AdmissionRules.hidden(r, List.of(scored("JEE Main","98","100",5000))));
        assertTrue(AdmissionRules.hidden(r, List.of(scored("JEE Main","99.5","100",5001))));
        assertFalse(AdmissionRules.hidden(needs(NIT,"JEE Main",null,null,5000), List.of(scored("JEE Main","40","100",null)))); // a percentile and a rank cannot be compared
    }
    @Test void anotherAcceptedExamKeepsTheCollege() {
        Requirement r = needs(takes("JEE Main","MHT CET"),"JEE Main","95","100",null);
        assertFalse(AdmissionRules.hidden(r, List.of(scored("JEE Main","80","100",null), planned("MHT CET"))));
        assertEquals("Pending", check(r, scored("JEE Main","80","100",null), planned("MHT CET")));
        assertEquals("Below", check(r, scored("JEE Main","80","100",null)));
    }
    @Test void saysWhetherTheStudentsExamOpensTheCollege() {
        Requirement nit = needs(NIT,"JEE Main",null,null,5000);
        assertEquals("Yes", check(nit, scored("JEE Main",null,"100",4000)));
        assertEquals("Pending", check(nit, planned("JEE Main")));
        assertEquals("Different", check(nit, planned("VITEEE")));
        assertEquals("Different", check(nit));
        assertEquals("Not needed", check(needs(takes(),null,null,null,null), planned("JEE Main")));
        assertEquals("Check", check(needs(null,null,null,null,null), planned("JEE Main")));
        assertEquals("Additional/Different Entrance Required", AdmissionRules.check(nit, List.of(planned("VITEEE"))).title());
    }
    @Test void iitsNeedBothExams() {
        Requirement iit = needs(IIT,"JEE Advanced",null,null,9000);
        assertEquals("Different", check(iit, scored("JEE Main","99","100",null)));
        assertTrue(AdmissionRules.check(iit, List.of(planned("JEE Main"))).note().contains("JEE Advanced"));
        assertEquals("Pending", check(iit, planned("JEE Main"), planned("JEE Advanced")));
        assertEquals("JEE Main, then JEE Advanced", IIT.exams());
    }
    @Test void refusesCutoffsOnAnotherScale() {
        assertTrue(AdmissionRules.comparable("JEE Main", n("93"), n("100")));
        assertFalse(AdmissionRules.comparable("JEE Main", n("180"), n("300")));
        assertFalse(AdmissionRules.comparable("VITEEE", n("90"), n("125")));
        assertFalse(AdmissionRules.hidden(needs(takes("CUET"),"CUET","800","1000",null), List.of(scored("CUET","640","800",null))));
        assertTrue(AdmissionRules.hidden(needs(takes("CUET"),"CUET","800","1000",null), List.of(scored("CUET","639","800",null))));
    }
    @Test void knowsExamsByTheirOtherNames() {
        assertEquals("JEE Main", AdmissionRules.canonical("JEE (Main) 2026"));
        assertEquals("JEE Advanced", AdmissionRules.canonical("JEE-Advanced"));
        assertEquals("NEET", AdmissionRules.canonical("NEET UG"));
        assertEquals("CUET", AdmissionRules.canonical("CUET (UG)"));
        assertEquals("JIPMAT", AdmissionRules.canonical("JIPMAT"));
        assertEquals("IPMAT Indore", AdmissionRules.canonical("IPMAT"));
        assertEquals("MHT CET", AdmissionRules.canonical("MHT-CET"));
        assertEquals("SNUSAT", AdmissionRules.canonical("SNUSAT"));
    }
    @Test void showsTheExamsOfAStream() {
        assertTrue(AdmissionRules.relevant(AdmissionRules.EXAMS.get("BITSAT"), "Science (PCM)"));
        assertFalse(AdmissionRules.relevant(AdmissionRules.EXAMS.get("NEET"), "Science (PCM)"));
        assertTrue(AdmissionRules.relevant(AdmissionRules.EXAMS.get("NEET"), "Science (PCMB)"));
        assertFalse(AdmissionRules.relevant(AdmissionRules.EXAMS.get("JEE Main"), "Commerce"));
        assertTrue(AdmissionRules.relevant(AdmissionRules.EXAMS.get("CLAT"), "Arts"));
    }

    private static String body(String college, String course) { Route r = AdmissionRoutes.find(college, List.of(course)); return r == null ? null : r.body(); }
    @Test void knowsRealRoutes() {
        assertEquals("JoSAA / CSAB counselling", NIT.body());
        assertTrue(NIT.summary().contains("JEE Main, followed by JoSAA / CSAB counselling") && NIT.summary().contains("cannot apply directly"));
        assertEquals("JoSAA counselling", IIT.body());
        assertEquals("JoSAA / CSAB counselling", body("NITK Surathkal","B.Tech Mechanical"));
        assertEquals("JoSAA / CSAB counselling", body("Indian Institute of Information Technology Allahabad","B.Tech IT"));
        assertEquals("JAC Delhi counselling", body("Delhi Technological University","B.Tech Civil Engineering"));
        assertEquals("JAC Delhi counselling", body("Indraprastha Institute of Information Technology Delhi (IIIT-Delhi)","B.Tech CSE"));
        assertTrue(body("International Institute of Information Technology, Hyderabad","B.Tech CSE").contains("not JoSAA"));
        assertNull(body("International Institute of Information Technology Bangalore","B.Tech CSE"));
        assertEquals(List.of("BITSAT"), AdmissionRoutes.find("Birla Institute of Technology and Science, Pilani", List.of("B.E. Computer Science")).accepted());
        assertNull(body("Birla Institute of Technology, Mesra","B.Tech CSE"));
        assertEquals(List.of("VITEEE"), AdmissionRoutes.find("Vellore Institute of Technology (VIT), Vellore", List.of("B.Tech CSE")).accepted());
        assertNull(body("Vishwakarma Institute of Technology (VIT), Pune","B.Tech CSE"));
        assertNull(body("Indian Institute of Technology Mandi","BBA Data Science")); // other courses have their own route
        assertEquals("MCC counselling", body("AIIMS New Delhi","MBBS"));
        assertEquals(List.of("AILET"), AdmissionRoutes.find("National Law University Delhi", List.of("BA LLB")).accepted());
        assertEquals(List.of("CLAT"), AdmissionRoutes.find("National Law School of India University", List.of("BA LLB")).accepted());
    }
    @Test void neverSaysApplyOnTheWebsiteForCentralSeats() {
        Route central = new Route(List.of("CUET"), null, "DU's CSAS", AdmissionRoutes.CENTRAL, false, List.of());
        assertEquals(List.of("Register for CSAS and fill in your choices"), AdmissionRoutes.steps(central, List.of("Apply on the college's official website","Apply online","Register for CSAS and fill in your choices")));
        assertTrue(AdmissionRoutes.steps(central, List.of("Apply on the college website")).get(0).contains("DU's CSAS"));
        assertTrue(AdmissionRoutes.steps(NIT, List.of("Apply on the college website")).get(0).contains("JoSAA"));
    }
}
