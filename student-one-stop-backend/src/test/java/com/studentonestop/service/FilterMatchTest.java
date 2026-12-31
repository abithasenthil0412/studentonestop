package com.studentonestop.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.studentonestop.service.CollegeListService.Preferences;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FilterMatchTest {
    private static Preferences preferences(String relocation, Integer km, String gender) {
        return new Preferences(null, new BigDecimal("100000"), "Pune", "Maharashtra", relocation, km, gender);
    }

    @Test void budget() {
        Preferences p = preferences("Anywhere in India", null, "No preference");
        assertEquals("Match", CollegeListService.budget(new BigDecimal("100000"), true, p).result());
        assertEquals("Close", CollegeListService.budget(new BigDecimal("120000"), true, p).result());
        assertEquals("No match", CollegeListService.budget(new BigDecimal("120001"), true, p).result());
        assertEquals("Unknown", CollegeListService.budget(null, false, p).result());
        assertEquals("Estimated fee: ₹1,50,000 a year, ₹50,000 above your limit of ₹1,00,000.", CollegeListService.budget(new BigDecimal("150000"), false, p).note());
    }

    @Test void distance() {
        assertEquals("Match", CollegeListService.distance("Pune", "Maharashtra", 5, preferences("Stay in my city", null, "Co-ed")).result());
        assertEquals("Close", CollegeListService.distance("Mumbai", "Maharashtra", 150, preferences("Stay in my city", null, "Co-ed")).result());
        assertEquals("No match", CollegeListService.distance("Delhi", "Delhi", 1400, preferences("Within my state", null, "Co-ed")).result());
        assertEquals("No match", CollegeListService.distance("Nagpur", "Maharashtra", 700, preferences("Within my state", 200, "Co-ed")).result());
        assertEquals("Unknown", CollegeListService.distance("Nagpur", "Maharashtra", null, preferences("Within my state", 200, "Co-ed")).result());
    }

    @Test void gender() {
        assertEquals("Match", CollegeListService.gender("Girls only", preferences("Anywhere in India", null, "Girls only")).result());
        assertEquals("No match", CollegeListService.gender("Co-ed", preferences("Anywhere in India", null, "Girls only")).result());
        assertEquals("Unknown", CollegeListService.gender("Unknown", preferences("Anywhere in India", null, "Girls only")).result());
    }
}
