# Gemini AI Counsellor Integration Report

## 1. Project structure inspected

Reviewed the backend Maven project structure, including its Java source packages, Spring configuration, database migrations, and tests. Followed the AI Counsellor controller-to-session-service-to-AI-service flow and checked related schema, document, college/admissions, security, and CORS code. Also checked the React API client and counsellor page for the existing request and authentication contract.

Backend: `student-one-stop-backend/`  
Frontend: `student-one-stop-frontend/`

## 2. Original problems identified

- `AiCounsellorService` still contained Anthropic SDK calls and imports, incompatible with the requested Gemini migration.
- The AI service source had a malformed fragment from a partial edit, causing Java compilation errors.
- `GeminiApiClient` had two constructors but neither was selected for Spring autowiring. Spring therefore searched for a no-argument constructor and failed with `NoSuchMethodException`.
- The Problems panel initially showed many unresolved project symbols. After Maven dependency resolution and a fresh full Problems scan, no diagnostics remained.
- A clean test run exposed a missing `java.util.Map` import in the counsellor tests; this was fixed before the passing run.
- A full runtime start and live Gemini request could not be verified in this environment; details are in Sections 10–12.

## 3. Anthropic migration status

- Replaced the Anthropic-backed implementation with the Google Gemini SDK.
- A backend-wide search for `Anthropic` and `Claude` returned no matches.
- The filtered Maven dependency tree resolved `com.google.genai:google-genai:2.12.0` and showed no Anthropic dependency.

## 4. Gemini integration architecture

- `GeminiApiClient` is the backend-only adapter around Google's official Java SDK. It lazily creates and reuses the SDK client, reads the key from `GOOGLE_API_KEY`, and never logs or returns the key.
- The model is configurable through `GEMINI_MODEL`; the default is `gemini-3.8-flash`.
- Requests use the existing counsellor service and session architecture. Existing persisted conversation context is still assembled by `CounsellorSessionService` and sent to the AI service.
- Structured JSON output is used for counsellor responses. Research requests use Gemini Google Search grounding and return URLs from the response's grounding metadata rather than invented source links.
- Existing document attachments continue to be sent as byte content for AI processing.
- SDK requests have a 120-second timeout. Missing configuration, invalid/rejected requests, quota responses, timeouts, and transport failures are translated into safe Spring HTTP errors without exposing provider response bodies.
- Session persistence, college recommendations, admission rules, and database behavior were retained.

## 5. Files created

- `student-one-stop-backend/src/main/java/com/studentonestop/service/GeminiApiClient.java`
- `student-one-stop-backend/src/test/java/com/studentonestop/service/AiCounsellorServiceTest.java`
- `GEMINI_INTEGRATION_REPORT.md`

## 6. Files modified

- `student-one-stop-backend/src/main/java/com/studentonestop/service/AiCounsellorService.java`
- `student-one-stop-backend/src/main/java/com/studentonestop/service/CounsellorSessionService.java` — removed an unused constructor dependency identified by the Problems scan.
- `student-one-stop-backend/src/main/java/com/studentonestop/service/JsonSchema.java`
- `student-one-stop-backend/src/main/java/com/studentonestop/service/DocumentService.java`
- `student-one-stop-backend/src/test/java/com/studentonestop/service/AiCounsellorServiceTest.java`
- `student-one-stop-backend/src/main/resources/application.properties`
- `student-one-stop-backend/.env.example`
- `student-one-stop-backend/README.md`
- `student-one-stop-backend/README-INTEGRATION.md`

The working tree also contains a `pom.xml` change that was already present when this migration continued. Its existing `google-genai:2.12.0` declaration was verified; no additional dependency was needed for this implementation.

### Spring bean startup fix

`GeminiApiClient` is already registered once through `@Component`; there are no `@Bean` methods creating another Gemini client. Its public constructor now has `@Autowired`, explicitly selecting the constructor that receives `GOOGLE_API_KEY` and the configured model. The three-argument constructor remains only as a package-local test seam. A Spring application-context test confirms the component creates one bean without requiring a default constructor. The Google SDK `Client` remains lazy until the first Gemini request, so missing API-key configuration does not prevent the backend from starting.

## 7. Dependency changes

The resolved SDK is `com.google.genai:google-genai:2.12.0`. No Anthropic dependency appears in the filtered dependency tree. No new dependency was required during this implementation because the Google SDK was already declared in the existing Maven descriptor.

## 8. API endpoints and request format

The existing API contract is preserved:

