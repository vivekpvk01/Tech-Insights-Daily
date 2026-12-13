package com.commitguard.integration;

import com.commitguard.entity.AnalysisRunEntity;
import com.commitguard.entity.AnalysisRunEntity.AnalysisStatus;
import com.commitguard.repository.AnalysisRunJpaRepository;
import com.commitguard.repository.CommitJpaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.PersonIdent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommitGuardIntegrationTest {

    private static EmbeddedPostgres embeddedPostgres;
    private static Path tempWorkspace;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CommitJpaRepository commitJpaRepository;

    @Autowired
    private AnalysisRunJpaRepository analysisRunJpaRepository;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) throws IOException {
        if (embeddedPostgres == null) {
            embeddedPostgres = EmbeddedPostgres.builder().start();
        }
        if (tempWorkspace == null) {
            tempWorkspace = Files.createTempDirectory("commitguard-it-");
        }

        registry.add("spring.datasource.url", () -> embeddedPostgres.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("commitguard.analysis.allowed-base-paths", () -> tempWorkspace.toAbsolutePath().toString());
    }

    @AfterAll
    static void tearDown() throws IOException {
        if (embeddedPostgres != null) {
            embeddedPostgres.close();
        }
        if (tempWorkspace != null && Files.exists(tempWorkspace)) {
            try (Stream<Path> walk = Files.walk(tempWorkspace)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
    }

    @Test
    void fullEndToEndWorkflowWithJGitAndPostgresPersistence() throws Exception {
        Path repoDir = createControlledTestRepository("demo-service");

        // 1. Reject invalid / non-existent repository path
        mockMvc.perform(post("/api/repositories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RepoPayload("Invalid", tempWorkspace.resolve("missing").toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // 2. Register valid repository
        MvcResult registerResult = mockMvc.perform(post("/api/repositories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RepoPayload("DemoService", repoDir.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("DemoService"))
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andExpect(jsonPath("$.defaultBranch").value("main"))
                .andReturn();

        JsonNode registeredJson = objectMapper.readTree(registerResult.getResponse().getContentAsString());
        long repoId = registeredJson.get("id").asLong();

        // 3. Prevent duplicate registration
        mockMvc.perform(post("/api/repositories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RepoPayload("DemoServiceDup", repoDir.toString()))))
                .andExpect(status().isConflict());

        // 4. List and retrieve repository
        mockMvc.perform(get("/api/repositories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mockMvc.perform(get("/api/repositories/{id}", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(repoId));

        // 5. Run first analysis
        mockMvc.perform(post("/api/repositories/{id}/analyze", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryId").value(repoId))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.commitsAnalyzed").value(5))
                .andExpect(jsonPath("$.hotspotsDetected").value(greaterThanOrEqualTo(1)));

        // 6. Run repeated analysis -> preserves no duplicate commits and creates second traceable run
        mockMvc.perform(post("/api/repositories/{id}/analyze", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.commitsAnalyzed").value(5));

        assertThat(commitJpaRepository.countByRepositoryId(repoId)).isEqualTo(5);
        List<AnalysisRunEntity> runsAfterTwoSuccesses = analysisRunJpaRepository.findByRepositoryIdOrderByIdDesc(repoId);
        assertThat(runsAfterTwoSuccesses).hasSize(2);
        assertThat(runsAfterTwoSuccesses).allMatch(r -> r.getStatus() == AnalysisStatus.COMPLETED);

        // 7. Paginated commits
        mockMvc.perform(get("/api/repositories/{id}/commits", repoId)
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3));

        // 8. Hotspots (AuthService.java should be top hotspot, node_modules excluded)
        MvcResult hotspotsRes = mockMvc.perform(get("/api/repositories/{id}/hotspots", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].filePath").value("src/main/java/com/demo/AuthService.java"))
                .andExpect(jsonPath("$[0].hotspotLevel").value("HIGH"))
                .andReturn();
        assertThat(hotspotsRes.getResponse().getContentAsString()).doesNotContain("node_modules");

        // 9. Risks & level filter
        mockMvc.perform(get("/api/repositories/{id}/risks", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].reasons").isArray())
                .andExpect(jsonPath("$[0].factors.changeSize").isNumber());

        // 10. Co-change relationships (AuthController + AuthService coupled)
        mockMvc.perform(get("/api/repositories/{id}/co-changes", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fileA").value("src/main/java/com/demo/AuthController.java"))
                .andExpect(jsonPath("$[0].fileB").value("src/main/java/com/demo/AuthService.java"))
                .andExpect(jsonPath("$[0].jaccardSimilarity").value(0.75));

        // 11. Summary & Reports (JSON + CSV)
        mockMvc.perform(get("/api/repositories/{id}/summary", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCommitsAnalyzed").value(5))
                .andExpect(jsonPath("$.totalContributors").value(2));

        mockMvc.perform(get("/api/repositories/{id}/report", repoId)
                        .param("format", "json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.repositoryName").value("DemoService"))
                .andExpect(jsonPath("$.criticalFilesModified").isArray())
                .andExpect(jsonPath("$.disclaimer", containsString("not defect-probability predictions")));

        mockMvc.perform(get("/api/repositories/{id}/report", repoId)
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString("Section,Item,Secondary,Metric1")))
                .andExpect(content().string(containsString("HOTSPOT,src/main/java/com/demo/AuthService.java")));

        // 11b. Verify OpenAPI / Swagger endpoint serves CommitGuard API spec
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("CommitGuard API")));

        // 12. Simulate failed subsequent run -> run marked FAILED while prior COMPLETED metrics remain accessible
        Path dotGit = repoDir.resolve(".git");
        Path hiddenDotGit = repoDir.resolve(".git-temp-backup");
        Files.move(dotGit, hiddenDotGit);
        try {
            mockMvc.perform(post("/api/repositories/{id}/analyze", repoId))
                    .andExpect(status().isBadRequest());

            List<AnalysisRunEntity> runsAfterFailure = analysisRunJpaRepository.findByRepositoryIdOrderByIdDesc(repoId);
            assertThat(runsAfterFailure).hasSize(3);
            assertThat(runsAfterFailure.get(0).getStatus()).isEqualTo(AnalysisStatus.FAILED);

            // Prior completed summary & hotspots remain intact!
            mockMvc.perform(get("/api/repositories/{id}/summary", repoId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalCommitsAnalyzed").value(5));
        } finally {
            Files.move(hiddenDotGit, dotGit);
        }

        // 13. Delete registration without deleting actual local Git directory
        mockMvc.perform(delete("/api/repositories/{id}", repoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELETED"));

        mockMvc.perform(get("/api/repositories/{id}", repoId))
                .andExpect(status().isNotFound());

        assertThat(Files.exists(repoDir.resolve(".git"))).isTrue();
        assertThat(Files.exists(repoDir.resolve("pom.xml"))).isTrue();
    }

    private Path createControlledTestRepository(String folderName) throws Exception {
        Path repoDir = Files.createDirectories(tempWorkspace.resolve(folderName));
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        try (Git git = Git.init().setInitialBranch("main").setDirectory(repoDir.toFile()).call()) {
            Files.createDirectories(repoDir.resolve("src/main/java/com/demo"));
            Files.createDirectories(repoDir.resolve("src/main/resources"));
            Files.createDirectories(repoDir.resolve("node_modules/pkg"));

            PersonIdent alice1 = new PersonIdent("Alice", "alice@example.com", now.minus(10, ChronoUnit.DAYS), ZoneOffset.UTC);
            PersonIdent bob1 = new PersonIdent("Bob", "bob@example.com", now.minus(8, ChronoUnit.DAYS), ZoneOffset.UTC);
            PersonIdent alice2 = new PersonIdent("Alice", "alice@example.com", now.minus(5, ChronoUnit.DAYS), ZoneOffset.UTC);
            PersonIdent bob2 = new PersonIdent("Bob", "bob@example.com", now.minus(2, ChronoUnit.DAYS), ZoneOffset.UTC);
            PersonIdent alice3 = new PersonIdent("Alice", "alice@example.com", now.minus(1, ChronoUnit.DAYS), ZoneOffset.UTC);

            // Commit 1: Initial README + binary logo + vendor file
            Files.writeString(repoDir.resolve("README.md"), "# Demo Service\n");
            Files.write(repoDir.resolve("logo.png"), new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x00, 0x01});
            Files.writeString(repoDir.resolve("node_modules/pkg/index.js"), "console.log('vendor');\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("chore: initial readme and assets").setAuthor(alice1).setCommitter(alice1).call();

            // Commit 2: AuthService + AuthController
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthService.java"), "class AuthService { int v = 1; }\n");
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthController.java"), "class AuthController { int v = 1; }\n");
            git.add().addFilepattern("src").call();
            git.commit().setMessage("feat: initial auth service and controller").setAuthor(alice1).setCommitter(alice1).call();

            // Commit 3: AuthService + AuthController update
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthService.java"), "class AuthService { int v = 2; }\n");
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthController.java"), "class AuthController { int v = 2; }\n");
            git.add().addFilepattern("src").call();
            git.commit().setMessage("refactor: auth token validation").setAuthor(bob1).setCommitter(bob1).call();

            // Commit 4: AuthService + AuthController update
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthService.java"), "class AuthService { int v = 3; }\n");
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthController.java"), "class AuthController { int v = 3; }\n");
            git.add().addFilepattern("src").call();
            git.commit().setMessage("fix: handle expired session").setAuthor(alice2).setCommitter(alice2).call();

            // Commit 5: Large commit touching AuthService + critical pom.xml + application.properties
            StringBuilder largeAuth = new StringBuilder("class AuthService {\n");
            for (int i = 0; i < 220; i++) {
                largeAuth.append("  void rule").append(i).append("() {}\n");
            }
            largeAuth.append("}\n");
            Files.writeString(repoDir.resolve("src/main/java/com/demo/AuthService.java"), largeAuth.toString());
            Files.writeString(repoDir.resolve("pom.xml"), "<project><version>1.0.0</version></project>\n");
            Files.writeString(repoDir.resolve("src/main/resources/application.properties"), "server.port=8080\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("feat: expand auth rules and update config").setAuthor(bob2).setCommitter(bob2).call();

            // Keep commit count exact (5) - note alice3 unused
            assertThat(alice3).isNotNull();
        }
        return repoDir;
    }

    private record RepoPayload(String name, String localPath) {
    }
}
