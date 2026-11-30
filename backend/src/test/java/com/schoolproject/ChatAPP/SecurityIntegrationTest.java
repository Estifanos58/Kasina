package com.schoolproject.ChatAPP;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.schoolproject.ChatAPP.model.Attachment;
import com.schoolproject.ChatAPP.model.Channel;
import com.schoolproject.ChatAPP.model.Message;
import com.schoolproject.ChatAPP.model.User;
import com.schoolproject.ChatAPP.repository.AttachmentRepository;
import com.schoolproject.ChatAPP.repository.ChannelRepository;
import com.schoolproject.ChatAPP.repository.ConversationReadStateRepository;
import com.schoolproject.ChatAPP.repository.MessageRepository;
import com.schoolproject.ChatAPP.repository.UserRepository;
import com.schoolproject.ChatAPP.util.JwtUtil;
import jakarta.servlet.http.Cookie;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.data.mongodb.uri=mongodb://localhost:27017/test_chat_app",
        "spring.data.mongodb.auto-index-creation=false",
        "jwt.secret=integration-test-jwt-secret-key-at-least-32-characters!",
        "storage.provider=local"
})
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @TempDir
    static Path tempUploadDir;

    @DynamicPropertySource
    static void registerUploadDir(DynamicPropertyRegistry registry) {
        registry.add("file.upload-dir", () -> tempUploadDir.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private MongoTemplate mongoTemplate;

    @MockitoBean
    private ConversationReadStateRepository conversationReadStateRepository;

    @MockitoBean
    private org.springframework.data.mongodb.gridfs.GridFsTemplate gridFsTemplate;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private MessageRepository messageRepository;

    @MockitoBean
    private ChannelRepository channelRepository;

    @MockitoBean
    private AttachmentRepository attachmentRepository;

    @Test
    void testUnauthenticatedAccessToProtectedEndpointsAndAttachmentsDenied() throws Exception {
        mockMvc.perform(get("/api/user/info"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/uploads/files/1700000000/secret.png"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testCsrfProtectionEnforcedOnCookieAuthenticatedMutations() throws Exception {
        String token = jwtUtil.generateToken("alice@example.com", "alice-1");

        // 1. Cookie-authenticated POST WITHOUT CSRF token -> 403 Forbidden
        mockMvc.perform(post("/api/messages/get-messages")
                        .cookie(new Cookie("jwt", token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"bob-2\"}"))
                .andExpect(status().isForbidden());

        // 2. Fetch CSRF token from /api/auth/csrf (exclusively in JSON body + XSRF-TOKEN cookie)
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-XSRF-TOKEN"))
                .andReturn();

        Cookie xsrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        String xsrfToken = objectMapper.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        assertNotNull(xsrfCookie);
        assertNotNull(xsrfToken);
        assertEquals(xsrfCookie.getValue(), xsrfToken);

        when(messageRepository.findDirectMessagesPage("alice-1", "bob-2", null, null, 51))
                .thenReturn(List.of());

        // 3. Cookie-authenticated POST WITH matching XSRF-TOKEN cookie and X-XSRF-TOKEN header -> 200 OK
        mockMvc.perform(post("/api/messages/get-messages")
                        .cookie(new Cookie("jwt", token), xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"bob-2\"}"))
                .andExpect(status().isOk());

        // 4. Cookie-authenticated POST WITH mismatched or duplicate comma-separated X-XSRF-TOKEN header -> 403 Forbidden
        mockMvc.perform(post("/api/messages/get-messages")
                        .cookie(new Cookie("jwt", token), xsrfCookie)
                        .header("X-XSRF-TOKEN", "mismatched-stale-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"bob-2\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/messages/get-messages")
                        .cookie(new Cookie("jwt", token), xsrfCookie)
                        .header("X-XSRF-TOKEN", "stale-token, " + xsrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"bob-2\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void testCsrfEndpointMatchesCookieAndSynchronizesSubsequentRequests() throws Exception {
        MvcResult firstResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-XSRF-TOKEN"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();

        Cookie xsrfCookie = firstResult.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie);
        assertEquals("/", xsrfCookie.getPath());

        String body = firstResult.getResponse().getContentAsString();
        String jsonToken = objectMapper.readTree(body).get("token").asText();
        assertEquals(xsrfCookie.getValue(), jsonToken);

        // Calling /api/auth/csrf again with the existing XSRF-TOKEN cookie must return the exact same token in JSON body
        mockMvc.perform(get("/api/auth/csrf").cookie(xsrfCookie))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.token").value(xsrfCookie.getValue()));
    }

    @Test
    void testLoginFollowedByAuthenticatedMutationsAndGetRequests() throws Exception {
        User alice = new User();
        alice.setId("alice-1");
        alice.setEmail("alice@example.com");
        alice.setPassword(passwordEncoder.encode("secret123"));
        alice.setProfileSetup(true);

        User bob = new User();
        bob.setId("bob-2");
        bob.setEmail("bob@example.com");
        bob.setProfileSetup(true);

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(alice));
        when(userRepository.findById("alice-1")).thenReturn(Optional.of(alice));
        when(userRepository.findAllById(List.of("bob-2"))).thenReturn(List.of(bob));
        when(messageRepository.findDirectMessagesPage("alice-1", "bob-2", null, null, 51))
                .thenReturn(List.of());
        when(channelRepository.findByAdmin_IdOrMembers_IdOrderByUpdatedAtDesc("alice-1", "alice-1"))
                .thenReturn(List.of());
        when(channelRepository.save(any(Channel.class))).thenAnswer(inv -> {
            Channel ch = inv.getArgument(0);
            ch.setId("chan-1");
            return ch;
        });
        when(attachmentRepository.save(any(Attachment.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. Fetch CSRF token
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-XSRF-TOKEN"))
                .andReturn();
        Cookie xsrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        String xsrfToken = objectMapper.readTree(csrfResult.getResponse().getContentAsString()).get("token").asText();
        assertNotNull(xsrfCookie);
        assertEquals(xsrfCookie.getValue(), xsrfToken);

        // 2. Login with CSRF cookie + header
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie jwtCookie = loginResult.getResponse().getCookie("jwt");
        assertNotNull(jwtCookie);

        // 3. Direct-message history (POST /api/messages/get-messages)
        mockMvc.perform(post("/api/messages/get-messages")
                        .cookie(jwtCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"bob-2\"}"))
                .andExpect(status().isOk());

        // 4. Mark conversation read (POST /api/messages/mark-read)
        mockMvc.perform(post("/api/messages/mark-read")
                        .cookie(jwtCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"chatType\":\"contact\",\"targetId\":\"bob-2\"}"))
                .andExpect(status().isOk());

        // 5. Channel creation (POST /api/channels/create-channel)
        mockMvc.perform(post("/api/channels/create-channel")
                        .cookie(jwtCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"General\",\"members\":[\"bob-2\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("General"));

        // 6. File upload (multipart POST /api/messages/upload-file)
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", pngBytes);
        mockMvc.perform(multipart("/api/messages/upload-file")
                        .file(file)
                        .param("recipientId", "bob-2")
                        .cookie(jwtCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("photo.png"));

        // 7. Missing or incorrect CSRF header rejected with 403 on mutations
        mockMvc.perform(post("/api/channels/create-channel")
                        .cookie(jwtCookie, xsrfCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Blocked\",\"members\":[\"bob-2\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/channels/create-channel")
                        .cookie(jwtCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", "wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Blocked\",\"members\":[\"bob-2\"]}"))
                .andExpect(status().isForbidden());

        // 8. GET requests remain unaffected by CSRF protection (no XSRF-TOKEN cookie or header needed)
        mockMvc.perform(get("/api/user/info")
                        .cookie(jwtCookie))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/channels/user-channels")
                        .cookie(jwtCookie))
                .andExpect(status().isOk());
    }

    @Test
    void testBearerAuthenticatedRequestWorksWithoutCsrfCookie() throws Exception {
        String token = jwtUtil.generateToken("alice@example.com", "alice-1");
        when(messageRepository.findDirectMessagesPage("alice-1", "bob-2", null, null, 51))
                .thenReturn(List.of());

        mockMvc.perform(post("/api/messages/get-messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"bob-2\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void testPrivateAttachmentDownloadThroughFullSecurityChain() throws Exception {
        Path dir = tempUploadDir.resolve("1700000999");
        Files.createDirectories(dir);
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        Files.write(dir.resolve("private_doc.png"), pngBytes);

        String relPath = "uploads/files/1700000999/private_doc.png";
        Attachment attachment = new Attachment(relPath, "doc.png", "private_doc.png", "image/png", pngBytes.length, "alice-1", "bob-2", null);
        Message msg = new Message("alice-1", "bob-2", "file", null, relPath);

        when(attachmentRepository.findByFilePath(relPath)).thenReturn(Optional.of(attachment));
        when(messageRepository.findByFileUrl(relPath)).thenReturn(List.of(msg));

        String bobJwt = jwtUtil.generateToken("bob@example.com", "bob-2");
        String eveJwt = jwtUtil.generateToken("eve@example.com", "eve-9");

        // Participant succeeds
        mockMvc.perform(get("/uploads/files/1700000999/private_doc.png")
                        .cookie(new Cookie("jwt", bobJwt)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        // Non-participant denied with 403
        mockMvc.perform(get("/uploads/files/1700000999/private_doc.png")
                        .cookie(new Cookie("jwt", eveJwt)))
                .andExpect(status().isForbidden());
    }

    @Test
    void testHealthLivenessAndReadinessEndpoints() throws Exception {
        mockMvc.perform(get("/api/health/live"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/health/live"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        when(mongoTemplate.executeCommand(any(Document.class)))
                .thenReturn(new Document("ok", 1.0));

        mockMvc.perform(get("/api/health/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.checks.mongodb").value("UP"));

        mockMvc.perform(get("/api/health/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        when(mongoTemplate.executeCommand(any(Document.class)))
                .thenThrow(new RuntimeException("Mongo unreachable"));

        mockMvc.perform(get("/api/health/ready"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.checks.mongodb").value("DOWN"));
    }
}
