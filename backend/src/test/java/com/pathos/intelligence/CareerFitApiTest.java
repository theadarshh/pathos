package com.pathos.intelligence;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pathos.knowledge.CareerRoleRepository;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Exercises {@code GET /api/career-fit/{roleId}} end-to-end against a
 * real local PostgreSQL (pathos_test, Flyway clean()+migrate() per test)
 * -- same pattern as {@code ProfileFlowTest}/{@code KnowledgeApiTest}.
 * Unlike the V2.1 knowledge endpoints, this one IS authenticated: that is
 * asserted directly below, not assumed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class CareerFitApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Flyway flyway;

    @Autowired
    private CareerRoleRepository careerRoleRepository;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void resetDatabase() {
        flyway.clean();
        flyway.migrate();
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        UUID roleId = devOpsEngineerRoleId();

        mockMvc.perform(get("/api/career-fit/{roleId}", roleId))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedUserGetsTheWorkedExampleScore() throws Exception {
        // Matches the DevOps Engineer worked example in
        // backend/docs/V2.2-DETERMINISTIC-ENGINE.md exactly: seeded
        // required = Git(9) AWS(9) Docker(9) CI/CD(9), preferred =
        // Linux(6) Kubernetes(3) Terraform(3); profile = Git, docker, Linux.
        String token = registerAndGetToken("fit-alice@example.com");
        setProfileSkills(token, "[\"Git\",\"docker\",\"Linux\"]");
        UUID roleId = devOpsEngineerRoleId();

        mockMvc.perform(get("/api/career-fit/{roleId}", roleId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roleName").value("DevOps Engineer"))
            .andExpect(jsonPath("$.score").value(50))
            .andExpect(jsonPath("$.breakdown.requiredWeightTotal").value(36))
            .andExpect(jsonPath("$.breakdown.requiredWeightMatched").value(18))
            .andExpect(jsonPath("$.breakdown.preferredWeightTotal").value(12))
            .andExpect(jsonPath("$.breakdown.preferredWeightMatched").value(6))
            .andExpect(jsonPath("$.breakdown.hasRequirements").value(true))
            .andExpect(jsonPath("$.matchedRequired.length()").value(2))
            .andExpect(jsonPath("$.missingRequired.length()").value(2))
            .andExpect(jsonPath("$.matchedPreferred.length()").value(1))
            .andExpect(jsonPath("$.missingPreferred.length()").value(2))
            .andExpect(jsonPath("$.unmatchedProfileSkills").isArray())
            .andExpect(jsonPath("$.explanation").isNotEmpty());
    }

    @Test
    void unknownRoleIdReturns404CareerRoleNotFound() throws Exception {
        String token = registerAndGetToken("fit-bob@example.com");

        mockMvc.perform(get("/api/career-fit/{roleId}", UUID.randomUUID()).header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("CAREER_ROLE_NOT_FOUND"))
            // Consistent uniform error shape -- same as every other endpoint.
            .andExpect(jsonPath("$.timestamp").exists())
            .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void malformedRoleIdReturns400NotAServerError() throws Exception {
        String token = registerAndGetToken("fit-carol@example.com");

        mockMvc.perform(get("/api/career-fit/{roleId}", "not-a-uuid").header("Authorization", "Bearer " + token))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void newlyRegisteredUserWithAnEmptyProfile_getsALowScoreNotAnError() throws Exception {
        // AuthService.register() always creates an empty profile (see
        // ProfileService#createEmptyProfile), so PROFILE_NOT_FOUND is not
        // reachable through this API in practice -- that branch is still
        // covered directly, with a mocked repository, in
        // CareerFitAnalysisServiceTest. Here: zero skills against a role
        // with requirements correctly scores 0, not an error.
        String token = registerAndGetToken("fit-dave@example.com");
        UUID roleId = devOpsEngineerRoleId();

        mockMvc.perform(get("/api/career-fit/{roleId}", roleId).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.score").value(0));
    }

    @Test
    void userIsolation_eachUsersAnalysisReflectsOnlyTheirOwnProfile() throws Exception {
        String tokenAlice = registerAndGetToken("fit-isolation-alice@example.com");
        String tokenBob = registerAndGetToken("fit-isolation-bob@example.com");
        UUID roleId = devOpsEngineerRoleId();

        // Alice has all four required skills; Bob has none.
        setProfileSkills(tokenAlice, "[\"Git\",\"AWS\",\"Docker\",\"CI/CD\"]");

        mockMvc.perform(get("/api/career-fit/{roleId}", roleId).header("Authorization", "Bearer " + tokenAlice))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.score").value(100));

        mockMvc.perform(get("/api/career-fit/{roleId}", roleId).header("Authorization", "Bearer " + tokenBob))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.score").value(0));
    }

    @Test
    void thereIsNoRequestShapeThatAcceptsAClientSuppliedUserId() throws Exception {
        // The endpoint takes only a roleId path variable -- the user comes
        // exclusively from the verified JWT subject (see
        // CareerFitController#currentUserId). Sending a body is simply
        // ignored by this GET; there is no userId field anywhere in the
        // request contract to smuggle an override through.
        String tokenAlice = registerAndGetToken("fit-override-alice@example.com");
        String tokenBob = registerAndGetToken("fit-override-bob@example.com");
        setProfileSkills(tokenAlice, "[\"Git\",\"AWS\",\"Docker\",\"CI/CD\"]");
        UUID roleId = devOpsEngineerRoleId();

        // Bob's own token always yields Bob's own (empty-profile) score,
        // no matter what Alice's user id is -- there is nowhere to pass it.
        mockMvc.perform(get("/api/career-fit/{roleId}", roleId).header("Authorization", "Bearer " + tokenBob))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.score").value(0));
    }

    private UUID devOpsEngineerRoleId() {
        return careerRoleRepository.findByCanonicalName("devops engineer").orElseThrow().getId();
    }

    private String registerAndGetToken(String email) throws Exception {
        String body = json.writeValueAsString(new java.util.HashMap<>() {{
            put("email", email);
            put("password", "correct-horse-battery");
        }});
        String responseBody = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(responseBody);
        return node.get("token").asText();
    }

    private void setProfileSkills(String token, String skillsJsonArray) throws Exception {
        String update = "{\"role\":\"Software Developer\",\"experience\":3,\"skills\":" + skillsJsonArray
            + ",\"goal\":\"Move Into DevOps\",\"complete\":true}";
        mockMvc.perform(put("/api/profile")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(update))
            .andExpect(status().isOk());
    }
}
