package com.studentonestop.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small builders for the strict JSON schemas sent to the Claude API. */
final class JsonSchema {
    private JsonSchema() {}

    /** object("name", type, "name", type, ...): every property is required, as strict mode demands. */
    static Map<String,Object> object(Object... namesAndTypes) {
        Map<String,Object> properties = new LinkedHashMap<>();
        for (int i = 0; i < namesAndTypes.length; i += 2) properties.put((String) namesAndTypes[i], namesAndTypes[i + 1]);
        return Map.of("type","object","properties",properties,"required",new ArrayList<>(properties.keySet()),"additionalProperties",false);
    }
    static Map<String,Object> array(Object items) { return Map.of("type","array","items",items); }
    static Map<String,Object> string() { return Map.of("type","string"); }
    static Map<String,Object> number() { return Map.of("type","number"); }
    static Map<String,Object> bool() { return Map.of("type","boolean"); }
    static Map<String,Object> oneOf(List<String> values) { return Map.of("type","string","enum",values); }
    static Map<String,Object> nullable(String type) { return Map.of("type",List.of(type,"null")); }
    static Map<String,Object> nullableOneOf(List<String> values) {
        return Map.of("anyOf",List.of(oneOf(values),Map.of("type","null")));
    }
}
