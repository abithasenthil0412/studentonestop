package com.studentonestop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StreamRulesTest {
    private static final List<String> COMMERCE = List.of("English Core","Accountancy","Business Studies","Economics","Physical Education");
    private static final List<String> COMMERCE_MATHS = List.of("English Core","Accountancy","Business Studies","Economics","Applied Mathematics");
    private static final List<String> PCM = List.of("English","Physics","Chemistry","Mathematics");
    private static final List<String> PCB = List.of("English","Physics","Chemistry","Biology");
    private static final List<String> ARTS = List.of("English","History","Political Science","Geography");

    @Test void findsTheStream() {
        assertEquals("Commerce", StreamRules.stream(COMMERCE));
        assertEquals("Science (PCM)", StreamRules.stream(PCM));
        assertEquals("Science (PCB)", StreamRules.stream(PCB));
        assertEquals("Science (PCMB)", StreamRules.stream(List.of("Physics","Chemistry","Botany","Zoology","Maths")));
        assertEquals("Arts", StreamRules.stream(ARTS));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        // degree                           | commerce | commerce+maths | PCM   | PCB   | arts
        "B.Tech Computer Science            | false | false | true  | false | false",
        "B.E. Mechanical                    | false | false | true  | false | false",
        "Bachelor of Engineering            | false | false | true  | false | false",
        "B.Arch                             | false | false | true  | false | false",
        "MBBS                               | false | false | false | true  | false",
        "B.Sc Nursing                       | false | false | false | true  | false",
        "B.Pharm                            | false | false | true  | true  | false",
        "B.Sc Biotechnology                 | false | false | false | true  | false",
        "B.Sc (Hons) Physics                | false | false | true  | true  | false",
        "BCA                                | false | true  | true  | false | false",
        "B.Sc Statistics                    | false | true  | true  | false | false",
        "B.Com (Hons)                       | true  | true  | true  | false | false",
        "BA (Hons) Economics                | true  | true  | true  | false | false",
        "BBA                                | true  | true  | true  | true  | true",
        "BA LLB                             | true  | true  | true  | true  | true",
        "B.Des Fashion Design               | true  | true  | true  | true  | true",
        "BA History                         | true  | true  | true  | true  | true",
        "B.Ed                               | true  | true  | true  | true  | true"})
    void checksEveryStream(String degree, boolean commerce, boolean commerceMaths, boolean pcm, boolean pcb, boolean arts) {
        assertEquals(commerce, StreamRules.allows(COMMERCE, degree, List.of()));
        assertEquals(commerceMaths, StreamRules.allows(COMMERCE_MATHS, degree, List.of()));
        assertEquals(pcm, StreamRules.allows(PCM, degree, List.of()));
        assertEquals(pcb, StreamRules.allows(PCB, degree, List.of()));
        assertEquals(arts, StreamRules.allows(ARTS, degree, List.of()));
    }

    @Test void anUnknownDegreeStillNeedsWhatTheAiSaysItRequires() {
        assertEquals(false, StreamRules.allows(COMMERCE, "Bachelor of Robotics", List.of("Physics","Mathematics")));
        assertEquals(true, StreamRules.allows(PCM, "Bachelor of Robotics", List.of("Physics","Mathematics")));
    }
}