| Method | Endpoint | Request |
|---|---|---|
| `POST` | `/api/ai/counsellor/session` | No body; starts or resumes the student's session |
| `GET` | `/api/ai/counsellor/session` | No body; retrieves the current session |
| `POST` | `/api/ai/counsellor/messages` | `{"message":"..."}` |
| `POST` | `/api/ai/counsellor/ask` | `{"message":"..."}` |
| `GET` | `/api/ai/counsellor/degrees/{degreeId}` | Degree detail |
| `POST` | `/api/ai/counsellor/degrees/select` | Existing `degree_ids` selection body |
| `POST` | `/api/ai/counsellor/preferences` | Existing college preference fields |

Session operations continue returning the existing session-shaped response, including stage, messages, degrees, and next step. These routes remain protected by the existing authenticated JWT security rules.

## 9. Security and API key configuration

- Set `GOOGLE_API_KEY` in the backend process environment or in the ignored backend `.env.local` file. Do not place it in React/Vite variables or commit it.
- Optionally set `GEMINI_MODEL`; the default is `gemini-3.8-flash`.
- CORS continues to use `CORS_ALLOWED_ORIGINS`, defaulting to local frontend origins on ports 3000 and 5173.
- `SecurityConfig` was not weakened or bypassed. Authentication and existing CORS behavior were preserved.
- AI endpoints return a clear service/configuration error when the API key is missing. Invalid-key behavior was tested with a simulated provider 403; no real key was available for a live invalid-key test.

## 10. Compilation and tests

Executed from `student-one-stop-backend`:

- `.\mvnw.cmd clean compile` — **passed**, compiling 19 main Java source files.
- `.\mvnw.cmd test` — **passed**: 38 tests, 0 failures, 0 errors, 0 skipped.
  - `AdmissionRulesTest`: 10 passed
  - `AiCounsellorServiceTest`: 5 passed, including the Spring bean-creation regression test
  - `FilterMatchTest`: 3 passed
  - `StreamRulesTest`: 20 passed
- The final full Problems scan reported **no errors**.

The React frontend's `npm run build` also passed. Vite emitted its existing bundle-size advisory because one minified chunk exceeds 500 kB; the build completed successfully.

## 11. Runtime and live Gemini test status

- After the constructor fix, the Java debugger reported that startup began, but its session check found no active session and `GET /api/health` was refused on port 8080.
- The VS Code Java Debug terminal showed `ClassNotFoundException: org.springframework.boot.SpringApplication`. This indicates the Java debugger's Maven classpath has not reloaded the changed `pom.xml`; the Java project needs to be reloaded before another launch. This is separate from the fixed Gemini bean constructor error.
- The application runtime and endpoint responses are therefore **not verified**. No terminal-based launch retry was used.
- A live Gemini success request could not be made because `GOOGLE_API_KEY` was not configured in the process.
- Unit tests cover missing-key handling, a simulated rejected key, timeout translation, structured JSON parsing, and grounded source extraction. They do not substitute for a live provider request.

## 12. Remaining issues and limitations

- Reload the Maven project in VS Code (`Java: Reload Projects`) and then retry startup. Runtime and HTTP endpoint behavior still need verification; the current debugger launch failed before Spring Boot startup because its classpath could not load `SpringApplication`.
- Live Gemini behavior, model availability for the user's Google project, and real API quota/authentication remain unverified until a valid key is configured.
- The Google Search tool does not provide a hard per-request search-count setting; the existing prompt asks Gemini to respect the configured limit, but this is advisory.
- No changes were pushed to GitHub.

## 13. Frontend integration

The existing React counsellor page already calls the `/ai/counsellor/...` routes through the shared API client. The client uses `VITE_API_BASE_URL` (default `http://localhost:8080`) and sends the Supabase bearer token when available. No frontend code or chat/voice UI was changed, and the production frontend build passed.

## 14. Run instructions

From `student-one-stop/student-one-stop-backend`:

1. Configure `GOOGLE_API_KEY`, database credentials, and the existing Supabase settings in the backend process environment or ignored `.env.local`.
2. Optionally set `GEMINI_MODEL`; otherwise the default model is used.
3. Start the backend with:

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

4. Configure the frontend's `VITE_API_BASE_URL` to the backend URL. Sign in through the existing frontend so counsellor requests include the JWT bearer token.

Never put the Gemini key in frontend configuration.

## 15. Future verification

Once the backend environment is configured, start the application, verify `GET /api/health`, test counsellor routes with an authenticated token, and make a live Gemini request. If startup fails, capture the application log and diagnose the database, Supabase issuer, or environment configuration before retrying.
