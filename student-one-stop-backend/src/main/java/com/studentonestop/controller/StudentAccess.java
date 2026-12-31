package com.studentonestop.controller;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Turns the signed-in user into a student id, or refuses the request. */
@Component
public class StudentAccess {
    private final JdbcTemplate db;
    public StudentAccess(JdbcTemplate db) { this.db = db; }

    public UUID student(Jwt jwt) {
        UUID id;
        try { id = UUID.fromString(jwt.getSubject()); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid authentication subject"); }
        if (db.queryForList("SELECT id FROM public.students WHERE id=?",id).isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Create your student profile first");
        return id;
    }
}
