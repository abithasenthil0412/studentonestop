package com.studentonestop.config;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.web.server.ResponseStatusException;

/** Lets the frontend show our own messages. Unexpected errors keep Spring Boot's default body, which hides details. */
@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,Object>> known(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("status",e.getStatusCode().value(),"message",e.getReason() == null ? "Request failed" : e.getReason()));
    }
    /** A missing table or column means that the newest migration has not been run. The log keeps the details. */
    @ExceptionHandler(BadSqlGrammarException.class)
    ResponseEntity<Map<String,Object>> database(BadSqlGrammarException e) {
        LoggerFactory.getLogger(ApiErrors.class).error("Database error. Have all migrations up to V5 been run in Supabase?", e);
        return ResponseEntity.status(503).body(Map.of("status",503,"message","The database needs its latest update. The app's owner should run V5__onboarding_and_admission_routes.sql in Supabase."));
    }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String,Object>> tooLarge() { return ResponseEntity.status(413).body(Map.of("status",413,"message","Files can be at most 10 MB")); }
}
