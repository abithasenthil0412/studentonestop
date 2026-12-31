package com.studentonestop.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.jwt.SignedJWT;
import com.studentonestop.service.AdmissionsService;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The shared login of the demo college. It needs no Supabase account. Its details are public on the login page, so turn it
 * off (DEMO_COLLEGE_LOGIN=false) before real students use the app: it shows the name, email and marks of everyone who applied.
 */
@Component
public class DemoCollegeLogin {
    static final String SCOPE = "demo_college";
    private static final String ISSUER = "student-one-stop-demo";
    private final boolean enabled;
    private final String email, password;
    private final byte[] secret = new byte[32]; // new at every start, so a restart signs the demo college out
    private final JwtDecoder decoder;

    public DemoCollegeLogin(@Value("${app.demo-college.enabled:true}") boolean enabled, @Value("${app.demo-college.email}") String email, @Value("${app.demo-college.password}") String password) {
        this.enabled = enabled; this.email = email; this.password = password;
        new SecureRandom().nextBytes(secret);
        NimbusJwtDecoder own = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(secret,"HmacSHA256")).macAlgorithm(MacAlgorithm.HS256).build();
        own.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        this.decoder = own;
    }

    public String login(String givenEmail, String givenPassword) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"The demo college login is turned off");
        if (!email.equalsIgnoreCase(givenEmail == null ? "" : givenEmail.trim()) || !password.equals(givenPassword)) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"That is not the demo college's email and password");
        try {
            SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder().issuer(ISSUER).subject(AdmissionsService.DEMO_COLLEGE.toString()).claim("scope",SCOPE)
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(12 * 3600))).build());
            token.sign(new MACSigner(secret));
            return token.serialize();
        } catch (Exception e) { throw new IllegalStateException("Could not sign the demo login", e); }
    }

    /** Whether a token claims to come from here. The decoder then checks that it really does. */
    boolean issued(String token) {
        try { return enabled && ISSUER.equals(JWTParser.parse(token).getJWTClaimsSet().getIssuer()); } catch (Exception e) { return false; }
    }
    JwtDecoder decoder() { return decoder; }
}
